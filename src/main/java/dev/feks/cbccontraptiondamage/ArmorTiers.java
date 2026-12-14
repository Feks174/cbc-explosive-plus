package dev.feks.cbccontraptiondamage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.ap_round.APAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shell.APShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.APShotProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.drop_mortar_shell.DropMortarShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.fluid_shell.FluidExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.fluid_shell.FluidShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.grapeshot.GrapeshotBagProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.he_shell.HEShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.mortar_stone.MortarStoneExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.mortar_stone.MortarStoneProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.shrapnel.ShrapnelExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.shrapnel.ShrapnelShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.smoke_shell.SmokeExplosion;
import rbasamoyai.createbigcannons.munitions.big_cannon.smoke_shell.SmokeShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.solid_shot.SolidShotProjectile;

import java.util.List;

/**
 * Таблица пробития брони Steel Armor Blocks (s_a_b) снарядами CBC и ванильным ТНТ.
 *
 * Уровни брони (tier):
 *  1 - мешок с песком (sandbag)
 *  2 - лёгкая броня (light steel)
 *  3 - обычная броня (steel armor)
 *  4 - двуслойная броня (double steel)
 *  5 - тяжёлая броня (hard steel)
 *  6 - композитная броня (composite armor) + прочие стальные бронеблоки SAB
 *      (nickelalloysteel, profiledsheeting и т.п.), которых нет в таблице.
 *  Незеритовые блоки SAB (если появятся) и декоративные блоки SAB не трогаются (tier 0).
 *
 * Столбцы (column) 0..13:
 *  0  бронебойный автопушка (APAutocannonProjectile)
 *  1  зенитный автопушка  (FlakAutocannonProjectile / FlakExplosion)
 *  2  дымовой             (SmokeShellProjectile / SmokeExplosion)
 *  3  жидкостный          (FluidShellProjectile / FluidExplosion)
 *  4  картечный           (пули GrapeshotBurst)
 *  5  шрапнельный         (ShrapnelShellProjectile / ShrapnelBurst / ShrapnelExplosion)
 *  6  минометный камень   (MortarStoneProjectile / MortarStoneExplosion)
 *  7  минометный снаряд   (DropMortarShellProjectile)
 *  8  фугасный            (HEShellProjectile)
 *  9  тяжелый снаряд      (SolidShotProjectile)
 *  10 каморный            (APShellProjectile)
 *  11 сплошной            (APShotProjectile)
 *  12 ТНТ                 (PrimedTnt)
 *  13 вагонетка с ТНТ     (MinecartTNT)
 *
 * Матрицы (строки = уровни брони 1..6):
 *  CHANCE  - шанс пробить первый слой брони (0..1); шанс выпадает один раз на снаряд (4-Б);
 *  DEPTH   - если шанс сработал, снаряд гарантированно проходит эту глубину в блоках;
 *  RADIUS  - радиус разрушения от взрыва: блоки брони в этом радиусе от центра взрыва
 *            ломаются, дальше взрыв броню не берёт (0 = броню взрывом не разрушить вовсе).
 *
 * Автопушечные снаряды (2-А): шанс сработал -> блок разрушается сразу и снаряд летит дальше;
 * шанс не сработал -> блок копит частичный урон CBC (ванильное накопление).
 * Пулемётный патрон (MachineGunProjectile) и прочие снаряды вне таблицы - ваниль.
 * Фугас (column 8) дополнительно наносит +10% урона (одну стадию) центральному блоку брони.
 *
 * Источники вне таблицы (TACZ-ракетницы, крипер, бед и т.п.) НЕ регулируются: для них
 * броня ведёт себя как обычный блок (vanilla blast resistance).
 */
public final class ArmorTiers {

    /** Источник вне таблицы (TACZ, крипер...) - vanilla-поведение. */
    public static final int COL_UNGOVERNED = -2;
    /** Снаряд/источник CBC вне таблицы - броню SAB не пробивает. */
    public static final int COL_NONE = -1;

    public static final int COL_AUTOCANNON_AP = 0;
    public static final int COL_AUTOCANNON_FLAK = 1;
    public static final int COL_SMOKE = 2;
    public static final int COL_FLUID = 3;
    public static final int COL_GRAPESHOT = 4;
    public static final int COL_SHRAPNEL = 5;
    public static final int COL_MORTAR_STONE = 6;
    public static final int COL_MORTAR_SHELL = 7;
    public static final int COL_HE = 8;
    public static final int COL_SOLID = 9;
    public static final int COL_AP_SHELL = 10;
    public static final int COL_AP_SHOT = 11;
    public static final int COL_TNT = 12;
    public static final int COL_TNT_MINECART = 13;

