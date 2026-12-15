package dev.feks.cbccontraptiondamage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rbasamoyai.createbigcannons.CBCCompatTransformers;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.16.0: обычный ТНТ и ТНТ-вагонетки наносят физ-постройкам с бронёй равносильный
 * урон и пробивают ВСЮ броню SAB, КРОМЕ композитной (строго по запросу):
 *  - из списка разрушений взрыва удаляется композитная броня;
 *  - вся прочая SAB-броня в сфере радиуса взрыва добавляется к разрушению.
 * Плот-координаты Sable: блоки физ-построек лежат в том же ServerLevel на
 * plot-координатах; перевод мировой точки в плот делается через
 * CBCCompatTransformers.transformBlockPos (как в AbstractCannonProjectile.tick
 * для force-load). Урок 1.14.3: ЛЮБОЙ доступ к блокам по plot-координатам -
 * только через guard level.getChunkSource().hasChunk(x>>4, z>>4), иначе
 * синхронная генерация чанков (Aquifer AIOOBE).
 */
public final class TNTArmorBreach {

    private TNTArmorBreach() {}

    public static void onDetonate(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (!(level instanceof ServerLevel slevel) || slevel.isClientSide) return;

        Entity source = event.getExplosion().getDirectSourceEntity();
        if (!(source instanceof PrimedTnt) && !(source instanceof MinecartTNT)) return;

        float radius = event.getExplosion().radius();
        List<BlockPos> toBlow = event.getAffectedBlocks();

        // Композитная броня ТНТ не пробивается - убрать её из разрушений
        toBlow.removeIf(p -> ArmorTiers.tier(cbccontraptiondamage$safeState(slevel, p)) == ArmorTiers.Tier.COMPOSITE);

        // Вся прочая SAB-броня в радиусе взрыва - разрушается (мир + плот-пространство)
        Vec3 center = source.position();
        int cx = (int) Math.floor(center.x);
        int cy = (int) Math.floor(center.y);
        int cz = (int) Math.floor(center.z);
        int r = (int) Math.ceil(radius);
        float r2 = radius * radius;
        Set<BlockPos> seen = new HashSet<>(toBlow);
        for (int dx = -r; dx <= r; ++dx) {
            for (int dy = -r; dy <= r; ++dy) {
                for (int dz = -r; dz <= r; ++dz) {
                    if ((float) (dx * dx + dy * dy + dz * dz) > r2) continue;
                    BlockPos worldPos = new BlockPos(cx + dx, cy + dy, cz + dz);
                    BlockPos target = CBCCompatTransformers.transformBlockPos(slevel, worldPos);
                    if (seen.contains(target)) continue;
                    ArmorTiers.Tier tier = ArmorTiers.tier(cbccontraptiondamage$safeState(slevel, target));
                    if (tier == ArmorTiers.Tier.NONE || tier == ArmorTiers.Tier.COMPOSITE) continue;
                    toBlow.add(target);
                    seen.add(target);
                }
            }
        }
    }

    private static BlockState cbccontraptiondamage$safeState(ServerLevel level, BlockPos pos) {
        if (!level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4))
            return Blocks.AIR.defaultBlockState();
        return level.getBlockState(pos);
    }
}
