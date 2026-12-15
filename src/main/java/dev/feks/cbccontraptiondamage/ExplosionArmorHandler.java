package dev.feks.cbccontraptiondamage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.List;

/**
 * Правила взрывов против брони (1.18.0):
 *
 *  - ТНТ / ТНТ-вагонетка ("динамит", оба полностью равнозначны) ломают броню
 *    ПО ФОРМАМ от центра взрыва (запрос 1.18.0):
 *      * крест 1 блока (6 соседних блоков)  - тяжёлая броня (hardsteel);
 *      * куб 1 блока (3x3x3)                - никелевая и двуслойная броня;
 *      * куб 2 блока (5x5x5)                - мешок с песком, лёгкая, средняя;
 *      * композитная броня (и незерит/незер-сталь) - не разрушается вообще;
 *    прочие (не броневые) блоки разрушаются ванильным конвейером в радиусе взрыва;
 *  - все прочие взрывы ("снаряды как бомбы"): обычный урон по постройкам,
 *    взрывом не разрушается только композитная броня.
 *
 * Физичные постройки (плоты Sable): блоки корабля лежат в том же ServerLevel
 * в чанках плот-области, НО ванильный взрыв идёт в МИРОВЫХ координатах и сами
 * блоки корабля не разрушает никогда (Sable только гасит мощность взрыва их
 * прочностью). Поэтому для каждой постройки, чья мировая рамка пересекает сферу
 * взрыва (Sable.HELPER.getAllIntersecting), центр переводится в плот-пространство
 * (logicalPose.transformPositionInverse) и разрушение выполняется В ПЛОТ-ПРОСТРАНСТВЕ
 * по тем же правилам (plotBlast).
 *
 * Совместимость с Explosion Overhaul (0.2.3.0): источники наших взрывов
 * переведены в его режим VANILLA (ExplosionOverhaulCompat), он не трогает
 * список разрушений; слушатель зарегистрирован с приоритетом LOWEST; вся броня
 * добавлена в DestroyingBlacklist EO.
 *
 * Урок 1.14.3: доступ к блокам - только с guard'ом на загруженность чанка
 * (hasChunk), иначе синхронная генерация чанков.
 */
public final class ExplosionArmorHandler {

    /** Ограничение радиуса разрушения в плот-пространстве (защита от гигантских сфер). */
    private static final double MAX_PLOT_RADIUS = 16.0;

    private ExplosionArmorHandler() {}

    public static void onDetonate(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (!(level instanceof ServerLevel slevel)) return;

        Explosion explosion = event.getExplosion();
        List<BlockPos> toBlow = event.getAffectedBlocks();
        Entity source = explosion.getDirectSourceEntity();
        boolean tnt = source instanceof PrimedTnt || source instanceof MinecartTNT;

        if (!toBlow.isEmpty()) {
            ServerChunkCache chunks = slevel.getChunkSource();
            if (tnt) {
                BlockPos center = BlockPos.containing(explosion.center());
                toBlow.removeIf(p -> {
                    ArmorTiers.Blast b = ArmorTiers.blast(safeState(chunks, p));
                    if (b == ArmorTiers.Blast.NONE) return false;
                    if (b == ArmorTiers.Blast.COMPOSITE) return true;
                    return !tntDestroys(b, p, center);
                });
            } else {
                // снаряды-бомбы и прочие взрывы: не разрушается только композитная броня
                toBlow.removeIf(p -> ArmorTiers.tier(safeState(chunks, p)) == ArmorTiers.Tier.COMPOSITE);
            }
        }

        if (tnt) {
            // Прямое разрушение брони по формам в мире (страховка на очищенный EO toBlow)
            breach(slevel, explosion.center());
        }
        // Физичные постройки: разрушение блоков корабля в плот-пространстве
        plotBlast(slevel, explosion.center(), explosion.radius(), tnt);
    }

    /**
     * Форма разрушения брони динамитом от центра (запрос 1.18.0):
     * CROSS - манхэттен 1 (6 соседей), CUBE1 - чебышёв 1 (3x3x3),
     * CUBE2 - чебышёв 2 (5x5x5). Формы вложены: крест - подмножество куба 1,
     * куб 1 - подмножество куба 2.
     */
    private static boolean tntDestroys(ArmorTiers.Blast b, BlockPos p, BlockPos center) {
        int dx = Math.abs(p.getX() - center.getX());
        int dy = Math.abs(p.getY() - center.getY());
        int dz = Math.abs(p.getZ() - center.getZ());
        return switch (b) {
            case CROSS -> dx + dy + dz == 1;
            case CUBE1 -> dx <= 1 && dy <= 1 && dz <= 1;
            case CUBE2 -> dx <= 2 && dy <= 2 && dz <= 2;
            default -> false;
        };
    }

    /** Прямое разрушение брони динамитом по формам в мире (радиус сканирования 2). */
    private static void breach(ServerLevel level, Vec3 center) {
        ServerChunkCache chunks = level.getChunkSource();
        BlockPos centerPos = BlockPos.containing(center);
        for (int dx = -2; dx <= 2; ++dx) {
            for (int dy = -2; dy <= 2; ++dy) {
                for (int dz = -2; dz <= 2; ++dz) {
                    BlockPos pos = centerPos.offset(dx, dy, dz);
                    if (!chunks.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) continue;
                    ArmorTiers.Blast b = ArmorTiers.blast(level.getBlockState(pos));
                    if (b == ArmorTiers.Blast.NONE || b == ArmorTiers.Blast.COMPOSITE) continue;
                    if (tntDestroys(b, pos, centerPos)) level.destroyBlock(pos, true);
                }
            }
        }
    }

    /**
     * Разрушение блоков физ-построек в плот-пространстве (ванильный взрыв их
     * не разрушает). Для каждого плота в сфере взрыва:
     *  - динамит: броня - по формам (tntDestroys), прочие блоки - в радиусе взрыва;
     *  - снаряды-бомбы: всё кроме композитной брони в радиусе взрыва.
     */
    private static void plotBlast(ServerLevel level, Vec3 worldCenter, double radius, boolean tnt) {
        double r = Math.min(radius, MAX_PLOT_RADIUS);
        if (r <= 0.0) return;
        List<BlockPos> centers = SableCarrierVelocity.plotBlastCenters(level, worldCenter, r);
        if (centers.isEmpty()) return;
        ServerChunkCache chunks = level.getChunkSource();
        int ir = Mth.ceil(r);
        for (BlockPos center : centers) {
            for (int dx = -ir; dx <= ir; ++dx) {
                for (int dy = -ir; dy <= ir; ++dy) {
                    for (int dz = -ir; dz <= ir; ++dz) {
                        double distSqr = (double) (dx * dx + dy * dy + dz * dz);
                        if (distSqr > r * r) continue;
                        BlockPos pos = center.offset(dx, dy, dz);
                        if (!chunks.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) continue;
                        BlockState state = level.getBlockState(pos);
                        if (state.isAir()) continue;
                        if (tnt) {
                            ArmorTiers.Blast b = ArmorTiers.blast(state);
                            if (b == ArmorTiers.Blast.COMPOSITE) continue;
                            if (b != ArmorTiers.Blast.NONE) {
                                if (tntDestroys(b, pos, center)) level.destroyBlock(pos, true);
                            } else {
                                level.destroyBlock(pos, true);
                            }
                        } else {
                            if (ArmorTiers.tier(state) == ArmorTiers.Tier.COMPOSITE) continue;
                            level.destroyBlock(pos, true);
                        }
                    }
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
