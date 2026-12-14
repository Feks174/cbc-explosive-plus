package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import dev.feks.cbccontraptiondamage.ContraptionDamageHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Сплэш-урон по контрапшенам от взрывов. Любой взрыв (CBC-снаряды проходят
 * через CustomExplosion extends Explosion, TNT/крипер - vanilla Explosion)
 * доходит до vanilla Explosion.finalizeExplosion, поэтому инжекция в TAIL
 * покрывает все взрывы. Снарядам передаётся столбец таблицы (ArmorTiers.columnOfExplosion).
 */
@Mixin(Explosion.class)
public abstract class ExplosionMixin {

    @Shadow
    @Final
    private Level level;

    @Shadow
    @Final
    private double x;

    @Shadow
    @Final
    private double y;

    @Shadow
    @Final
    private double z;

    @Shadow
    @Final
    private float radius;

    @Shadow
    @Final
    private Entity source;

    @Inject(method = "finalizeExplosion", at = @At("TAIL"))
    private void cbccontraptiondamage$splashDamage(CallbackInfo ci) {
        if (!(this.level instanceof ServerLevel serverLevel))
            return;
        ContraptionDamageHandler.applyExplosion(serverLevel, new Vec3(this.x, this.y, this.z), this.radius,
                ArmorTiers.columnOfExplosion((Explosion) (Object) this, this.source));
    }
}
