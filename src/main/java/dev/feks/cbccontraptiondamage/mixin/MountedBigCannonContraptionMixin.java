package dev.feks.cbccontraptiondamage.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.contraptions.Contraption;
import dev.feks.cbccontraptiondamage.CarrierVelocity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * Снаряд большого орудия наследует скорость носителя:
 *  - fireShot (обычный выстрел, носитель — параметр entity);
 *  - actuallyFireDropMortar (миномётный сброс, носитель — поле Contraption.entity).
 * Выброс гильзы/ItemEntity (addFreshEntity с владельцем Level в другом методе) не затрагивается.
 */
@Mixin(value = MountedBigCannonContraption.class, remap = false)
public class MountedBigCannonContraptionMixin {

    @WrapOperation(method = "fireShot",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),
            require = 0)
    private boolean cbccontraptiondamage$inheritVelocityFire(ServerLevel level, Entity projectile, Operation<Boolean> original,
                                                             @Local(argsOnly = true) PitchOrientedContraptionEntity entity) {
        CarrierVelocity.inherit(projectile, entity);
        return original.call(level, projectile);
    }

    @WrapOperation(method = "actuallyFireDropMortar",
            at = @At(value = "INVOKE",
                     target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),
            require = 0)
    private boolean cbccontraptiondamage$inheritVelocityMortar(ServerLevel slevel, Entity projectile, Operation<Boolean> original) {
        CarrierVelocity.inherit(projectile, ((Contraption) (Object) this).entity);
        return original.call(slevel, projectile);
    }
}
