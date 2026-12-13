package dev.feks.cbccontraptiondamage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.APShotProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shell.APShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.drop_mortar_shell.DropMortarShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.he_shell.HEShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.mortar_stone.MortarStoneProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.shrapnel.ShrapnelExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.shrapnel.ShrapnelShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.solid_shot.SolidShotProjectile;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Система уровней пробития для блоков Steel Armor Blocks (s_a_b) и таблица
 * «снаряд -> уровень брони». Работает и для блоков в мире, и для офизиченных
 * построек (Sable): CBC видит их реальные BlockState (обычные координаты или
 * plot-пространство), поэтому один и тот же механизм покрывает оба случая.
 *
 * Уровни брони:
 *  1 - мешок с песком (sandbag)
 *  2 - лёгкая броня (light steel)
 *  3 - обычная броня (steel armor)
 *  4 - двуслойная броня (double steel)
 *  5 - тяжёлая броня (hard armor)
 *  6 - композитная броня (composite armor)
 *
 * Таблица пробития (снаряд пробивает свой уровень и все ниже):
 *  ТНТ (1)               -> уровень 1
 *  Шрапнельный (2)       -> уровень 1
 *  Фугас (3)             -> уровень 2
 *  Минометный снаряд (4) -> уровень 3
 *  Минометный камень (5) -> уровень 4
 *  Тяжёлый снаряд (6)    -> уровень 5
 *  Каморный (7)          -> уровень 6
 *  Сплошной (8)          -> уровень 6
 *
 * Источники взрывов, не входящие в таблицу (TACZ-ракетницы, крипер, бед и
 * т.п.), НЕ регулируются: для них броня ведёт себя как обычный блок (vanilla
 * blast resistance). Прочие снаряды CBC (картечь, дымовые/жидкостные, пушки
 * автоканониров и т.п.) броню этих уровней не разрушают вовсе.
 *
 * «Сколы»: слишком слабая детонация не разрушает броню, но каждая такая
 * детонация оставляет след; после SCUFFS_TO_BREAK сколов по одному и тому же
 * блоку он выкрашивается.
 */
public final class ArmorTiers {

    /** Источник не входит в таблицу (TACZ, крипер...) — vanilla-поведение. */
    public static final int RANK_UNGOVERNED = 0;
    /** Снаряд CBC вне таблицы — броню уровней не пробивает вовсе. */
    public static final int RANK_BLOCKED = -1;

    /** Минимальный ранг снаряда, пробивающего уровень брони (индекс = уровень). */
    private static final int[] MIN_RANK = {0, 1, 3, 4, 5, 6, 7};

    /** Скольких слабых детонаций выдерживает блок, прежде чем выкрошится. */
    private static final int SCUFFS_TO_BREAK = 4;

    /** Сопротивление «непробиваемой» брони для взрывов слабых снарядов. */
    public static final float INFINITE_RESISTANCE = 1.0E9F;

    /** Броня «непробиваемого» уровня для кинетики CBC (жёсткость/прочность). */
    public static final BlockArmorPropertiesProvider INFINITE_ARMOR = new BlockArmorPropertiesProvider() {
        @Override
        public double hardness(Level level, BlockState state, BlockPos pos, boolean recurse) {
            return 1.0E9;
        }

        @Override
        public double toughness(Level level, BlockState state, BlockPos pos, boolean recurse) {
            return 1.0E9;
        }

        @Override
        public List<BlockState> containedBlockStates(Level level, BlockState state, BlockPos pos, boolean recurse) {
            return List.of(state);
        }
    };

    private record ScuffKey(ResourceKey<Level> dimension, BlockPos pos) {
    }

    private static final Map<ScuffKey, Integer> SCUFFS = new HashMap<>();
    private static final Map<Explosion, Set<ScuffKey>> SCUFFED_PER_EXPLOSION =
            Collections.synchronizedMap(new WeakHashMap<>());

    private ArmorTiers() {
    }

    /**
     * Уровень брони блока (0 = не броня из таблицы).
     * ВАЖНО: пути лёгкой/двуслойной/тяжёлой брони содержат "steelblock",
     * поэтому семейства проверяются раньше обычной стали.
     */
    public static int tierOf(BlockState state) {
        if (state.isAir())
            return 0;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!"s_a_b".equals(id.getNamespace()))
            return 0;
        String p = id.getPath();
        if (p.equals("sandbag"))
            return 1;
        if (p.contains("lightsteel"))
            return 2;
        if (p.contains("doublesteel"))
            return 4;
        if (p.contains("hardsteel") || p.equals("orange"))
            return 5;
        if (p.equals("copmositearmor"))
            return 6;
        if (p.startsWith("steelblock") || p.endsWith("steelblock") || p.equals("steelgrasssnowy"))
            return 3;
        return 0;
    }

    /** Ранг снаряда/источника взрыва (см. таблицу в javadoc класса). */
    public static int rankOf(Entity source) {
        if (source == null)
            return RANK_UNGOVERNED;
        if (source instanceof PrimedTnt)
            return 1;
        if (source instanceof ShrapnelShellProjectile)
            return 2;
        if (source instanceof HEShellProjectile)
            return 3;
        if (source instanceof DropMortarShellProjectile)
            return 4;
        if (source instanceof MortarStoneProjectile)
            return 5;
        if (source instanceof SolidShotProjectile)
            return 6;
        if (source instanceof APShellProjectile)
            return 7;
        if (source instanceof APShotProjectile)
            return 8;
        // Прочие снаряды CBC (картечь, дымовые/жидкостные, автоканонные):
        if (source instanceof AbstractCannonProjectile)
            return RANK_BLOCKED;
        // TACZ-ракетницы, крипер, бед, кристалл Энда и т.д. — без изменений.
        return RANK_UNGOVERNED;
    }

    /**
     * Ранг источника взрыва. ShrapnelExplosion создаётся с source = null,
     * поэтому определяем его по классу взрыва (ранг шрапнельного снаряда = 2).
     */
    public static int rankOfExplosion(Explosion explosion, Entity source) {
        if (explosion instanceof ShrapnelExplosion)
            return 2;
        return rankOf(source);
    }

    /** Может ли источник с рангом rank разрушить/пробить броню уровня tier. */
    public static boolean canPenetrate(int rank, int tier) {
        if (tier <= 0 || rank == RANK_UNGOVERNED)
            return true;
        return rank >= MIN_RANK[tier];
    }

    /**
     * «Скол»: слабая детонация по броне. Один взрыв оставляет максимум один
     * скол на блок; после SCUFFS_TO_BREAK сколов блок выкрашивается.
     */
    public static void applyScuff(Explosion explosion, ServerLevel level, BlockPos pos) {
        Set<ScuffKey> perExplosion = SCUFFED_PER_EXPLOSION.computeIfAbsent(explosion, k -> new HashSet<>());
        ScuffKey key = new ScuffKey(level.dimension(), pos.immutable());
        if (!perExplosion.add(key))
            return;
        int hits;
        synchronized (SCUFFS) {
            if (SCUFFS.size() > 65536)
                SCUFFS.clear();
            hits = SCUFFS.merge(key, 1, Integer::sum);
        }
        if (hits >= SCUFFS_TO_BREAK) {
            SCUFFS.remove(key);
            level.destroyBlock(key.pos(), true);
        }
    }
}
