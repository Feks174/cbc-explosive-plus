package dev.feks.cbccontraptiondamage.mixin;

import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * 1.16.1: доступ к protected полю impactPos суперкласса AbstractCannonProjectile.
 * Ванильный STOP внутри calculateBlockPenetration выставляет impactPos; на следующем
 * тике tick() вызывает CBCCompatTransformers.groundProjectile(level, this, impactPos) -
 * снаряд корректно "укладывается" у блока брони. Без этого снаряд после STOP
 * зависал в воздухе с нулевой скоростью до обработки nextVelocity.
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public interface AbstractCannonProjectileAccessor {

    @Accessor("impactPos")
    void cbccontraptiondamage$setImpactPos(BlockPos pos);
}
