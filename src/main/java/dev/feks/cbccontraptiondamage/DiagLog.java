package dev.feks.cbccontraptiondamage;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.slf4j.Logger;

/**
 * 1.14.5: временная диагностика баг-репорта "фугас пробивает 3+ слоя тяжёлой брони без взрыва".
 * По одной строке на каждое взаимодействие с блоком брони SAB (кинетика снарядов и лучи взрывов).
 * Позволяет по latest.log увидеть: распознаётся ли блок, какой столбец снаряда, какое решение
 * принято по таблице и в какой системе координат лежит блок (plot = ~20 млн, физ-постройка Sable).
 */
public final class DiagLog {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PREFIX = "[CBC-EP diag] ";

    private DiagLog() {}

    public static boolean isPlotCoord(BlockPos pos) {
        return pos != null && (Math.abs(pos.getX()) > 1_000_000 || Math.abs(pos.getZ()) > 1_000_000);
    }

    private static ResourceLocation id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock());
    }

    /** Кинетика большого снаряда: попадание в блок брони SAB. */
    public static void kinetic(BlockState state, int tier, int column, String decision, BlockHitResult hit) {
        BlockPos pos = hit != null ? hit.getBlockPos() : null;
        LOGGER.info("{}kinetic block={} tier={} col={} decision={} pos={} plot={}",
                PREFIX, id(state), tier, column, decision,
                pos == null ? "?" : pos.toShortString(), isPlotCoord(pos));
    }

    /** Кинетика: блок НЕ распознан как броня, но позиция в plot-пространстве (важно для диагностики). */
    public static void kineticUnknownInPlot(BlockState state, BlockHitResult hit) {
        BlockPos pos = hit != null ? hit.getBlockPos() : null;
        if (!isPlotCoord(pos))
            return;
        LOGGER.info("{}kinetic NON-ARMOR in plot: block={} pos={}",
                PREFIX, id(state), pos.toShortString());
    }

    /** Луч взрыва: блок брони SAB. */
    public static void explosion(BlockState state, int tier, int column, BlockPos pos,
                                 float radius, double dist, boolean inRadius, String phase) {
        LOGGER.info("{}explosion block={} tier={} col={} R={} dist={} break={} pos={} plot={} phase={}",
                PREFIX, id(state), tier, column, radius,
                String.format("%.2f", dist), inRadius, pos.toShortString(), isPlotCoord(pos), phase);
    }
}
