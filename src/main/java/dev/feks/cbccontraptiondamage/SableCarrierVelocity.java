package dev.feks.cbccontraptiondamage;

import net.minecraft.core.Position;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Скорость физичной постройки (Sable sub-level) в заданной мировой точке.
 *
 * Sable — плоты в тех же чанках: корабль не является Entity, поэтому getDeltaMovement()
 * у стоящих на нём сущностей бесполезен. Скорость берём как разницу между текущей
 * позой постройки (logicalPose) и позой прошлого тика (lastPose) для той же точки —
 * это даёт мировую скорость точки в блоках/тик, включая вклад вращения постройки
 * (та же аппроксимация, что использует сам Sable на клиенте, но без перевода в сек).
 *
 * Всё через рефлексию: мод не должен жёстко зависеть от Sable (он optional).
 */
public final class SableCarrierVelocity {

    private static volatile boolean initTried = false;
    private static boolean present = false;
    private static Object helper;              // dev.ryanhcode.sable.ActiveSableCompanion (Sable.HELPER)
    private static Method getContaining;       // (Level, Position) -> SubLevel
    private static Method logicalPose;         // SubLevel.logicalPose() -> Pose3dc
    private static Method lastPose;            // SubLevel.lastPose() -> Pose3dc
    private static Method transformPosition;   // Pose3dc.transformPosition(Vec3) -> Vec3
    private static Method transformPosInverse; // Pose3d.transformPositionInverse(Vec3) -> Vec3 (мир -> плот)

    private SableCarrierVelocity() {}

    private static synchronized void init() {
        if (initTried) return;
        initTried = true;
        try {
            Class<?> sable = Class.forName("dev.ryanhcode.sable.Sable");
            Field f = sable.getField("HELPER");
            Object h = f.get(null);
            if (h == null) return;
            helper = h;
            Class<?> companion = helper.getClass();
            // ActiveSableCompanion.getContaining(Level, Position) — Vec3 implements Position
            getContaining = companion.getMethod("getContaining", Level.class, Position.class);
            Class<?> subLevel = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
            logicalPose = subLevel.getMethod("logicalPose");
            lastPose = subLevel.getMethod("lastPose");
            Class<?> pose = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc");
            transformPosition = pose.getMethod("transformPosition", Vec3.class);
            // 1.17.1: мир -> плот. CBC-трансформер (transformFromShip) делает ОБРАТНОЕ
            // (плот -> мир, проверено по декомпиляту SableCompat), поэтому трансформацию
            // в плот делаем сами через Pose3d.transformPositionInverse(Vec3).
            Class<?> poseClass = logicalPose.getReturnType();
            for (Method m : poseClass.getMethods()) {
                if ("transformPositionInverse".equals(m.getName())
                        && m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == Vec3.class) {
                    transformPosInverse = m;
                    break;
                }
            }
            present = true;
        } catch (Throwable t) {
            present = false;
        }
    }

    /**
     * Мировая скорость (блоков/тик) точки физичной постройки Sable,
     * либо null, если Sable отсутствует или точка вне постройки.
     */
    public static Vec3 pointVelocity(Level level, Vec3 pos) {
        if (level == null || pos == null) return null;
        init();
        if (!present) return null;
        try {
            Object subLevel = getContaining.invoke(helper, level, pos);
            if (subLevel == null) return null;
            Object cur = logicalPose.invoke(subLevel);
            Object last = lastPose.invoke(subLevel);
            if (cur == null || last == null) return null;
            Vec3 now = (Vec3) transformPosition.invoke(cur, pos);
            Vec3 prev = (Vec3) transformPosition.invoke(last, pos);
            return now.subtract(prev);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 1.17.1: перевод мировой точки в координаты физ-постройки (плот-пространство).
     * Возвращает null, если Sable отсутствует, точка вне постройки или поза недоступна.
     */
    public static BlockPos worldToPlotBlock(Level level, Vec3 pos) {
        if (level == null || pos == null || transformPosInverse == null) return null;
        init();
        if (!present || transformPosInverse == null) return null;
        try {
            Object subLevel = getContaining.invoke(helper, level, pos);
            if (subLevel == null) return null;
            Object pose = logicalPose.invoke(subLevel);
            if (pose == null) return null;
            Vec3 plot = (Vec3) transformPosInverse.invoke(pose, pos);
            if (plot == null) return null;
            return BlockPos.containing(plot.x, plot.y, plot.z);
        } catch (Throwable t) {
            return null;
        }
    }
}
