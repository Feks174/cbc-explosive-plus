package dev.feks.cbccontraptiondamage.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/**
 * Таблица пробития брони SAB для кинетики больших снарядов CBC.
 *
 * 4-Б: шанс пробития выпадает ТОЛЬКО на первом слое брони, который встречает снаряд.
 *  - Шанс сработал -> снаряд гарантированно проходит DEPTH[column][tier] блоков брони
 *    (подставляем свойства с нулевой жёсткостью/прочностью -> CBC сам ломает блок
 *    и продолжает полёт);
 *  - Шанс не сработал -> блок остаётся цел (почти бесконечная жёсткость), снаряд
 *    останавливается, броню он больше не пробивает.
 *
 *  Снаряды вне таблицы (прочие CBC) -> броню не пробивают вообще;
 *  TACZ/крипер/бед и т.п. (UNGOVERNED) и обычные блоки -> без изменений.
 *
 * Цель getProperties - СТАТИЧЕСКИЙ метод, receiver у него отсутствует.
 * Снаряд достаём из ProjectileContext - параметра окружающего метода
 * calculateBlockPenetration(ProjectileContext, BlockState, BlockHitResult),
 * который MixinExtras разрешает дописать в конец сигнатуры обработчика.
 */
@Mixin(value = AbstractBigCannonProjectile.class, remap = false)
public abstract class BigCannonPenetrationMixin {

    @Unique
    private boolean cbccontraptiondamage$armorDecided;

    @Unique
    private boolean cbccontraptiondamage$armorPenetrating;

    @Unique
    private int cbccontraptiondamage$armorDepthLeft;

    @WrapOperation(method = "calculateBlockPenetration",
            at = @At(value = "INVOKE",
                    target = "Lrbasamoyai/createbigcannons/block_armor_properties/BlockArmorPropertiesHandler;getProperties(Lnet/minecraft/world/level/block/state/BlockState;)Lrbasamoyai/createbigcannons/block_armor_properties/BlockArmorPropertiesProvider;",
                    remap = false),
            require = 0, remap = false)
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
        int column = ArmorTiers.columnOf(projectileContext.projectile);
        if (column == ArmorTiers.COL_UNGOVERNED)
            return real;
        if (column < 0)
            return ArmorTiers.INFINITE_ARMOR;
        if (!this.cbccontraptiondamage$armorDecided) {
            this.cbccontraptiondamage$armorDecided = true;
            this.cbccontraptiondamage$armorPenetrating = ((Entity) (Object) this).getRandom().nextFloat()
                    < ArmorTiers.chance(column, tier);
            this.cbccontraptiondamage$armorDepthLeft = this.cbccontraptiondamage$armorPenetrating
                    ? ArmorTiers.depth(column, tier)
                    : 0;
        }
        if (this.cbccontraptiondamage$armorPenetrating && this.cbccontraptiondamage$armorDepthLeft > 0) {
            this.cbccontraptiondamage$armorDepthLeft--;
            return ArmorTiers.ZERO_ARMOR;
        }
        return ArmorTiers.INFINITE_ARMOR;
    }
}
