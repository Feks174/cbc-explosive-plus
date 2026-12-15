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
 * Правила взрывов против брони (1.17.2):
 *
 *  - ТНТ / ТНТ-вагонетка ("динамит"): броня (кроме композитной) ломается В ПРЯМУЮ
 *    в сфере диаметром 2 блока (радиус 1) от центра взрыва; броня дальше диаметра 2
 *    и композитная броня защищаются (удаляются из списка разрушений взрыва), прочие
 *    блоки разрушаются ванильным конвейером (равносильный урон);
 *  - все прочие взрывы ("снаряды как бомбы"): обычный урон по постройкам,
 *    взрывом не разрушается только композитная броня.
 *
 * Физичные постройки (плоты Sable): блоки корабля лежат в том же ServerLevel
 * в чанках плот-области, НО ванильный взрыв идёт в МИРОВЫХ координатах и сами
 * блоки корабля не разрушает никогда (Sable только гасит мощность взрыва их
 * прочностью). Поэтому для каждой постройки, чья мировая рамка пересекает сферу
 * взрыва (Sable.HELPER.getAllIntersecting), центр переводится в плот-пространство
 * (logicalPose.transformPositionInverse) и разрушение выполняется В ПЛОТ-ПРОСТРАНСТВЕ
 * по тем же правилам (plotBlast):
 *  - динамит: броня кроме композитной - в диаметре 2 от центра, прочие блоки -
 *    в радиусе взрыва;
 *  - снаряды-бомбы: всё кроме композитной брони в радиусе взрева.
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

    /** Диаметр пробития динамитом: 2 блока => радиус 1. */
    private static final double BREACH_RADIUS_SQR = 1.0;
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
                // Защита: композит - всегда; прочая броня - за пределами диаметра 2
                toBlow.removeIf(p -> {
                    ArmorTiers.Tier tier = ArmorTiers.tier(safeState(chunks, p));
                    if (tier == ArmorTiers.Tier.NONE) return false;
                    if (tier == ArmorTiers.Tier.COMPOSITE) return true;
                    return p.distToCenterSqr(explosion.center()) > BREACH_RADIUS_SQR;
                });
            } else {
                // снаряды-бомбы и прочие взрывы: не разрушается только композитная броня
                toBlow.removeIf(p -> ArmorTiers.tier(safeState(chunks, p)) == ArmorTiers.Tier.COMPOSITE);
            }
        }

        if (tnt) {
            // Прямое пробитие брони в мире (страховка на случай очищенного EO toBlow)
            breach(slevel, explosion.center());
        }
        // Физичные постройки: разрушение блоков корабля в плот-пространстве
        plotBlast(slevel, explosion.center(), explosion.radius(), tnt);
    }

    /** Прямое пробитие брони (кроме композитной) в сфере радиуса 1 в мире. */
    private static void breach(ServerLevel level, Vec3 center) {
        ServerChunkCache chunks = level.getChunkSource();
        BlockPos centerPos = new BlockPos(Mth.floor(center.x), Mth.floor(center.y), Mth.floor(center.z));
        destroyArmorInSphere(level, chunks, centerPos, true);
    }

    /**
     * Разрушение блоков физ-построек в плот-пространстве (ванильный взрыв их
     * не разрушает). Для каждого плота в сфере взрыва:
     *  - tnt: броня кроме композитной - только в диаметре 2 от центра,
     *    прочие блоки - в радиусе взрыва;
     *  - не tnt: всё кроме композитной брони в радиусе взрыва.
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
                        ArmorTiers.Tier tier = ArmorTiers.tier(state);
                        if (tier == ArmorTiers.Tier.COMPOSITE) continue;
                        if (tnt && tier != ArmorTiers.Tier.NONE && distSqr > BREACH_RADIUS_SQR) continue;
                        level.destroyBlock(pos, true);
                    }
                }
            }
        }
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
