package dev.feks.cbccontraptiondamage.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.feks.cbccontraptiondamage.ArmorTiers;
import dev.feks.cbccontraptiondamage.DiagLog;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.munitions.ImpactExplosion;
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

    /**
     * 1.14.1: true, когда снаряд ОСТАНОВЛЕН бронёй SAB (шанс не сработал или глубина исчерпана).
     * Ванильный CBC в этом случае создаёт сплэш-взрыв ImpactExplosion на 2 блока ЗА бронёй
     * (spallLoc = hitLoc + velocity * 2), из-за чего ломаются блоки внутри постройки.
     * Когда снаряд остановлен бронёй SAB, сплэш переносится на поверхность блока (hitLoc).
     */
    @Unique
    private boolean cbccontraptiondamage$stoppedBySableArmor;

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
        if (tier <= 0) {
            DiagLog.kineticUnknownInPlot(state, blockHitResult);
            return real;
        }
        if (projectileContext == null || projectileContext.projectile == null)
            return real;
        int column = ArmorTiers.columnOf(projectileContext.projectile);
        if (column == ArmorTiers.COL_UNGOVERNED) {
            DiagLog.kinetic(state, tier, column, "UNGOVERNED->vanilla", blockHitResult);
            return real;
        }
        BlockArmorPropertiesProvider result;
        String decision;
        if (column < 0) {
            this.cbccontraptiondamage$stoppedBySableArmor = true;
            result = ArmorTiers.INFINITE_ARMOR;
            decision = "STOP(no-column)";
        } else {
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
                result = ArmorTiers.ZERO_ARMOR;
                decision = "PENETRATE depthLeft=" + this.cbccontraptiondamage$armorDepthLeft;
            } else {
                this.cbccontraptiondamage$stoppedBySableArmor = true;
                result = ArmorTiers.INFINITE_ARMOR;
                decision = "STOP";
            }
        }
        DiagLog.kinetic(state, tier, column, decision, blockHitResult);
        return result;
    }

    /**
     * 1.14.1: сплэш-взрыв при остановке снаряда бронёй SAB переносится с точки ЗА бронёй
     * (ваниль: hitLoc + velocity * 2) на поверхность блока. Сам сплэш далее регулируется
     * радиусной таблицей (ExplosionDamageCalculatorMixin), а взрыватель (если есть) срабатывает
     * отдельно в точке попадания (FuzedBigCannonProjectile.onImpact -> detonate).
     */
    @WrapOperation(method = "calculateBlockPenetration",
            at = @At(value = "INVOKE",
                    target = "Lrbasamoyai/createbigcannons/munitions/ImpactExplosion;<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;DDDDFFLnet/minecraft/world/level/Explosion$BlockInteraction;)V",
                    remap = false),
            require = 0, remap = false)
    private ImpactExplosion cbccontraptiondamage$spallOnSurface(
            Level level, Entity source, DamageSource damageSource,
            double toBlowX, double toBlowY, double toBlowZ,
            float blockRadius, float entityRadius, Explosion.BlockInteraction interaction,
            Operation<ImpactExplosion> original,
            ProjectileContext projectileContext, BlockState enclosingState, BlockHitResult blockHitResult) {
        if (this.cbccontraptiondamage$stoppedBySableArmor && blockHitResult != null) {
            Vec3 loc = blockHitResult.getLocation();
            toBlowX = loc.x;
            toBlowY = loc.y;
            toBlowZ = loc.z;
        }
        this.cbccontraptiondamage$stoppedBySableArmor = false;
        return original.call(level, source, damageSource, toBlowX, toBlowY, toBlowZ,
                blockRadius, entityRadius, interaction);
    }
}
