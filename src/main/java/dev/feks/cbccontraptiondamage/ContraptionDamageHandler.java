package dev.feks.cbccontraptiondamage;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Наносит урон физическим постройкам (Sable-саблевелы) и обычным Create-штуковинам
 * (поезда, фермы, поворотные механизмы и т.д.).
 *
 * Sable (1.14.4): блоки физических построек хранятся в том же ServerLevel в plot-координатах
 * (~20 млн блоков). НЕ-броневые блоки подуровня разрушает сам Sable, пере-проигрывая лучи
 * взрыва (sable.mixins.json:explosion.ExplosionMixin) через тот же damageCalculator, где
 * радиусную модель брони SAB считает ExplosionDamageCalculatorMixin. Здесь мы добавляем:
 *  - точный проход по радиусу ТАБЛИЦЫ для брони SAB в plot-пространстве (ванильные лучи
 *    достают только ~4.8 блока от центра взрыва, а в таблице есть радиусы 10 и 15);
 *  - накопление урона фугаса (+10% за попадание в радиусе таблицы, без затухания,
 *    разрушение на 10-м попадании).
 *
 * Create-штуковины: блоки не лежат в мире, а хранятся внутри сущности
 * AbstractContraptionEntity. Урон наносится через публичный API
 * AbstractContraptionEntity.setBlock: блок внутри штуковины заменяется на
 * воздух, Create сам синхронизирует изменение клиентам. Для блоков брони SAB
 * внутри штуковины применяется радиусное правило таблицы RADIUS[col][tier],
 * т.к. ванильного пути для них не существует.
 */
public final class ContraptionDamageHandler {

    /**
     * Множитель дальности для НЕтабличных блоков: vanilla-лучи взрыва добивают
     * блоки примерно до 0.7-1.3 радиуса от центра, берём верхнюю границу 1.3.
     */
    private static final double REACH_FACTOR = 1.3;
    private static final int MAX_BLOCKS_PER_EXPLOSION = 400;

    /**
     * 1.14.1: постоянный счётчик фугасных чипов (+10% за попадание) по блокам брони SAB.
     * В отличие от PartialBlockDamageManager CBC прогресс здесь НЕ затухает со временем:
     * 10 попаданий фугасом в один и тот же блок -> блок разрушается. Ключ: измерение + позиция.
     */
    private static final Map<String, Integer> HE_CHIPS = new HashMap<>();
    /** 10 попаданий x 10% = 100% -> разрушение. */
    private static final int HE_CHIPS_TO_BREAK = 10;
    /** Защита от переполнения памяти (позиции уже разрушенных/забытых блоков). */
    private static final int HE_CHIPS_MAX_ENTRIES = 65536;

    private ContraptionDamageHandler() {
    }

    /**
     * 1.14.3: загружен ли чанк (БЕЗ генерации). Ванильный getBlockState на незагруженном чанке
     * синхронно генерирует его, что валило генерацию мира. Для plot-чанков Sable хук
     * sable.plot.ServerChunkCacheMixin корректно отвечает на hasChunk. Любой прямой доступ к
     * миру из этого класса обязан сначала проверять этот флаг.
     */
    private static boolean chunkLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /**
     * column - столбец таблицы пробития (ArmorTiers.columnOfExplosion).
     * Фугас (column 8): в радиусе таблицы накапливает +10% урона блокам брони SAB
     * (прямого разрушения нет); разрушение при 10 накоплениях.
     * Прочие взрывы: броня SAB в радиусе таблицы разрушается (мир + plot-пространство Sable).
     */
    public static void applyExplosion(ServerLevel level, Vec3 center, float radius, int column) {
        if (radius <= 0)
            return;
        double effectiveRadius = radius * REACH_FACTOR;
        applyToSableSubLevels(level, center, column);
        applyToCreateContraptions(level, center, effectiveRadius, column);
        if (column == ArmorTiers.COL_HE)
            chipArmorInRadius(level, center, column);
        else
            applyToWorldArmor(level, center, column);
    }

