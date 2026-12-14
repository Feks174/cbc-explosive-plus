package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import dev.feks.cbccontraptiondamage.ContraptionDamageHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.compat.sable.SableCompat;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

/**
 * Прямое попадание снаряда по физической постройке. CBC вызывает
 * SableCompat.impactContraption при каждом импакте снаряда по контрапшену,
 * но сам только толкает постройку (импульс). Координаты hitResult здесь
 * в plot-пространстве саблевела - вокруг точки попадания разрушаем небольшую
 * сферу блоков вне таблицы; блоки брони SAB при регулируемом столбце не трогаем.
 */
@Mixin(value = SableCompat.class, remap = false)
public abstract class SableImpactMixin {

    @Inject(method = "impactContraption", at = @At("TAIL"), remap = false)
    private static void cbccontraptiondamage$directHitDamage(Level level, HitResult hitResult,
                                                             AbstractCannonProjectile.ImpactResult impactResult,
                                                             ProjectileContext projectileContext, CallbackInfo ci) {
        if (!(level instanceof ServerLevel serverLevel))
            return;
        ContraptionDamageHandler.applyImpact(serverLevel, hitResult.getLocation(),
                ArmorTiers.columnOf(projectileContext.projectile));
    }
}
