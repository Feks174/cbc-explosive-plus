package dev.feks.cbccontraptiondamage.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Доступ к источнику взрыва (private final Entity source), чтобы определить,
 * каким снарядом он вызван (см. ArmorTiers.columnOfExplosion).
 */
@Mixin(Explosion.class)
public interface ExplosionAccessor {

    @Accessor("source")
    Entity cbccontraptiondamage$getSource();
}
