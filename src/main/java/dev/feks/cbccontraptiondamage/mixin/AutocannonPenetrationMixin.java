package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * Автопушечные снаряды (2-А): ванильная автопушка CBC никогда не пробивает блоки
 * мгновенно - только накапливает урон через BLOCK_DAMAGE. Здесь:
 *
 *  - шанс по таблице сработал -> блок брони разрушается СРАЗУ (destroyBlock), снаряд
 *    летит дальше (PENETRATE) и проходит DEPTH[column][tier] блоков брони (4-Б);
 *  - шанс не сработал -> блок копит частичный урон CBC (ванильное накопление);
 *  - пулемётный патрон и прочие автопушечные снаряды вне таблицы - ваниль (1-А).
 *
 * Инжект стоит в HEAD и отменяет ванильное тело: масса снаряда не обнуляется
 * (ваниль делает setProjectileMass(0) при остановке), накопления урона нет.
 */
@Mixin(value = AbstractAutocannonProjectile.class, remap = false)
public abstract class AutocannonPenetrationMixin {

    @Unique
    private boolean cbccontraptiondamage$armorDecided;

    @Unique
    private boolean cbccontraptiondamage$armorPenetrating;

    @Unique
    private int cbccontraptiondamage$armorDepthLeft;

    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), cancellable = true, remap = false)
    private void cbccontraptiondamage$tierPenetration(ProjectileContext projectileContext, BlockState state,
                                                      BlockHitResult blockHitResult,
                                                      CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir) {
        int tier = ArmorTiers.tierOf(state);
        if (tier <= 0)
            return;
        Entity self = (Entity) (Object) this;
        int column = ArmorTiers.columnOf(self);
        if (column < 0)
            return;
        BlockPos pos = blockHitResult.getBlockPos();
        if (state.getDestroySpeed(self.level(), pos) < 0)
            return;
        if (!this.cbccontraptiondamage$armorDecided) {
            this.cbccontraptiondamage$armorDecided = true;
            this.cbccontraptiondamage$armorPenetrating = self.getRandom().nextFloat()
                    < ArmorTiers.chance(column, tier);
            this.cbccontraptiondamage$armorDepthLeft = this.cbccontraptiondamage$armorPenetrating
                    ? ArmorTiers.depth(column, tier)
                    : 0;
        }
        if (!(this.cbccontraptiondamage$armorPenetrating && this.cbccontraptiondamage$armorDepthLeft > 0))
            return;
        this.cbccontraptiondamage$armorDepthLeft--;
        self.level().destroyBlock(pos, false);
        cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false));
    }
}
