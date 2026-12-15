package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import dev.feks.cbccontraptiondamage.DiagLog;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Радиусная модель разрушения брони SAB взрывами (ванильный путь, путь Sable и
 * CBC-взрывы - все идут через damageCalculator):
 *
 *  - блок брони SAB в радиусе RADIUS[column][tier] от центра взрыва -> сопротивление 0
 *    (взрыв ломает блок и идёт дальше сквозь броню);
 *  - блок брони SAB за этим радиусом -> почти бесконечное сопротивление (лучи взрыва
 *    гаснут о броню), блок не разрушается;
 *  - R = 0 -> броню данного взрыва не разрушить вовсе;
 *  - ФУГАС (column 8): броню взрывом напрямую НЕ разрушает - в радиусе таблицы фугас
 *    накапливает +10% урона (см. ContraptionDamageHandler), разрушение на 10-м попадании;
 *  - источники вне таблицы (TACZ, крипер, бед...) -> без изменений.
 *
 * 1.14.4, ВАЖНО про Sable: Sable пере-проигрывает лучи взрыва в plot-координатах (блоки
 * физических построек хранятся в том же мире на ~20 млн блоков) и вызывает этот калькулятор
 * с plot-координатой блока. Центр же взрыва - в мировых координатах. Раньше расстояние
 * считалось между точками из РАЗНЫХ систем координат (всегда ~20 млн) -> броня физических
 * построек считалась неуязвимой, а таблица радиусов не работала. Теперь, если позиция блока
 * лежит в plot-области подуровня, центр взрыва пересчитывается в plot-координаты.
 *
 * Столбец определяется ArmorTiers.columnOfExplosion (по классу взрыва или источнику).
 */
@Mixin(ExplosionDamageCalculator.class)
public abstract class ExplosionDamageCalculatorMixin {

    @Inject(method = "getBlockExplosionResistance", at = @At("HEAD"), cancellable = true)
    private void cbccontraptiondamage$tierResistance(Explosion explosion, BlockGetter level, BlockPos pos,
                                                     BlockState state, FluidState fluid,
                                                     CallbackInfoReturnable<Optional<Float>> cir) {
        int tier = ArmorTiers.tierOf(state);
        if (tier <= 0)
            return;
        int column = ArmorTiers.columnOfExplosion(explosion,
                ((ExplosionAccessor) explosion).cbccontraptiondamage$getSource());
        if (column == ArmorTiers.COL_UNGOVERNED)
            return;
        // Фугас: броню взрывом напрямую не ломаем - только накопление (+10% за попадание).
        if (column == ArmorTiers.COL_HE) {
            DiagLog.explosion(state, tier, column, pos, -1.0F, -1.0, false, "HE-chip-only");
            cir.setReturnValue(Optional.of(ArmorTiers.INFINITE_RESISTANCE));
            return;
        }
        float radius = ArmorTiers.explosionRadius(column, tier);
        boolean inRadius = this.cbccontraptiondamage$withinRadius(explosion, pos, radius);
        DiagLog.explosion(state, tier, column, pos, radius,
                this.cbccontraptiondamage$lastDist, inRadius, "resistance");
        if (inRadius) {
            cir.setReturnValue(Optional.of(0.0F));
        } else {
            cir.setReturnValue(Optional.of(ArmorTiers.INFINITE_RESISTANCE));
        }
    }

    @Inject(method = "shouldBlockExplode", at = @At("HEAD"), cancellable = true)
    private void cbccontraptiondamage$tierGate(Explosion explosion, BlockGetter level, BlockPos pos,
                                               BlockState state, float power,
                                               CallbackInfoReturnable<Boolean> cir) {
        int tier = ArmorTiers.tierOf(state);
        if (tier <= 0)
            return;
        int column = ArmorTiers.columnOfExplosion(explosion,
                ((ExplosionAccessor) explosion).cbccontraptiondamage$getSource());
        if (column == ArmorTiers.COL_UNGOVERNED)
            return;
        // Фугас: броню взрывом напрямую не ломаем - только накопление (+10% за попадание).
        if (column == ArmorTiers.COL_HE) {
            DiagLog.explosion(state, tier, column, pos, -1.0F, -1.0, false, "HE-chip-only");
            cir.setReturnValue(false);
            return;
        }
        float radius = ArmorTiers.explosionRadius(column, tier);
        boolean inRadius = this.cbccontraptiondamage$withinRadius(explosion, pos, radius);
        DiagLog.explosion(state, tier, column, pos, radius,
                this.cbccontraptiondamage$lastDist, inRadius, "gate");
        cir.setReturnValue(inRadius);
    }

    /**
     * Блок в радиусе разрушения (1.14.2): расстояние от центра БЛОКА, в котором произошёл взрыв,
     * до центра блока брони <= R. Раньше считалось от точной позиции сущности (ноги ТНТ, со
     * смещением ~0.5 от центра блока), из-за чего соседние блоки при R=1 оказывались на
     * расстоянии ~1.06-1.5 и не ломались.
     */
    @Unique
    private double cbccontraptiondamage$lastDist;

    private boolean cbccontraptiondamage$withinRadius(Explosion explosion, BlockPos pos, float radius) {
        if (radius < 1.0F) {
            this.cbccontraptiondamage$lastDist = -1.0;
            return false;
        }
        Vec3 origin = this.cbccontraptiondamage$origin(explosion, pos);
        double dist = origin.distanceTo(Vec3.atCenterOf(pos));
        this.cbccontraptiondamage$lastDist = dist;
        return dist <= radius + 1.0E-4;
    }

    /**
     * 1.14.4: центр взрыва в системе координат блока pos. Для обычных блоков мира - центр блока,
     * содержащего взрыв. Для блоков plot-пространства Sable - центр взрыва, пересчитанный
     * в plot-координаты подуровня (см. javadoc класса).
     */
    private Vec3 cbccontraptiondamage$origin(Explosion explosion, BlockPos pos) {
        Vec3 worldCenter = explosion.center();
        Level level = ((ExplosionAccessor) explosion).cbccontraptiondamage$getLevel();
        if (level instanceof ServerLevel serverLevel) {
            SubLevel subLevel = cbccontraptiondamage$plotContaining(serverLevel, pos);
            if (subLevel != null)
                return Vec3.atCenterOf(BlockPos.containing(
                        subLevel.logicalPose().transformPositionInverse(worldCenter)));
        }
        return Vec3.atCenterOf(BlockPos.containing(worldCenter));
    }

    /** Подуровень, чья plot-область содержит позицию pos (проверка по XZ). */
    private static SubLevel cbccontraptiondamage$plotContaining(ServerLevel level, BlockPos pos) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null)
            return null;
        Vec3 test = new Vec3(pos.getX() + 0.5, 0.0, pos.getZ() + 0.5);
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel.isRemoved())
                continue;
            LevelPlot plot = subLevel.getPlot();
            if (plot == null)
                continue;
            if (plot.contains(test))
                return subLevel;
        }
        return null;
    }
}
