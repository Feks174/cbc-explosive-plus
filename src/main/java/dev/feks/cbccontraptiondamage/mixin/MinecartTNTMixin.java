package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ContraptionDamageHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecartTNT.class)
public abstract class MinecartTNTMixin {

    @Inject(method = "explode(D)V", at = @At("TAIL"), require = 0)
    private void contraptiondamage$onExplode(double motionMultiplier, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (self.level() instanceof ServerLevel serverLevel) {
            ContraptionDamageHandler.applyTntMinecartBlast(serverLevel, self.position());
        }
    }
}
