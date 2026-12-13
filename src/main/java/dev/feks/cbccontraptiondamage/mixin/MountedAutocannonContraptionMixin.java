package dev.feks.cbccontraptiondamage.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.feks.cbccontraptiondamage.CarrierVelocity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * Снаряд автопушки наследует скорость носителя при выстреле из fireShot.
 * Выброс гильзы (addFreshEntity в другом методе) не затрагивается.
 */
@Mixin(value = MountedAutocannonContraption.class, remap = false)
public class MountedAutocannonContraptionMixin {

    @WrapOperation(method = "fireShot",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),
            require = 0)
    private boolean cbccontraptiondamage$inheritVelocity(ServerLevel level, Entity projectile, Operation<Boolean> original,
                                                         @Local(argsOnly = true) PitchOrientedContraptionEntity entity) {
        CarrierVelocity.inherit(projectile, entity);
        return original.call(level, projectile);
    }
}
