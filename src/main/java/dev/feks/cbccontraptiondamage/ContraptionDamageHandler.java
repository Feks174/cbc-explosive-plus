package dev.feks.cbccontraptiondamage;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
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
 * Sable: блоки хранятся в том же ServerLevel в plot-пространстве, разрушение
 * выполняется destroyBlock по plot-координатам. Проверяются обе координатные
 * гипотезы центра взрыва (plot-пространство и мировые координаты).
 *
 * Create-штуковины: блоки не лежат в мире, а хранятся внутри сущности
 * AbstractContraptionEntity. Урон наносится через публичный API
 * AbstractContraptionEntity.setBlock: блок внутри штуковины заменяется на
 * воздух, Create сам синхронизирует изменение клиентам. Для блоков брони SAB
 * внутри штуковины применяется радиусное правило таблицы RADIUS[col][tier],
 * т.к. ванильного пути для них не существует.
 *
 * Фугас (column 8): помимо радиусного разрушения накапливает ПОСТОЯННЫЙ урон (+10% за попадание,
 * без восстановления со временем; 10 попаданий в один блок -> разрушение) центральному блоку
 * брони, который выстоял.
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
     * синхронно генерирует его; в plot-координатах Sable (~20 млн блоков) это зависало игру и
     * валило генерацию мира (Aquifer ArrayIndexOutOfBoundsException). Любой прямой доступ к
     * миру из этого класса обязан сначала проверять этот флаг.
     */
    private static boolean chunkLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /**
     * column - столбец таблицы пробития (ArmorTiers.columnOfExplosion).
     * Для блоков брони SAB при регулируемом столбце сфера применяет радиусное
     * правило таблицы; их разрушение в мире/plot-пространстве также выполняет
     * ванильный путь + ExplosionDamageCalculatorMixin.
     */
    public static void applyExplosion(ServerLevel level, Vec3 center, float radius, int column) {
        if (radius <= 0)
            return;
        double effectiveRadius = radius * REACH_FACTOR;
        applyToSableSubLevels(level, center, effectiveRadius, column);
        applyToCreateContraptions(level, center, effectiveRadius, column);
        // 1.14.2: точное применение радиуса таблицы к блокам брони SAB в мире - ванильные лучи
        // взрыва физически достают только ~4.8 блока от центра, а в таблице есть радиусы 10 и 15.
        applyToWorldArmor(level, center, column);
        // Фугас: +10% центральному блоку брони, который выстоял.
        if (column == ArmorTiers.HE_PARTIAL_COLUMN)
            chipArmorBlock(level, center);
    }

    public static void applyImpact(ServerLevel level, Vec3 plotPos, int column) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, plotPos);
        if (subLevel == null || subLevel.isRemoved())
            return;
        // Радиус прямого попадания = радиус осколочного взрыва CBC (spall, 2.0).
        // Блоки брони SAB при регулируемом столбце не трогаем сферой: их пробитие
        // считает сама баллистика CBC + таблица (см. миксины кинетики).
        damageSphere(level, subLevel.getPlot(), plotPos, 2.0, 1.0, 200, column);
    }

    private static void applyToSableSubLevels(ServerLevel level, Vec3 center, double effectiveRadius, int column) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null)
            return;
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved())
                continue;
            LevelPlot plot = subLevel.getPlot();
            Vec3 local = subLevel.logicalPose().transformPositionInverse(center);
            if (local.distanceToSqr(center) < 1.0E-4) {
                damageSphere(level, plot, center, effectiveRadius, 1.0, MAX_BLOCKS_PER_EXPLOSION, column);
            } else {
                damageSphere(level, plot, center, effectiveRadius, 1.0, MAX_BLOCKS_PER_EXPLOSION, column);
                damageSphere(level, plot, local, effectiveRadius, 1.0, MAX_BLOCKS_PER_EXPLOSION, column);
                if (column == ArmorTiers.HE_PARTIAL_COLUMN)
                    chipArmorBlock(level, local);
            }
        }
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
     * 1.14.2: точное радиусное правило таблицы для блоков брони SAB, стоящих в мире напрямую.
     * Ванильные лучи взрыва (ServerExplosion) физически сэмплируют только ~4.8 блока от центра
     * (16 шагов по 0.3) при любом радиусе ТНТ, поэтому дальние ячейки таблицы (радиус 5, 10, 15)
     * раньше не доставались. Здесь броня разрушается строго по RADIUS[column][tier] от центра
     * блока взрыва. Применяется в том же пространстве, где произошёл взрыв (мир или plot).
     */
    private static void applyToWorldArmor(ServerLevel level, Vec3 center, int column) {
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

    private static void damageSphere(ServerLevel level, LevelPlot plot, Vec3 center, double radius,
                                     double multiplier, int maxBlocks, int column) {
        BlockPos min = BlockPos.containing(center.x - radius, center.y - radius, center.z - radius);
        BlockPos max = BlockPos.containing(center.x + radius, center.y + radius, center.z + radius);
        BoundingBox3ic bounds = plot.getBoundingBox();
        if (!bounds.intersects(min.getX(), min.getY(), min.getZ(),
                max.getX() + 1, max.getY() + 1, max.getZ() + 1))
            return;

        int destroyed = 0;
        int lastCX = Integer.MIN_VALUE;
        int lastCZ = Integer.MIN_VALUE;
        boolean lastLoaded = false;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (destroyed >= maxBlocks)
                break;
            double dist = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).distanceTo(center);
            if (dist > radius)
                continue;
            if (!plot.contains(new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)))
                continue;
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
            if (state.isAir())
                continue;
            if (state.getDestroySpeed(level, pos) < 0)
                continue;
            // Блоки брони SAB при регулируемом столбце сферой не трогаем:
            // их разрушает ванильный/путь Sable + радиусное правило таблицы
            // (иначе урон задваивается и броня теряет прочность).
            if (column != ArmorTiers.COL_UNGOVERNED && ArmorTiers.tierOf(state) > 0)
                continue;
            double impact = (1.0 - dist / radius) * radius * multiplier;
            if (impact <= state.getBlock().getExplosionResistance())
                continue;
            level.destroyBlock(pos.immutable(), false);
            destroyed++;
        }
    }

    /**
     * Фугас (+10%): накапливается ПОСТОЯННО (1.14.1): каждое попадание фугаса по блоку брони SAB,
     * который выстоял, добавляет +1 к постоянному счётчику; 10 попаданий -> блок разрушается.
     * Прогресс не восстанавливается со временем (ванильный BLOCK_DAMAGE оставлен только для
     * визуальных трещин - его прогресс затухает и до разрушения не доводит).
     */
    private static void chipArmorBlock(ServerLevel level, Vec3 center) {
        BlockPos pos = BlockPos.containing(center);
        if (!chunkLoaded(level, pos))
            return;
        BlockState state = level.getBlockState(pos);
        if (ArmorTiers.tierOf(state) <= 0)
            return;
        if (state.isAir() || state.canBeReplaced() || state.getDestroySpeed(level, pos) < 0)
            return;
        String key = level.dimension().location() + "|" + pos.asLong();
        if (HE_CHIPS.size() > HE_CHIPS_MAX_ENTRIES)
            HE_CHIPS.clear();
        int chips = HE_CHIPS.merge(key, 1, Integer::sum);
        if (chips >= HE_CHIPS_TO_BREAK) {
            HE_CHIPS.remove(key);
            level.destroyBlock(pos.immutable(), false);
            return;
        }
        // Визуальные трещины от CBC (их прогресс затухает - реальное разрушение считает HE_CHIPS).
        float toughness = (float) BlockArmorPropertiesHandler.getProperties(state)
                .toughness(level, state, pos.immutable(), true);
        if (toughness > 0)
            CreateBigCannons.BLOCK_DAMAGE.damageBlock(pos.immutable(), toughness, state, level);
    }
}
