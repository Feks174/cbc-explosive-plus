package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.big_cannon.shrapnel.ShrapnelBurst;
import rbasamoyai.ritchiesprojectilelib.projectile_burst.ProjectileBurst;

/**
 * Пули шрапнели (ShrapnelBurst) бьют блоки через отдельный механизм CBC
 * (PartialBlockDamageManager / BLOCK_DAMAGE.damageBlock) — мимо баллистики
 * снарядов и взрывов, поэтому таблица уровней брони на них не действовала.
 * Ранг пуль шрапнели = ранг шрапнельного снаряда (2): песок пробивают,
 * более крепкую броню — нет.
 */
@Mixin(value = ShrapnelBurst.class, remap = false)
public abstract class ShrapnelBurstMixin {

    @Inject(method = "onSubProjectileHitBlock", at = @At("HEAD"), cancellable = true, remap = false)
    private void cbccontraptiondamage$tierGate(BlockHitResult result,
                                               ProjectileBurst.SubProjectile subProjectile,
                                               CallbackInfo ci) {
        Level level = ((Entity) (Object) this).level();
        BlockState state = level.getBlockState(result.getBlockPos());
        int tier = ArmorTiers.tierOf(state);
        if (tier <= 0)
            return;
        if (ArmorTiers.canPenetrate(2, tier))
            return;
        ci.cancel();
    }
}
