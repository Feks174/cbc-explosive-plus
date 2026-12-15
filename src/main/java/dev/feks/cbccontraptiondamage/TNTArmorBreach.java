package dev.feks.cbccontraptiondamage;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rbasamoyai.createbigcannons.CBCCompatTransformers;

import java.util.List;

/**
 * 1.16.0: обычный ТНТ и ТНТ-вагонетки наносят физ-постройкам с бронёй равносильный
 * урон и пробивают ВСЮ броню SAB, КРОМЕ композитной (строго по запросу):
 *  - из списка разрушений взрыва удаляется композитная броня;
 *  - вся прочая SAB-броня в сфере радиуса взрыва добавляется к разрушению.
 * 1.16.1: оптимизация:
 *  - кэш классификации брони в ArmorTiers (по Block);
 *  - быстрый путь: 9 проверок hasChunk вокруг центра вместо 729 на каждый блок
 *    сканирования; если ни один чанк плот-пространства не загружен (нет Sable-
 *    постройки рядом - обычный случай), сканирование не выполняется вовсе;
 *  - загруженные чанки собираются в LongSet один раз, а не hasChunk на блок;
 *  - ChunkSource и радиус выносятся в локальные переменные.
 *
 * Плот-координаты Sable: блоки физ-построек лежат в том же ServerLevel на
 * plot-координатах; перевод мировой точки в плот делается через
 * CBCCompatTransformers.transformBlockPos. Урок 1.14.3: ЛЮБОЙ доступ к блокам по
 * plot-координатам - только через guard на загруженность чанка, иначе синхронная
 * генерация чанков (Aquifer AIOOBE).
 */
public final class TNTArmorBreach {

    private TNTArmorBreach() {}

    public static void onDetonate(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (!(level instanceof ServerLevel slevel)) return;

        Entity source = event.getExplosion().getDirectSourceEntity();
        if (!(source instanceof PrimedTnt) && !(source instanceof MinecartTNT)) return;

        ServerChunkCache chunks = slevel.getChunkSource();
        float radius = event.getExplosion().radius();
        List<BlockPos> toBlow = event.getAffectedBlocks();

        // Композитная броня ТНТ не пробивается - убрать её из разрушений
        toBlow.removeIf(p -> ArmorTiers.tier(safeState(chunks, p)) == ArmorTiers.Tier.COMPOSITE);

        // Вся прочая SAB-броня в радиусе взрыва - разрушается (мир + плот-пространство)
        Vec3 center = source.position();
        int cx = Mth.floor(center.x);
        int cy = Mth.floor(center.y);
        int cz = Mth.floor(center.z);
        int r = (int) Math.ceil(radius);
        float r2 = radius * radius;

        BlockPos plotCenter = CBCCompatTransformers.transformBlockPos(slevel, new BlockPos(cx, cy, cz));
        int pcx = plotCenter.getX() >> 4;
        int pcz = plotCenter.getZ() >> 4;
        LongSet loaded = new LongOpenHashSet(9);
        for (int dx = -1; dx <= 1; ++dx) {
            for (int dz = -1; dz <= 1; ++dz) {
                if (chunks.hasChunk(pcx + dx, pcz + dz)) loaded.add(ChunkPos.asLong(pcx + dx, pcz + dz));
            }
        }
        if (loaded.isEmpty()) return;

        LongSet seen = new LongOpenHashSet(toBlow.size() + 16);
        for (BlockPos p : toBlow) seen.add(p.asLong());

        for (int dx = -r; dx <= r; ++dx) {
            for (int dy = -r; dy <= r; ++dy) {
                for (int dz = -r; dz <= r; ++dz) {
                    if ((float) (dx * dx + dy * dy + dz * dz) > r2) continue;
                    BlockPos worldPos = new BlockPos(cx + dx, cy + dy, cz + dz);
                    BlockPos target = CBCCompatTransformers.transformBlockPos(slevel, worldPos);
                    if (!seen.add(target.asLong())) continue;
                    if (!loaded.contains(ChunkPos.asLong(target.getX() >> 4, target.getZ() >> 4))) continue;
                    ArmorTiers.Tier tier = ArmorTiers.tier(slevel.getBlockState(target));
                    if (tier == ArmorTiers.Tier.NONE || tier == ArmorTiers.Tier.COMPOSITE) continue;
                    toBlow.add(target);
                }
            }
        }
    }

    private static BlockState safeState(ServerChunkCache chunks, BlockPos pos) {
        if (!chunks.hasChunk(pos.getX() >> 4, pos.getZ() >> 4))
            return Blocks.AIR.defaultBlockState();
        return chunks.getLevel().getBlockState(pos);
    }
}
