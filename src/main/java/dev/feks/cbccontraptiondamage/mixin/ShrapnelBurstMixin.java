package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.big_cannon.grapeshot.GrapeshotBurst;
import rbasamoyai.createbigcannons.munitions.big_cannon.shrapnel.ShrapnelBurst;
import rbasamoyai.ritchiesprojectilelib.projectile_burst.ProjectileBurst;

/**
 * Пули шрапнельного (col 5) и картечного (col 4) снарядов: ванильно они бьют блоки
 * через BLOCK_DAMAGE.damageBlock (накопление урона) - по требованию накопление для
 * них убрано, вместо него шанс из таблицы:
 *
 *  - шанс сработал -> блок брони разрушается сразу (destroyBlock, без дропов);
 *  - шанс не сработал -> пуля ничего не делает с блоком.
 *
 * Каждый под-снаряд (пуля) при попадании удаляется из очереди (ProjectileBurst.tick),
 * поэтому каждая пуля бьёт максимум один блок - глубина таблицы к пулям не применяется,
 * каждая пуля бросает свой шанс.
 *
 * GrapeshotBurst наследует ShrapnelBurst и не переопределяет этот метод - один миксин
 * покрывает оба, столбец различается через instanceof GrapeshotBurst.
 */
@Mixin(value = ShrapnelBurst.class, remap = false)
public abstract class ShrapnelBurstMixin {

    @Inject(method = "onSubProjectileHitBlock", at = @At("HEAD"), cancellable = true, remap = false)
    private void cbccontraptiondamage$tierGate(BlockHitResult result,
                                               ProjectileBurst.SubProjectile subProjectile,
                                               CallbackInfo ci) {
        Level level = ((Entity) (Object) this).level();
        BlockState state = level.getBlockState(result.getBlockPos());
        int tier = ArmorTiers.tierOf(state);
        if (tier <= 0)
            return;
        int column = (Object) this instanceof GrapeshotBurst
                ? ArmorTiers.COL_GRAPESHOT
                : ArmorTiers.COL_SHRAPNEL;
        // Пуля встретила броню: ванильное накопление убрано, решает шанс из таблицы.
        ci.cancel();
        if (level.getRandom().nextFloat() < ArmorTiers.chance(column, tier)) {
            level.destroyBlock(result.getBlockPos(), false);
        }
    }
}