    /**
     * 1.14.4: прямое попадание снаряда больше НЕ наносит сферический урон блокам подуровня -
     * сплэш-взрыв при попадании уже регулируется радиусной моделью (ExplosionDamageCalculatorMixin,
     * с учётом plot-координат Sable) и точным проходом applyToSableArmor. Раньше damageSphere
     * дублировал разрушение (двойной урон -> "воронки").
     */
    public static void applyImpact(ServerLevel level, Vec3 plotPos, int column) {
        // Ничего не делаем: урон попадания считается через взрыв сплэша.
    }

    /**
     * 1.14.4: точное радиусное правило таблицы для брони SAB в plot-пространстве каждого
     * подуровня (взрыв произошёл в мировых координатах, центр пересчитывается в plot).
     */
    private static void applyToSableSubLevels(ServerLevel level, Vec3 center, int column) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null)
            return;
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved())
                continue;
            Vec3 local = subLevel.logicalPose().transformPositionInverse(center);
            if (column == ArmorTiers.COL_HE)
                chipArmorInRadius(level, local, column);
            else
                applySableArmorInRadius(level, local, column);
        }
    }

    /** Точный проход по радиусу таблицы для брони SAB (мир или plot-пространство). */
    private static void applyArmorInRadius(ServerLevel level, Vec3 center, int column) {
        if (column < 0)
            return;
        int maxRadius = ArmorTiers.maxExplosionRadius(column);
        if (maxRadius < 1)
            return;
        BlockPos origin = BlockPos.containing(center);
        if (!chunkLoaded(level, origin))
            return;
        Vec3 originCenter = Vec3.atCenterOf(origin);
        int r = Math.min(maxRadius, 16);
        int broken = 0;
        int lastCX = Integer.MIN_VALUE;
        int lastCZ = Integer.MIN_VALUE;
        boolean lastLoaded = false;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (broken >= MAX_BLOCKS_PER_EXPLOSION)
                break;
            BlockState state = level.getBlockState(pos);
            int tier = ArmorTiers.tierOf(state);
            if (tier <= 0)
                continue;
            float radius = ArmorTiers.explosionRadius(column, tier);
            if (radius < 1.0F)
                continue;
            if (originCenter.distanceTo(Vec3.atCenterOf(pos)) > radius + 1.0E-4)
                continue;
            if (state.getDestroySpeed(level, pos) < 0)
                continue;
            level.destroyBlock(pos.immutable(), false);
            broken++;
        }
    }

    /** Точный проход по радиусу таблицы для брони SAB в plot-пространстве подуровня. */
    private static void applySableArmorInRadius(ServerLevel level, Vec3 plotCenter, int column) {
        applyArmorInRadius(level, plotCenter, column);
    }

    /** Точный проход по радиусу таблицы для брони SAB, стоящей в мире напрямую. */
    private static void applyToWorldArmor(ServerLevel level, Vec3 center, int column) {
        applyArmorInRadius(level, center, column);
    }

    private static void applyToCreateContraptions(ServerLevel level, Vec3 center, double effectiveRadius, int column) {
        List<AbstractContraptionEntity> contraptions = level.getEntitiesOfClass(AbstractContraptionEntity.class,
                new AABB(center, center).inflate(effectiveRadius + 8.0));
        for (AbstractContraptionEntity entity : contraptions) {
            if (entity.isRemoved() || entity.level().isClientSide)
                continue;
            // Trains are fully immune to explosion damage (only other contraptions are damageable)
            if (entity instanceof CarriageContraptionEntity)
                continue;
            Contraption contraption = entity.getContraption();
            if (contraption == null)
                continue;
            Vec3 localCenter = entity.toLocalVector(center, 1.0f);
            // 1.14.2: для радиусного правила таблицы центр тоже приводится к сетке блоков
            // (позиция сущности смещена от центра блока, из-за чего соседние блоки при R=1
            // оказывались дальше радиуса).
            Vec3 localOrigin = Vec3.atCenterOf(BlockPos.containing(localCenter));
            List<BlockPos> targets = new ArrayList<>();
            for (Map.Entry<BlockPos, StructureBlockInfo> entry : contraption.getBlocks().entrySet()) {
                BlockPos pos = entry.getKey();
                BlockState state = entry.getValue().state();
                if (state.isAir())
                    continue;
                if (state.getBlock().getExplosionResistance() < 0)
                    continue;
                double dist = Vec3.atCenterOf(pos).distanceTo(localCenter);
                int tier = ArmorTiers.tierOf(state);
                if (tier > 0 && column != ArmorTiers.COL_UNGOVERNED) {
                    // Внутри Create-штуковины ванильного пути нет - радиусное правило
                    // таблицы применяется здесь напрямую.
                    if (column == ArmorTiers.COL_NONE)
                        continue;
                    float armorRadius = ArmorTiers.explosionRadius(column, tier);
                    double armorDist = Vec3.atCenterOf(pos).distanceTo(localOrigin);
                    if (armorRadius < 1.0F || armorDist > armorRadius + 1.0E-4)
                        continue;
                } else {
                    if (dist > effectiveRadius)
                        continue;
                    double impact = (1.0 - dist / effectiveRadius) * effectiveRadius;
                    if (impact <= state.getBlock().getExplosionResistance())
                        continue;
                }
                targets.add(pos);
                if (targets.size() >= MAX_BLOCKS_PER_EXPLOSION)
                    break;
            }
            for (BlockPos pos : targets)
                entity.setBlock(pos, new StructureBlockInfo(pos, Blocks.AIR.defaultBlockState(), null));
        }
    }

    /**
     * Фугас (+10%): накапливается ПОСТОЯННО (1.14.1): каждое попадание фугаса по блоку брони SAB
     * в радиусе таблицы добавляет +1 к постоянному счётчику; 10 попаданий -> блок разрушается.
     * Прогресс не восстанавливается со временем (ванильный BLOCK_DAMAGE оставлен только для
     * визуальных трещин - его прогресс затухает и до разрушения не доводит).
     */
    private static void chipArmorInRadius(ServerLevel level, Vec3 center, int column) {
        int maxRadius = ArmorTiers.maxExplosionRadius(column);
        if (maxRadius < 1)
            return;
        BlockPos origin = BlockPos.containing(center);
        if (!chunkLoaded(level, origin))
            return;
        Vec3 originCenter = Vec3.atCenterOf(origin);
        int r = Math.min(maxRadius, 16);
        int lastCX = Integer.MIN_VALUE;
        int lastCZ = Integer.MIN_VALUE;
        boolean lastLoaded = false;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            int cx = pos.getX() >> 4;
            int cz = pos.getZ() >> 4;
            if (cx != lastCX || cz != lastCZ) {
                lastCX = cx;
                lastCZ = cz;
                lastLoaded = chunkLoaded(level, pos);
            }
            if (!lastLoaded)
                continue;
            BlockState state = level.getBlockState(pos);
            if (ArmorTiers.tierOf(state) <= 0)
                continue;
            float radius = ArmorTiers.explosionRadius(column, ArmorTiers.tierOf(state));
            if (radius < 1.0F)
                continue;
            if (originCenter.distanceTo(Vec3.atCenterOf(pos)) > radius + 1.0E-4)
                continue;
            chipBlock(level, pos.immutable(), state);
        }
    }

    /** Один фугасный чип по блоку брони: +1 к постоянному счётчику, 10 -> разрушение. */
    private static void chipBlock(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.canBeReplaced() || state.getDestroySpeed(level, pos) < 0)
            return;
        String key = level.dimension().location() + "|" + pos.asLong();
        if (HE_CHIPS.size() > HE_CHIPS_MAX_ENTRIES)
            HE_CHIPS.clear();
        int chips = HE_CHIPS.merge(key, 1, Integer::sum);
        if (chips >= HE_CHIPS_TO_BREAK) {
            HE_CHIPS.remove(key);
            level.destroyBlock(pos, false);
            return;
        }
        // Визуальные трещины от CBC (их прогресс затухает - реальное разрушение считает HE_CHIPS).
        float toughness = (float) BlockArmorPropertiesHandler.getProperties(state)
                .toughness(level, state, pos, true);
        if (toughness > 0)
            CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos, toughness, state, level);
    }
}
