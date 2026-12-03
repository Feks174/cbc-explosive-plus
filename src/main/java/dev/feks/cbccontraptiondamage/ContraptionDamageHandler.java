package dev.feks.cbccontraptiondamage;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.MinecartTNT;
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
 * ТНТ-вагонетки: mixin на MinecartTNT.explode усиливает волну урона по
 * штуковинам и физпостройкам; чем больше вагонеток рядом, тем сильнее взрыв.
 */
public final class ContraptionDamageHandler {

    private static final double DEFAULT_DAMAGE_SCALE = 2.0;
    private static final double MINECART_BASE_BLAST_RADIUS = 6.0;
    private static final double MINECART_BONUS_PER_CART = 2.0;
    private static final double MINECART_SCAN_RADIUS = 8.0;

    private ContraptionDamageHandler() {
    }

    public static void applyTntMinecartBlast(ServerLevel level, Vec3 center) {
        double scan = MINECART_SCAN_RADIUS;
        List<MinecartTNT> carts = level.getEntitiesOfClass(MinecartTNT.class,
                AABB.ofSize(center, scan * 2.0, scan * 2.0, scan * 2.0));
        int extraCarts = Math.max(0, carts.size() - 1);
        float blast = (float) Math.min(64.0, MINECART_BASE_BLAST_RADIUS + MINECART_BONUS_PER_CART * extraCarts);
        applyExplosion(level, center, blast);
    }

    public static void applyExplosion(ServerLevel level, Vec3 center, float radius) {
        if (radius <= 0)
            return;
        double effectiveRadius = radius + 2.0;
        applyToSableSubLevels(level, center, effectiveRadius);
        applyToCreateContraptions(level, center, effectiveRadius);
        chainDetonateNearbyCarts(level, center);
    }

    /**
     * Принцип бомбы: взрыв-взрыватель (блок динамита) детонирует, вагонетки
     * "подхватывают" его и взрываются сами. Взрыв вагонетки, находящейся в
     * физизированном состоянии (на рельсах физической постройки), может не
     * доходить до блоков постройки, поэтому урон от цепного подрыва применяется
     * сразу в точке взрыва-взрывателя: его координаты заведомо корректны, потому
     * что сам этот взрыв наносит урон штатно. Чем больше вагонеток рядом, тем
     * сильнее волна.
     */
    private static void chainDetonateNearbyCarts(ServerLevel level, Vec3 center) {
        List<MinecartTNT> carts = level.getEntitiesOfClass(MinecartTNT.class,
                AABB.ofSize(center, MINECART_SCAN_RADIUS * 2.0, MINECART_SCAN_RADIUS * 2.0, MINECART_SCAN_RADIUS * 2.0));
        if (carts.isEmpty())
            return;
        float blast = (float) Math.min(64.0, MINECART_BASE_BLAST_RADIUS + MINECART_BONUS_PER_CART * (carts.size() - 1)) + 2.0f;
        applyToSableSubLevels(level, center, blast);
        applyToCreateContraptions(level, center, blast);
    }

    public static void applyImpact(ServerLevel level, Vec3 plotPos) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, plotPos);
        if (subLevel == null || subLevel.isRemoved())
            return;
        damageSphere(level, subLevel.getPlot(), plotPos, 1.75, 1.0, 200);
    }

    private static void applyToSableSubLevels(ServerLevel level, Vec3 center, double effectiveRadius) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null)
            return;
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved())
                continue;
            LevelPlot plot = subLevel.getPlot();
            Vec3 local = subLevel.logicalPose().transformPositionInverse(center);
            if (local.distanceToSqr(center) < 1.0E-4) {
                damageSphere(level, plot, center, effectiveRadius, 1.0, 400);
            } else {
                damageSphere(level, plot, center, effectiveRadius, 1.0, 400);
                damageSphere(level, plot, local, effectiveRadius, 1.0, 400);
            }
        }
    }

    private static void applyToCreateContraptions(ServerLevel level, Vec3 center, double effectiveRadius) {
        List<AbstractContraptionEntity> contraptions = level.getEntitiesOfClass(AbstractContraptionEntity.class,
                new AABB(center, center).inflate(effectiveRadius + 8.0));
        for (AbstractContraptionEntity entity : contraptions) {
            if (entity.isRemoved())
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
                double impact = (1.0 - dist / effectiveRadius) * effectiveRadius * DEFAULT_DAMAGE_SCALE;
                if (impact <= state.getBlock().getExplosionResistance() * 0.3)
                    continue;
                targets.add(pos);
                if (targets.size() >= 400)
                    break;
            }
            for (BlockPos pos : targets)
                entity.setBlock(pos, new StructureBlockInfo(pos, Blocks.AIR.defaultBlockState(), null));
        }
    }

    private static void damageSphere(ServerLevel level, LevelPlot plot, Vec3 center, double radius,
                                     double multiplier, int maxBlocks) {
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
            double impact = (1.0 - dist / radius) * radius * DEFAULT_DAMAGE_SCALE * multiplier;
            if (impact <= state.getBlock().getExplosionResistance() * 0.3)
                continue;
            level.destroyBlock(pos.immutable(), false);
            destroyed++;
        }
    }
}
