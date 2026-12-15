package dev.feks.cbccontraptiondamage.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Доступ к приватным полям взрыва:
 *  - source: чтобы определить, каким снарядом вызван взрыв (см. ArmorTiers.columnOfExplosion);
 *  - level:  мир, в котором произошёл взрыв (нужен, чтобы найти Sable-подуровень, чьи plot-блоки
 *            сейчас оценивает калькулятор, и пересчитать центр взрыва в plot-координаты).
 */
@Mixin(Explosion.class)
public interface ExplosionAccessor {

    @Accessor("source")
    Entity cbccontraptiondamage$getSource();

    @Accessor("level")
    Level cbccontraptiondamage$getLevel();
}
