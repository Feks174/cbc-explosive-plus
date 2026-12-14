package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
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
 *  - источники вне таблицы (TACZ, крипер, бед...) -> без изменений.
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
        float radius = ArmorTiers.explosionRadius(column, tier);
        if (this.cbccontraptiondamage$withinRadius(explosion, pos, radius)) {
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
        float radius = ArmorTiers.explosionRadius(column, tier);
        cir.setReturnValue(this.cbccontraptiondamage$withinRadius(explosion, pos, radius));
    }

    /** Блок в радиусе разрушения: расстояние от центра взрыва до центра блока <= R >= 1. */
    private boolean cbccontraptiondamage$withinRadius(Explosion explosion, BlockPos pos, float radius) {
        if (radius < 1.0F)
            return false;
        Vec3 center = explosion.center();
        double dist = center.distanceTo(Vec3.atCenterOf(pos));
        return dist <= radius + 1.0E-4;
    }
}
