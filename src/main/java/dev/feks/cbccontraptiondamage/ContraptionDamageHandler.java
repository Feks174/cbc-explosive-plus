package dev.feks.cbccontraptiondamage;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Наносит блочный урон физическим постройкам (Sable-саблевелам).
 *
 * Блоки саблевела физически хранятся в том же ServerLevel в plot-пространстве
 * (plotyard), поэтому разрушение выполняется обычным destroyBlock по
 * plot-координатам. Sable сам подхватывает изменения блоков и пересчитывает
 * структурную целостность.
 *
 * Координатные гипотезы: взрывы CBC-снарядов рядом с постройкой приходят уже
 * в plot-пространстве, взрывы в обычном мире — в мировых координатах.
 * Для каждого саблевела выбирается гипотеза: если центр уже внутри границ
 * плота — считаем его plot-координатой, иначе преобразуем из мира через
 * logicalPose().transformPositionInverse. Отсев мусорных кандидатов — по
 * границам плота.
 */
public final class ContraptionDamageHandler {

    private static final int MAX_BLOCKS_PER_BLAST = 400;
    private static final double IMPACT_DIRECT_RADIUS = 1.75;
    private static final double DAMAGE_SCALE = 2.0;

    private ContraptionDamageHandler() {
    }

    public static void applyExplosion(ServerLevel level, Vec3 center, float radius) {
        if (radius <= 0)
            return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null)
            return;
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved())
                continue;
            LevelPlot plot = subLevel.getPlot();
            if (plot.contains(center)) {
                damageSphere(level, plot, center, radius);
            } else {
                Vec3 local = subLevel.logicalPose().transformPositionInverse(center);
                damageSphere(level, plot, local, radius);
            }
        }
    }

    public static void applyImpact(ServerLevel level, Vec3 plotPos) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, plotPos);
        if (subLevel == null || subLevel.isRemoved())
            return;
        damageSphere(level, subLevel.getPlot(), plotPos, IMPACT_DIRECT_RADIUS);
    }

    private static void damageSphere(ServerLevel level, LevelPlot plot, Vec3 center, double radius) {
        BlockPos min = BlockPos.containing(center.x - radius, center.y - radius, center.z - radius);
        BlockPos max = BlockPos.containing(center.x + radius, center.y + radius, center.z + radius);
        BoundingBox3ic bounds = plot.getBoundingBox();
        if (!bounds.intersects(min.getX(), min.getY(), min.getZ(),
                max.getX() + 1, max.getY() + 1, max.getZ() + 1))
            return;

        int destroyed = 0;
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (destroyed >= MAX_BLOCKS_PER_BLAST)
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
            double impact = (1.0 - dist / radius) * radius * DAMAGE_SCALE;
            if (impact <= state.getBlock().getExplosionResistance() * 0.3)
                continue;
            level.destroyBlock(pos.immutable(), false);
            destroyed++;
        }
    }
}
