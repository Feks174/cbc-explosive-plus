package dev.feks.cbccontraptiondamage.mixin;

import dev.feks.cbccontraptiondamage.ArmorTiers;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ImpactExplosion;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shell.APShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.APShotProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.solid_shot.SolidShotProjectile;

/**
 * 1.16.0: правила снарядов против брони SAB (строго по запросу пользователя):
 *  - solid_shot ("Тяжелый снаряд") НЕ пробивает тяжёлую броню (hardsteel/nickel) - STOP;
 *  - ap_shell ("Каморный снаряд") при контакте с тяжёлой бронёй не пробивает её и
 *    производит взрыв радиуса 1 в точке контакта ("в 1 блоке радиуса от себя");
 *  - composite: ap_shell пробивает 1 блок композитной брони, ap_shot ("Сплошной
 *    снаряд") - 2 блока в глубину; solid_shot ("Тяжелый снаряд") НЕ пробивает
 *    композит (1.16.2) - STOP; дальше - остановка со стандартным сплэшем;
 *  - прочие снаряды и прочая броня - ванильное поведение CBC.
 *
 * Точка входа проверена по исходникам CBC 5.11.7 (GitHub Cannoneers-of-Create):
 * AbstractBigCannonProjectile#calculateBlockPenetration(ProjectileContext, BlockState, BlockHitResult).
 * Инжект HEAD+cancellable, без @Shadow: STOP-репликация массой/взрывом через
 * публичные API (setProjectileMass, indirectArtilleryFire, handleCustomExplosion).
 * 1.16.1: STOP выставляет impactPos через AbstractCannonProjectileAccessor
 * (паритет с ванильным заземлением снаряда); защита от NaN при нулевой скорости;
 * счётчик глубины композита сбрасывается на любом не-композитном блоке.
 * griefState не проверяется: мод принудительно ставит munitions.damageRestriction=
 * ALL_DAMAGE (CbcContraptionDamage), а прямая ссылка на CBCCfgMunitions тянет в
 * компиляцию недоступный catnip ConfigBase (урок CI 1.16.0).
 * Урок 1.12.2: никаких @WrapOperation с неверным числом аргументов.
 * Урок 1.14.3: прямой доступ к блокам только по уже загруженным координатам -
 * здесь состояние блока уже получено вызывающим кодом, чанки гарантированно есть.
 */
@Mixin(value = AbstractBigCannonProjectile.class, remap = false)
public abstract class CannonArmorPenetrationMixin {

    @Unique
    private int cbccontraptiondamage$compositeDepth = 0;

    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), cancellable = true)
    private void cbccontraptiondamage$customArmorRules(ProjectileContext projectileContext, BlockState state,
                                                       BlockHitResult blockHitResult,
                                                       CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir) {
        AbstractBigCannonProjectile self = (AbstractBigCannonProjectile) (Object) this;
        Level level = self.level();
        BlockPos pos = blockHitResult.getBlockPos();
        ArmorTiers.Tier tier = ArmorTiers.tier(state);

        // 1.16.1: счётчик глубины композита сбрасывается на ЛЮБОМ не-композитном блоке
        // (раньше стальная броня между композитными не сбрасывала счётчик)
        if (tier != ArmorTiers.Tier.COMPOSITE) this.cbccontraptiondamage$compositeDepth = 0;
        if (tier == ArmorTiers.Tier.NONE) return; // ваниль
        boolean unbreakable = state.getDestroySpeed(level, pos) == -1;
        if (unbreakable) {
            return; // ваниль: неразрушимое остаётся неразрушимым
        }

        // Тяжёлый снаряд не пробивает тяжёлую броню: STOP (без отскока)
        if (self instanceof SolidShotProjectile && tier == ArmorTiers.Tier.HEAVY) {
            cir.setReturnValue(this.cbccontraptiondamage$stop(self, level, state, blockHitResult, 2.0f, 2.0f, false));
            return;
        }
        // Каморный снаряд у тяжёлой брони: STOP + взрыв радиуса 1 от себя
        if (self instanceof APShellProjectile && tier == ArmorTiers.Tier.HEAVY) {
            cir.setReturnValue(this.cbccontraptiondamage$stop(self, level, state, blockHitResult, 1.0f, 1.0f, true));
            return;
        }
        // 1.16.2: Тяжелый снаряд (solid_shot) не пробивает композитную броню - STOP.
        // Без этого правила solid_shot проваливался в ваниль, и та пробивала композит
        // (copmositearmor: toughness 37, hardness 5 - проходим ванильной формулой).
        if (self instanceof SolidShotProjectile && tier == ArmorTiers.Tier.COMPOSITE) {
            cir.setReturnValue(this.cbccontraptiondamage$stop(self, level, state, blockHitResult, 2.0f, 2.0f, false));
            return;
        }
        // Композитная броня: ap_shell - 1 блок, ap_shot - 2 блока в глубину
        if (tier == ArmorTiers.Tier.COMPOSITE) {
            int maxDepth = self instanceof APShotProjectile ? 2 : (self instanceof APShellProjectile ? 1 : 0);
            if (maxDepth > 0 && this.cbccontraptiondamage$compositeDepth < maxDepth) {
                this.cbccontraptiondamage$compositeDepth++;
                cir.setReturnValue(this.cbccontraptiondamage$penetrate(level, pos));
                return;
            }
            if (maxDepth > 0) {
                cir.setReturnValue(this.cbccontraptiondamage$stop(self, level, state, blockHitResult, 2.0f, 2.0f, false));
                return;
            }
        }
    }

    @Unique
    private AbstractCannonProjectile.ImpactResult cbccontraptiondamage$stop(AbstractBigCannonProjectile self, Level level,
                                                                            BlockState state, BlockHitResult hit,
                                                                            float power, float entityPower, boolean atHit) {
        self.setProjectileMass(0);
        Vec3 hitLoc = hit.getLocation();
        Vec3 dir = self.getDeltaMovement();
        // 1.16.1: защита от normalize() нулевого вектора (NaN-координаты взрыва)
        Vec3 norm = dir.lengthSqr() > 1.0E-8 ? dir.normalize() : Vec3.ZERO;
        Vec3 loc = atHit ? hitLoc : hitLoc.add(norm.scale(2));
        if (!level.isClientSide) {
            // 1.16.1: паритет с ванильным STOP - impactPos заземляет снаряд на блок брони
            ((AbstractCannonProjectileAccessor) (Object) self).cbccontraptiondamage$setImpactPos(hit.getBlockPos());
            ImpactExplosion explosion = new ImpactExplosion(level, self, self.indirectArtilleryFire(false),
                    loc.x, loc.y, loc.z, power, entityPower, Explosion.BlockInteraction.KEEP);
            CreateBigCannons.handleCustomExplosion(level, explosion);
            var sound = state.getSoundType();
            level.playSound(null, loc.x, loc.y, loc.z, sound.getBreakSound(), SoundSource.BLOCKS,
                    sound.getVolume(), sound.getPitch());
        }
        return new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
    }

    @Unique
    private AbstractCannonProjectile.ImpactResult cbccontraptiondamage$penetrate(Level level, BlockPos pos) {
        if (!level.isClientSide)
            level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 11);
        return new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false);
    }
}