    /** Столбец фугасного снаряда: частичное пробитие +10% в повреждённый блок. */
    public static final int HE_PARTIAL_COLUMN = COL_HE;

    /** Шанс пробить первый слой (строки = tier 1..6, столбцы 0..13). */
    private static final float[][] CHANCE = {
            {0.85F, 0.30F, 0.10F, 0.50F, 1F, 1F, 1F, 1F, 1F, 1F, 1F, 1F, 1F, 1F},
            {0.50F, 0.05F, 0F, 0F, 0.05F, 0.70F, 1F, 0.80F, 1F, 1F, 1F, 1F, 1F, 1F},
            {0.15F, 0F, 0F, 0F, 0F, 0.10F, 0.30F, 0.30F, 0.50F, 1F, 1F, 1F, 1F, 1F},
            {0.05F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0F, 0.10F, 0.40F, 0.80F, 1F, 1F, 1F},
            {0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0.20F, 0.50F, 0.80F, 1F, 0.50F},
            {0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.20F, 0.70F, 0.20F, 0F}
    };

    /** Глубина пробития в блоках, если шанс сработал (строки = tier 1..6). */
    private static final int[][] DEPTH = {
            {3, 1, 1, 1, 2, 1, 6, 3, 3, 10, 5, 6, 5, 15},
            {1, 1, 0, 0, 1, 1, 3, 2, 2, 5, 4, 5, 5, 10},
            {1, 0, 0, 0, 0, 1, 2, 1, 1, 2, 3, 4, 4, 5},
            {0, 0, 0, 0, 0, 0, 1, 0, 1, 2, 2, 3, 2, 1},
            {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 2, 1, 1},
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 1, 0}
    };

    /** Радиус разрушения брони взрывом от центра (строки = tier 1..6). */
    private static final float[][] RADIUS = {
            {1, 2, 1, 2, 1, 1, 1, 5, 10, 1, 4, 1, 5, 15},
            {1, 1, 0, 0, 1, 1, 1, 2, 4, 1, 4, 1, 5, 10},
            {1, 0, 0, 0, 0, 1, 1, 1, 2, 1, 3, 1, 4, 5},
            {0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 2, 0, 2, 1},
            {0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 0, 1, 1},
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0}
    };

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

    /** Броня, которую снаряд проходит насквозь (жёсткость/прочность 0 -> CBC ломает блок). */
    public static final BlockArmorPropertiesProvider ZERO_ARMOR = new BlockArmorPropertiesProvider() {
        @Override
        public double hardness(Level level, BlockState state, BlockPos pos, boolean recurse) {
            return 0.0;
        }

        @Override
        public double toughness(Level level, BlockState state, BlockPos pos, boolean recurse) {
            return 0.0;
        }

        @Override
        public List<BlockState> containedBlockStates(Level level, BlockState state, BlockPos pos, boolean recurse) {
            return List.of(state);
        }
    };

    /** Сопротивление «непробиваемой» брони для взрывов. */
    public static final float INFINITE_RESISTANCE = 1.0E9F;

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
        // Незеритовые блоки SAB не трогаем (их в SAB 1.4.3 нет, но правило закреплено требованием).
        if (p.contains("netherite"))
            return 0;
        // 3-А: прочие бронеблоки SAB (nickelalloysteel, profiledsheeting, rainbowsteel и т.п.)
        // приравниваем к композитной броне; декоративные блоки (буквы Brass*, цифры, знаки,
        // вывески, картон и т.п.) не трогаем.
        if (p.contains("steel") || p.equals("profiledsheeting"))
            return 6;
        return 0;
    }

    /** Столбец таблицы для снаряда/источника кинетики (см. javadoc класса). */
    public static int columnOf(Entity source) {
        if (source == null)
            return COL_UNGOVERNED;
        if (source instanceof PrimedTnt)
            return COL_TNT;
        if (source instanceof MinecartTNT)
            return COL_TNT_MINECART;
        if (source instanceof APAutocannonProjectile)
            return COL_AUTOCANNON_AP;
        if (source instanceof FlakAutocannonProjectile)
            return COL_AUTOCANNON_FLAK;
        // Пулемётный патрон и прочие автопушечные снаряды - ванильное накопление урона (1-А).
        if (source instanceof AbstractAutocannonProjectile)
            return COL_NONE;
        if (source instanceof SmokeShellProjectile)
            return COL_SMOKE;
        if (source instanceof FluidShellProjectile)
            return COL_FLUID;
        if (source instanceof GrapeshotBagProjectile)
            return COL_GRAPESHOT;
        if (source instanceof ShrapnelShellProjectile)
            return COL_SHRAPNEL;
        if (source instanceof MortarStoneProjectile)
            return COL_MORTAR_STONE;
        if (source instanceof DropMortarShellProjectile)
            return COL_MORTAR_SHELL;
        if (source instanceof HEShellProjectile)
            return COL_HE;
        if (source instanceof SolidShotProjectile)
            return COL_SOLID;
        if (source instanceof APShellProjectile)
            return COL_AP_SHELL;
        if (source instanceof APShotProjectile)
            return COL_AP_SHOT;
        // Прочие снаряды CBC вне таблицы - броню SAB не пробивают.
        if (source instanceof AbstractCannonProjectile)
            return COL_NONE;
        // TACZ-ракетницы, крипер, бед, кристалл Энда и т.д. - без изменений.
        return COL_UNGOVERNED;
    }

    /**
     * Столбец таблицы для взрыва. Взрывы, создаваемые с source = null (FlakExplosion,
     * ShrapnelExplosion), опознаются по классу взрыва.
     */
    public static int columnOfExplosion(Explosion explosion, Entity source) {
        if (explosion instanceof ShrapnelExplosion)
            return COL_SHRAPNEL;
        if (explosion instanceof SmokeExplosion)
            return COL_SMOKE;
        if (explosion instanceof FluidExplosion)
            return COL_FLUID;
        if (explosion instanceof MortarStoneExplosion)
            return COL_MORTAR_STONE;
        if (explosion instanceof FlakExplosion)
            return COL_AUTOCANNON_FLAK;
        if (source instanceof PrimedTnt)
            return COL_TNT;
        if (source instanceof MinecartTNT)
            return COL_TNT_MINECART;
        if (source instanceof ShrapnelShellProjectile)
            return COL_SHRAPNEL;
        if (source instanceof SmokeShellProjectile)
            return COL_SMOKE;
        if (source instanceof FluidShellProjectile)
            return COL_FLUID;
        if (source instanceof MortarStoneProjectile)
            return COL_MORTAR_STONE;
        if (source instanceof DropMortarShellProjectile)
            return COL_MORTAR_SHELL;
        if (source instanceof HEShellProjectile)
            return COL_HE;
        if (source instanceof SolidShotProjectile)
            return COL_SOLID;
        if (source instanceof APShellProjectile)
            return COL_AP_SHELL;
        if (source instanceof APShotProjectile)
            return COL_AP_SHOT;
        if (source instanceof AbstractBigCannonProjectile || source instanceof AbstractCannonProjectile)
            return COL_NONE;
        return COL_UNGOVERNED;
    }

    /** Шанс пробить первый слой брони (0 для снарядов вне таблицы). */
    public static float chance(int column, int tier) {
        if (column < 0 || tier < 1 || tier > CHANCE.length)
            return 0F;
        return CHANCE[tier - 1][column];
    }

    /** Глубина пробития в блоках, если шанс сработал (0 для снарядов вне таблицы). */
    public static int depth(int column, int tier) {
        if (column < 0 || tier < 1 || tier > DEPTH.length)
            return 0;
        return DEPTH[tier - 1][column];
    }

    /** Радиус разрушения брони взрывом (0 для источников вне таблицы). */
    public static float explosionRadius(int column, int tier) {
        if (column < 0 || tier < 1 || tier > RADIUS.length)
            return 0F;
        return RADIUS[tier - 1][column];
    }

    /**
     * Максимальный радиус разрушения брони взрывом для столбца (по всем уровням брони).
     * Используется для ограничения области сканирования мира.
     */
    public static int maxExplosionRadius(int column) {
        if (column < 0 || column >= 14)
            return 0;
        int max = 0;
        for (float[] row : RADIUS)
            max = Math.max(max, (int) Math.ceil(row[column]));
        return max;
    }
}
