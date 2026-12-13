package dev.feks.cbccontraptiondamage.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/**
 * Таблица уровней брони для кинетики CBC. При пробитии AbstractBigCannonProjectile
 * берёт свойства блока из BlockArmorPropertiesHandler; для брони SAB, которую
 * данный снаряд пробивать не может, подставляем почти бесконечную
 * жёсткость/прочность — снаряд гарантированно останавливается, блок цел.
 * Пробиваемые уровни считаются по обычной баллистике CBC (зависит от скорости
 * и массы снаряда). Для обычных блоков и не регулируемых источников ничего
 * не меняется.
 */
@Mixin(value = AbstractBigCannonProjectile.class, remap = false)
public abstract class BigCannonPenetrationMixin {

    @WrapOperation(method = "calculateBlockPenetration",
            at = @At(value = "INVOKE",
                    target = "Lrbasamoyai/createbigcannons/block_armor_properties/BlockArmorPropertiesHandler;getProperties(Lnet/minecraft/world/level/block/state/BlockState;)Lrbasamoyai/createbigcannons/block_armor_properties/BlockArmorPropertiesProvider;",
                    remap = false),
            require = 0, remap = false)
    // Цель getProperties — СТАТИЧЕСКИЙ метод, receiver у него отсутствует.
    // Снаряд достаём из ProjectileContext — параметра окружающего метода
    // calculateBlockPenetration(ProjectileContext, BlockState, BlockHitResult),
    // который MixinExtras разрешает дописать в конец сигнатуры обработчика.
    private BlockArmorPropertiesProvider cbccontraptiondamage$tierPenetration(
            BlockState state,
            Operation<BlockArmorPropertiesProvider> original,
            ProjectileContext projectileContext, BlockState enclosingState, BlockHitResult blockHitResult) {
        BlockArmorPropertiesProvider real = original.call(state);
        int tier = ArmorTiers.tierOf(state);
        if (tier <= 0)
            return real;
        if (projectileContext == null || projectileContext.projectile == null)
            return real;
        int rank = ArmorTiers.rankOf(projectileContext.projectile);
        if (rank == ArmorTiers.RANK_UNGOVERNED)
            return real;
        if (ArmorTiers.canPenetrate(rank, tier))
            return real;
        return ArmorTiers.INFINITE_ARMOR;
    }
}
