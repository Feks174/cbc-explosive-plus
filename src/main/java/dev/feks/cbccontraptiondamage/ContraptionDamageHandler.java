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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Наносит блочный урон физическим постройкам (Sable-саблевелы) и обычным
 * Create-штуковинам (поезда, фермы, поворотные механизмы и т.д.).
 *
 * Sable: блоки хранятся в том же ServerLevel в plot-пространстве, разрушение
 * выполняется destroyBlock по plot-координатам. Проверяются обе координатные
 * гипотезы центра взрыва (plot-пространство и мировые координаты).
 *
 * Create-штуковины: блоки не лежат в мире, а хранятся внутри сущности
 * AbstractContraptionEntity. Урон наносится через публичный API
 * AbstractContraptionEntity.setBlock: блок внутри штуковины заменяется на
 * воздух, Create сам синхронизирует изменение клиентам и учтёт его при
 * разборке штуковины. Центр взрыва переводится в локальные координаты
 * штуковины через toLocalVector.
 *
 * ВАЖНО (1.12.3): математика урона приведена к vanilla-модели взрыва, чтобы
 * офизиченные блоки держали удар точно так же, как те же блоки в мире.
 * Vanilla/CBC-взрыв уничтожает блок, только если импульс взрыва в его точке
 * (максимально ~1.3 радиуса, с затуханием по расстоянию) ПРОЕВАЕТ его
 * blast resistance. Прежняя модель (множитель 2.0, надбавка +2 к радиусу,
 * порог resistance*0.3) пробивала броню в ~3-4 раза сильнее vanilla, из-за
 * чего офизиченные бронеблоки (Steel Armor Blocks: сталь 15, двойная 22,
 * хард 37) «теряли прочность» против обычных фугасов и каморных снарядов.
 */
public final class ContraptionDamageHandler {

    /**
     * Множитель дальности: vanilla-лучи взрыва добивают блоки примерно до
     * 0.7-1.3 радиуса от центра, берём верхнюю границу 1.3.
     */
    private static final double REACH_FACTOR = 1.3;
    private static final int MAX_BLOCKS_PER_EXPLOSION = 400;

    private ContraptionDamageHandler() {
    }

    /**
     * rank — ранг источника взрыва по таблице уровней брони (ArmorTiers.rankOf).
     * Для бронеблоков SAB при регулируемом источнике сфера не применяется:
     * их разрушает ванильный/путь Sable + CBC с учётом таблицы
     * (см. ExplosionDamageCalculatorMixin), чтобы не задваивать урон.
     */
    public static void applyExplosion(ServerLevel level, Vec3 center, float radius, int rank) {
        if (radius <= 0)
            return;
        double effectiveRadius = radius * REACH_FACTOR;
        applyToSableSubLevels(level, center, effectiveRadius, rank);
        applyToCreateContraptions(level, center, effectiveRadius, rank);
    }

    public static void applyImpact(ServerLevel level, Vec3 plotPos, int rank) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, plotPos);
        if (subLevel == null || subLevel.isRemoved())
            return;
        // Радиус прямого попадания = радиус осколочного взрыва CBC (spall, 2.0).
        // С vanilla-математикой это означает: слабые материалы (стекло, земля,
        // дерево) пробиваются прямым попаданием, а броня (resistance >= 3)
        // держит и разрушается только настоящим пробитием/взрывом снаряда.
        // Бронеблоки SAB при регулируемом источнике (любой CBC-снаряд) не
        // трогаем: их пробитие считает сама баллистика CBC + таблица уровней.
        damageSphere(level, subLevel.getPlot(), plotPos, 2.0, 1.0, 200, rank);
    }

    private static void applyToSableSubLevels(ServerLevel level, Vec3 center, double effectiveRadius, int rank) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null)
            return;
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved())
                continue;
            LevelPlot plot = subLevel.getPlot();
            Vec3 local = subLevel.logicalPose().transformPositionInverse(center);
            if (local.distanceToSqr(center) < 1.0E-4) {
                damageSphere(level, plot, center, effectiveRadius, 1.0, MAX_BLOCKS_PER_EXPLOSION, rank);
            } else {
                damageSphere(level, plot, center, effectiveRadius, 1.0, MAX_BLOCKS_PER_EXPLOSION, rank);
                damageSphere(level, plot, local, effectiveRadius, 1.0, MAX_BLOCKS_PER_EXPLOSION, rank);
            }
        }
    }

    private static void applyToCreateContraptions(ServerLevel level, Vec3 center, double effectiveRadius, int rank) {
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
            List<BlockPos> targets = new ArrayList<>();
            for (Map.Entry<BlockPos, StructureBlockInfo> entry : contraption.getBlocks().entrySet()) {
                BlockPos pos = entry.getKey();
                BlockState state = entry.getValue().state();
                if (state.isAir())
                    continue;
                if (state.getBlock().getExplosionResistance() < 0)
                    continue;
                double dist = Vec3.atCenterOf(pos).distanceTo(localCenter);
                if (dist > effectiveRadius)
                    continue;
                double impact = (1.0 - dist / effectiveRadius) * effectiveRadius;
                int tier = ArmorTiers.tierOf(state);
                if (tier > 0 && rank != ArmorTiers.RANK_UNGOVERNED) {
                    // Внутри Create-штуковины ванильного пути нет — таблица
                    // уровней применяется здесь напрямую.
                    if (!ArmorTiers.canPenetrate(rank, tier))
                        continue;
                } else if (impact <= state.getBlock().getExplosionResistance()) {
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

    private static void damageSphere(ServerLevel level, LevelPlot plot, Vec3 center, double radius,
                                     double multiplier, int maxBlocks, int rank) {
        BlockPos min = BlockPos.containing(center.x - radius, center.y - radius, center.z - radius);
        BlockPos max = BlockPos.containing(center.x + radius, center.y + radius, center.z + radius);
        BoundingBox3ic bounds = plot.getBoundingBox();
        if (!bounds.intersects(min.getX(), min.getY(), min.getZ(),
                max.getX() + 1, max.getY() + 1, max.getZ() + 1))
            return;

        int destroyed = 0;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (destroyed >= maxBlocks)
                break;
            double dist = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5).distanceTo(center);
            if (dist > radius)
                continue;
            if (!plot.contains(new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)))
                continue;
            BlockState state = level.getBlockState(pos);
            if (state.isAir())
                continue;
            if (state.getDestroySpeed(level, pos) < 0)
                continue;
            // Бронеблоки SAB при регулируемом источнике не трогаем сферой:
            // их разрушает ванильный/путь Sable + CBC с учётом таблицы уровней
            // (иначе урон задваивается и броня теряет прочность).
            if (rank != ArmorTiers.RANK_UNGOVERNED && ArmorTiers.tierOf(state) > 0)
                continue;
            double impact = (1.0 - dist / radius) * radius * multiplier;
            if (impact <= state.getBlock().getExplosionResistance())
                continue;
            level.destroyBlock(pos.immutable(), false);
            destroyed++;
        }
    }
}
