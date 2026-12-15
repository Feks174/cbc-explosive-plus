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

import java.util.List;

/**
 * 1.17.0 (полная переработка правил взрывов против брони, строго по запросу):
 *
 *  - ТНТ / ТНТ-вагонетка ("динамит"): броня (кроме композитной) ломается В ПРЯМУЮ
 *    в сфере диаметром 2 блока (радиус 1) от центра взрыва - в обычном мире и
 *    в физичных постройках (плот-координаты Sable); броня дальше диаметра 2 и
 *    композитная броня защищаются (удаляются из списка разрушений взрыва), прочие
 *    блоки построек разрушаются ванильным конвейером (равносильный урон);
 *  - все прочие взрывы ("снаряды как бомбы"): обычный урон по постройкам,
 *    взрывом не разрушается только композитная броня. 1.17.0 снимал из списков
 *    ВСЮ броню - корабли из бронеблоков переставали получать урон от снарядов,
 *    исправлено (урон снарядами восстановлен).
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
 * перевод мировой точки в плот - Sable (logicalPose.transformPositionInverse);
 * CBC-трансформер делает обратное (плот -> мир).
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
            // 1.17.1: снаряды-бомбы и прочие взрывы наносят кораблям обычный урон
            // (раньше здесь снималась ВСЯ броня - корабли из бронеблоков вообще
            // не получали урона); взрывом не разрушается только композитная броня
            toBlow.removeIf(p -> ArmorTiers.tier(safeState(chunks, p)) == ArmorTiers.Tier.COMPOSITE);
        }
    }

    /** Прямое пробитие брони (кроме композитной) в сфере радиуса 1: мир + плот-пространство. */
    private static void breach(ServerLevel level, Vec3 center) {
        ServerChunkCache chunks = level.getChunkSource();
        BlockPos centerPos = new BlockPos(Mth.floor(center.x), Mth.floor(center.y), Mth.floor(center.z));
        destroyArmorInSphere(level, chunks, centerPos, true);
        // 1.17.1: мир -> плот через Sable (transformPositionInverse); CBC-трансформер
        // делает обратное (плот -> мир), раньше координаты перевирались
        BlockPos plotCenter = SableCarrierVelocity.worldToPlotBlock(level, center);
        if (plotCenter != null) destroyArmorInSphere(level, chunks, plotCenter, false);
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
