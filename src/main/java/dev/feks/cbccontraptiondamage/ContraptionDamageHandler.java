package dev.feks.cbccontraptiondamage;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Наносит блочный урон физическим постройкам (Sable-саблевелам).
 *
 * Блоки саблевела физически хранятся в том же ServerLevel в plot-пространстве
 * (plotyard), поэтому разрушение выполняется обычным destroyBlock по
 * plot-координатам. Sable сам подхватывает изменения блоков и пересчитывает
 * структурную целостность.
 *
 * Координатные гипотезы: центр взрыва может прийти и в plot-пространстве
 * (снаряды CBC, сущности захваченные на постройку — например ТНТ-вагонетка
 * на рельсах дирижабля), и в мировых координатах (взрывы рядом с постройкой).
 * Проверяются обе гипотезы.
 */
public final class ContraptionDamageHandler {

    private static final double DEFAULT_DAMAGE_SCALE = 2.0;

    private ContraptionDamageHandler() {
    }

    public static void applyTntMinecartBlast(ServerLevel level, Vec3 center) {
        if (!CfgContraptionDamage.isEnabled())
            return;
        double base = CfgContraptionDamage.CFG.minecartBaseBlastRadius.getF();
        if (base <= 0)
            return;
        double scan = CfgContraptionDamage.CFG.minecartCartScanRadius.getF();
        double bonusPerCart = CfgContraptionDamage.CFG.minecartBonusPerCart.getF();
        List<MinecartTNT> carts = level.getEntitiesOfClass(MinecartTNT.class,
                AABB.ofSize(center, scan * 2.0, scan * 2.0, scan * 2.0));
        int extraCarts = Math.max(0, carts.size() - 1);
        float blast = (float) Math.min(64.0, base + bonusPerCart * extraCarts);
        applyExplosion(level, center, blast);
    }

    public static void applyExplosion(ServerLevel level, Vec3 center, float radius) {
        if (radius <= 0)
            return;
        if (!CfgContraptionDamage.isEnabled())
            return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null)
            return;
        double multiplier = CfgContraptionDamage.CFG.splashMultiplier.getF();
        int maxBlocks = CfgContraptionDamage.CFG.splashMaxBlocks.get();
        double bonus = CfgContraptionDamage.CFG.splashRadiusBonus.getF();
        double effectiveRadius = radius + Math.max(0.0, bonus);
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved())
                continue;
            LevelPlot plot = subLevel.getPlot();
            Vec3 local = subLevel.logicalPose().transformPositionInverse(center);
            if (local.distanceToSqr(center) < 1.0E-4) {
                damageSphere(level, plot, center, effectiveRadius, multiplier, maxBlocks);
            } else {
                damageSphere(level, plot, center, effectiveRadius, multiplier, maxBlocks);
                damageSphere(level, plot, local, effectiveRadius, multiplier, maxBlocks);
            }
        }
    }

    public static void applyImpact(ServerLevel level, Vec3 plotPos) {
        if (!CfgContraptionDamage.isEnabled())
            return;
        SubLevel subLevel = Sable.HELPER.getContaining(level, plotPos);
        if (subLevel == null || subLevel.isRemoved())
            return;
        damageSphere(level, subLevel.getPlot(), plotPos, CfgContraptionDamage.CFG.directHitRadius.getF(),
                CfgContraptionDamage.CFG.directHitMultiplier.getF(), 200);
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
