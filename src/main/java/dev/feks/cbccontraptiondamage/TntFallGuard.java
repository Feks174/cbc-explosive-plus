package dev.feks.cbccontraptiondamage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * 1.18.0: защита динамита (PrimedTnt) и ТНТ-вагонеток (MinecartTNT) от
 * проваливания сквозь блоки (запрос 1.18.0: «динамит проваливается сквозь
 * блоки» - и на физ-постройках, и в обычном мире).
 *
 * Механика: если сущность погружена нижней гранью хитбокса в верх твёрдого
 * блока (то есть коллизия её уже не остановила) - она «тонет» сквозь блок.
 * Такое состояние в ванили недостижимо для стоящей на земле сущности, значит
 * коллизия была потеряна (физика плота, чужие моды) - поднимаем сущность на
 * верх блока и гасим вертикальную скорость.
 *
 * Случаи, которые НЕ триггерят защиту (проверено по условиям ниже):
 *  - сущность стоит на блоке (minY == верх блока - равенство, не меньше);
 *  - вагонетка на рельсах: нижняя грань на уровне рельсового блока, а не
 *    в блоке под ним (minY == верх нижнего блока);
 *  - сущность рядом со стеной (зацеп по горизонтали не проходит: проверяется
 *    только блок под нижней гранью по центру сущности).
 */
public final class TntFallGuard {

    private TntFallGuard() {}

    public static void onEntityTick(EntityTickEvent.Pre event) {
        Entity e = event.getEntity();
        if (e.isRemoved() || e.noPhysics) return;
        if (!(e instanceof PrimedTnt) && !(e instanceof MinecartTNT)) return;
        if (!(e.level() instanceof ServerLevel level)) return;

        AABB bb = e.getBoundingBox();
        double bottom = bb.minY;
        BlockPos below = BlockPos.containing(e.getX(), bottom - 0.05, e.getZ());
        if (!level.getChunkSource().hasChunk(below.getX() >> 4, below.getZ() >> 4)) return;
        BlockState state = level.getBlockState(below);
        if (!state.blocksMotion()) return;

        double top = below.getY() + 1.0;
        if (bottom < top - 1.0E-4 && bottom > below.getY()) {
            e.setPos(e.getX(), top, e.getZ());
            Vec3 dm = e.getDeltaMovement();
            if (dm.y < 0.0) {
                e.setDeltaMovement(dm.x, 0.0, dm.z);
            }
            e.setOnGround(true);
        }
    }
}
