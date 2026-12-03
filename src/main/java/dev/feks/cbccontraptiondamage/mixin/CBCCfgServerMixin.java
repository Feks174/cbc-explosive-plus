package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.CfgContraptionDamage;
import net.createmod.catnip.config.ConfigBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.config.CBCCfgServer;

@Mixin(value = CBCCfgServer.class, remap = false)
public abstract class CBCCfgServerMixin {

    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void cbccontraptiondamage$addConfigSection(CallbackInfo ci) {
        CfgContraptionDamage.attachTo((ConfigBase) (Object) this);
    }
}
