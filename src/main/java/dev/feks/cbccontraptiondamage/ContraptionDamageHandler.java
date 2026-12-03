package dev.feks.cbccontraptiondamage;

import com.mojang.logging.LogUtils;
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
import org.slf4j.Logger;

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
 * Проверяются обе гипотезы: сырые координаты и преобразованные через
 * logicalPose().transformPositionInverse. Отсев мусорных кандидатов — по
 * границам плота.
 */
public final class ContraptionDamageHandler {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double DEFAULT_DAMAGE_SCALE = 2.0;

    private ContraptionDamageHandler() {
    }

    public static void applyExplosion(ServerLevel level, Vec3 center, float radius) {
        if (radius <= 0)
            return;
        if (!ContraptionDamageConfig.SPEC.isLoaded() || !ContraptionDamageConfig.SPLASH_ENABLED.get())
            return;
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            if (debug())
                LOGGER.info("[CBC Contraption Damage] explosion at ({}, {}, {}) r={}: no sublevel container in this level",
                        center.x, center.y, center.z, radius);
            return;
        }
        double multiplier = ContraptionDamageConfig.SPLASH_MULTIPLIER.get();
        double effectiveRadius = radius + Math.max(0.0, ContraptionDamageConfig.SPLASH_RADIUS_BONUS.get());
        int maxBlocks = ContraptionDamageConfig.SPLASH_MAX_BLOCKS.get();
        List<? extends SubLevel> subLevels = container.getAllSubLevels();
        if (debug())
            LOGGER.info("[CBC Contraption Damage] explosion at ({}, {}, {}) r={} effective={} sublevels={}",
                    center.x, center.y, center.z, radius, effectiveRadius, subLevels.size());
        for (SubLevel subLevel : subLevels) {
            if (subLevel.isRemoved())
                continue;
            LevelPlot plot = subLevel.getPlot();
            Vec3 local = subLevel.logicalPose().transformPositionInverse(center);
            int destroyedRaw = damageSphere(level, plot, center, effectiveRadius, multiplier, maxBlocks);
            int destroyedLocal = 0;
            if (local.distanceToSqr(center) >= 1.0E-4)
                destroyedLocal = damageSphere(level, plot, local, effectiveRadius, multiplier, maxBlocks);
            if (debug())
                LOGGER.info("[CBC Contraption Damage] sublevel {}: rawCenter=({},{},{}) local=({},{},{}) plotContainsRaw={} destroyed raw={} local={}",
                        subLevel.getUniqueId(), center.x, center.y, center.z, local.x, local.y, local.z,
                        plot.contains(center), destroyedRaw, destroyedLocal);
        }
    }

    public static void applyImpact(ServerLevel level, Vec3 plotPos) {
        if (!ContraptionDamageConfig.SPEC.isLoaded() || !ContraptionDamageConfig.DIRECT_HIT_ENABLED.get())
            return;
        SubLevel subLevel = Sable.HELPER.getContaining(level, plotPos);
        if (subLevel == null || subLevel.isRemoved()) {
            if (debug())
                LOGGER.info("[CBC Contraption Damage] direct hit at ({},{},{}): no containing sublevel",
                        plotPos.x, plotPos.y, plotPos.z);
            return;
        }
        int destroyed = damageSphere(level, subLevel.getPlot(), plotPos, ContraptionDamageConfig.DIRECT_HIT_RADIUS.get(),
                ContraptionDamageConfig.DIRECT_HIT_MULTIPLIER.get(), 200);
        if (debug())
            LOGGER.info("[CBC Contraption Damage] direct hit at ({},{},{}) sublevel {}: destroyed={}",
                    plotPos.x, plotPos.y, plotPos.z, subLevel.getUniqueId(), destroyed);
    }

    private static int damageSphere(ServerLevel level, LevelPlot plot, Vec3 center, double radius,
                                    double multiplier, int maxBlocks) {
        BlockPos min = BlockPos.containing(center.x - radius, center.y - radius, center.z - radius);
        BlockPos max = BlockPos.containing(center.x + radius, center.y + radius, center.z + radius);
        BoundingBox3ic bounds = plot.getBoundingBox();
        if (!bounds.intersects(min.getX(), min.getY(), min.getZ(),
                max.getX() + 1, max.getY() + 1, max.getZ() + 1))
            return 0;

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
        return destroyed;
    }

    private static boolean debug() {
        return ContraptionDamageConfig.SPEC.isLoaded() && ContraptionDamageConfig.DEBUG_LOGGING.get();
    }
}
