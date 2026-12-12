package dev.feks.cbccontraptiondamage;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * Наследование скорости носителя снарядами CBC.
 *
 * При выстреле из орудия, установленного на движущейся постройке, снаряд получает
 * только скорость выстрела относительно носителя. Этот хелпер добавляет к скорости
 * снаряда скорость самого носителя:
 *  1) собственное движение контрапшен-энтити;
 *  2) цепочка vehicle (лафет CANNON_CARRIAGE, вагонетки и т.п., до 10 звеньев);
 *  3) скорость физичной постройки Sable в точке орудия (через SableCarrierVelocity,
 *     включая вклад вращения постройки).
 *
 * Дополнительно вся цепочка носителя помечается "untouchable" на 3 тика, чтобы
 * быстроходная техника не уничтожала сама себя собственными снарядами сразу
 * после выстрела (CBC сам ставит только 1 тик на орудие и лафет).
 */
public final class CarrierVelocity {

    private static final int MAX_CHAIN = 10;
    private static final int UNTOUCHABLE_TICKS = 3;
    private static final double MIN_SQR = 1.0E-6;

    private CarrierVelocity() {}

    public static void inherit(Entity projectile, Entity contraptionEntity) {
        if (!(projectile instanceof AbstractCannonProjectile cannon) || contraptionEntity == null) return;
        if (!(contraptionEntity.level() instanceof ServerLevel level)) return;

        Vec3 carrier = contraptionEntity.getDeltaMovement();

        Entity v = contraptionEntity.getVehicle();
        int depth = 0;
        while (v != null && depth++ < MAX_CHAIN) {
            carrier = carrier.add(v.getDeltaMovement());
            v = v.getVehicle();
        }

        Vec3 ship = SableCarrierVelocity.pointVelocity(level, contraptionEntity.position());
        if (ship != null) {
            carrier = carrier.add(ship);
        }

        if (carrier.lengthSqr() > MIN_SQR) {
            cannon.setDeltaMovement(cannon.getDeltaMovement().add(carrier));
        }

        cannon.addUntouchableEntity(contraptionEntity, UNTOUCHABLE_TICKS);
        Entity w = contraptionEntity.getVehicle();
        int d2 = 0;
        while (w != null && d2++ < MAX_CHAIN) {
            cannon.addUntouchableEntity(w, UNTOUCHABLE_TICKS);
            w = w.getVehicle();
        }
    }
}
