package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Таблица уровней брони для взрывов (ванильный путь, путь Sable для
 * офизиченных построек и CBC-взрывы — все идут через damageCalculator):
 *
 *  - блок брони SAB, пробиваемый данным снарядом -> сопротивление 0
 *    (взрыв проходит сквозь броню, как через слабый блок);
 *  - блок брони SAB НЕ пробиваемый данным снарядом -> почти бесконечное
 *    сопротивление (лучи взрыва гаснут о броню), блок не разрушается,
 *    но получает «скол» (ArmorTiers.applyScuff);
 *  - источники вне таблицы (TACZ и т.п.) -> без изменений.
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
        int rank = ArmorTiers.rankOfExplosion(explosion,
                ((ExplosionAccessor) explosion).cbccontraptiondamage$getSource());
        if (rank == ArmorTiers.RANK_UNGOVERNED)
            return;
        if (!ArmorTiers.canPenetrate(rank, tier)) {
            if (level instanceof ServerLevel serverLevel)
                ArmorTiers.applyScuff(explosion, serverLevel, pos);
            cir.setReturnValue(Optional.of(ArmorTiers.INFINITE_RESISTANCE));
        } else {
            cir.setReturnValue(Optional.of(0.0F));
        }
    }

    @Inject(method = "shouldBlockExplode", at = @At("HEAD"), cancellable = true)
    private void cbccontraptiondamage$tierGate(Explosion explosion, BlockGetter level, BlockPos pos,
                                               BlockState state, float power,
                                               CallbackInfoReturnable<Boolean> cir) {
        int tier = ArmorTiers.tierOf(state);
        if (tier <= 0)
            return;
        int rank = ArmorTiers.rankOfExplosion(explosion,
                ((ExplosionAccessor) explosion).cbccontraptiondamage$getSource());
        if (rank == ArmorTiers.RANK_UNGOVERNED)
            return;
        if (!ArmorTiers.canPenetrate(rank, tier)) {
            if (level instanceof ServerLevel serverLevel)
                ArmorTiers.applyScuff(explosion, serverLevel, pos);
            cir.setReturnValue(false);
        }
    }
}
