package dev.feks.cbccontraptiondamage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rbasamoyai.createbigcannons.CBCCompatTransformers;

import java.util.List;

/**
 * 1.17.0 (полная переработка правил взрывов против брони, строго по запросу):
 *
 *  - ТНТ / ТНТ-вагонетка ("динамит"): броня (кроме композитной) ломается В ПРЯМУЮ
 *    в сфере диаметром 2 блока (радиус 1) от центра взрыва - в обычном мире,
 *    в физичных постройках (плот-координаты Sable) и, для урона по собранным
 *    штуковинам, через собственный конвейер CBC; броня дальше диаметра 2 и
 *    композитная броня защищаются (удаляются из списка разрушений взрыва);
 *  - все прочие взрывы ("снаряды как бомбы": взрывы снарядов CBC, бомбы Sable,
 *    криперы и т.п.): броня НЕ разрушается взрывом вообще - урон броне наносится
 *    только прямым кинетическим попаданием по правилам ArmorTiers
 *    (исправление урона снарядов-бомб по физичным постройкам с бронёй).
 *
 * Совместимость с Explosion Overhaul (0.2.3.0): его Detonate-обработчик
 * перестраивает/чистит список разрушений, поэтому:
 *  - слушатель зарегистрирован с приоритетом LOWEST (работает ПОСЛЕ него);
 *  - разрушение брони при динамите выполняется напрямую (destroyBlock), а не
 *    через список toBlow, который EO может очистить (в т.ч. в async-режиме кратеров);
 *  - вся броня добавляется в DestroyingBlacklist EO (ExplosionOverhaulCompat) -
 *    кратеры EO не трогают броню.
 *
 * Плот-координаты Sable: блоки физ-построек лежат в том же ServerLevel;
 * перевод мировой точки в плот - CBCCompatTransformers.transformBlockPos.
 * Урок 1.14.3: доступ к блокам по плот-координатам - только с guard'ом
 * на загруженность чанка (hasChunk), иначе синхронная генерация чанков.
 */
public final class ExplosionArmorHandler {

    /** Диаметр пробития динамитом: 2 блока => радиус 1. */
    private static final double BREACH_RADIUS_SQR = 1.0;

    private ExplosionArmorHandler() {}

    public static void onDetonate(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (!(level instanceof ServerLevel slevel)) return;

        List<BlockPos> toBlow = event.getAffectedBlocks();
        if (toBlow.isEmpty()) {
            // EO async-режим мог очистить список; прямое пробитие динамитом всё равно выполняется
            Entity src = event.getExplosion().getDirectSourceEntity();
            if (src instanceof PrimedTnt || src instanceof MinecartTNT) {
                breach(slevel, event.getExplosion().center());
            }
            return;
        }

        Entity source = event.getExplosion().getDirectSourceEntity();
        boolean tnt = source instanceof PrimedTnt || source instanceof MinecartTNT;
        ServerChunkCache chunks = slevel.getChunkSource();

        if (tnt) {
            breach(slevel, event.getExplosion().center());
            // Защита: композит - всегда; прочая броня - за пределами диаметра 2
            toBlow.removeIf(p -> {
                ArmorTiers.Tier tier = ArmorTiers.tier(safeState(chunks, p));
                if (tier == ArmorTiers.Tier.NONE) return false;
                if (tier == ArmorTiers.Tier.COMPOSITE) return true;
                return p.distToCenterSqr(event.getExplosion().center()) > BREACH_RADIUS_SQR;
            });
        } else {
            // Снаряды-бомбы и прочие взрывы: броню взрывом не разрушаем
            toBlow.removeIf(p -> ArmorTiers.tier(safeState(chunks, p)) != ArmorTiers.Tier.NONE);
        }
    }

    /** Прямое пробитие брони (кроме композитной) в сфере радиуса 1: мир + плот-пространство. */
    private static void breach(ServerLevel level, Vec3 center) {
        ServerChunkCache chunks = level.getChunkSource();
        BlockPos centerPos = new BlockPos(Mth.floor(center.x), Mth.floor(center.y), Mth.floor(center.z));
        destroyArmorInSphere(level, chunks, centerPos, true);
        BlockPos plotCenter = CBCCompatTransformers.transformBlockPos(level, centerPos);
        destroyArmorInSphere(level, chunks, plotCenter, false);
    }

    private static void destroyArmorInSphere(ServerLevel level, ServerChunkCache chunks, BlockPos center, boolean drops) {
        for (int dx = -1; dx <= 1; ++dx) {
            for (int dy = -1; dy <= 1; ++dy) {
                for (int dz = -1; dz <= 1; ++dz) {
                    if (dx * dx + dy * dy + dz * dz > BREACH_RADIUS_SQR) continue;
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!chunks.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) continue;
                    ArmorTiers.Tier tier = ArmorTiers.tier(level.getBlockState(pos));
                    if (tier == ArmorTiers.Tier.NONE || tier == ArmorTiers.Tier.COMPOSITE) continue;
                    level.destroyBlock(pos, drops);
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
