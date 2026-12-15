package dev.feks.cbccontraptiondamage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Скорость физичной постройки (Sable sub-level) в заданной точке + перевод
 * мировых координат взрыва в плот-пространство.
 *
 * Архитектура Sable (проверено по декомпилятам sable 2.0.6 + companion 1.6.0):
 *  - блоки корабля лежат РЕАЛЬНЫМИ блоками в том же ServerLevel, в чанках
 *    плот-области (LevelPlot.plotPos..+logSize); ServerChunkCacheMixin
 *    перенаправляет getChunkNow/hasChunk в контейнер плотов, поэтому
 *    level.getBlockState(плотКоординаты) работает как обычно;
 *  - видимое положение корабля - это logicalPose (плот -> мир);
 *  - сущности, "прилипшие" к постройке, хранят координаты в плот-пространстве
 *    (SableCompanion.getContaining(Level, Position) ищет плот ПО ЧАНКУ
 *    переданной точки, т.е. в плот-координатах);
 *  - ванильный взрыв по блокам корабля ничего не разрушает: Sable's
 *    ExplosionMixin только ВЫЧИТАЕТ прочность брони плота из мощности
 *    (resistance) и даёт импульс физике. Разрушать блоки корабля взрывом
 *    должен сам мод (см. ExplosionArmorHandler.plotBlast).
 *
 * Поэтому для мировой точки взрыва плот ищется через
 * Sable.HELPER.getAllIntersecting(level, мироваяРамка) -> для каждого плота
 * logicalPose.transformPositionInverse(worldPoint) -> плот-BlockPos.
 * getContaining с мировой точкой НЕ годится (ищет по чанку => плот-пространство).
 *
 * Всё через рефлексию: мод не должен жёстко зависеть от Sable (он optional).
 */
public final class SableCarrierVelocity {

    private static volatile boolean initTried = false;
    private static boolean present = false;
    private static Object helper;              // dev.ryanhcode.sable.ActiveSableCompanion (Sable.HELPER)
    private static Method getContaining;       // (Level, Position) -> SubLevel  (плот-координаты!)
    private static Method getAllIntersecting;  // (Level, BoundingBox3dc) -> Iterable<SubLevel> (мировые)
    private static Constructor<?> bboxByAABB;  // BoundingBox3d(AABB)
    private static Method logicalPose;         // SubLevel.logicalPose() -> Pose3dc
    private static Method lastPose;            // SubLevel.lastPose() -> Pose3dc
    private static Method transformPosition;   // Pose3dc.transformPosition(Vec3) -> Vec3
    private static Method transformPosInverse; // Pose3dc.transformPositionInverse(Vec3) -> Vec3 (мир -> плот)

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
            Class<?> bboxInterface = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3dc");
            Class<?> bboxClass = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3d");
            getAllIntersecting = companion.getMethod("getAllIntersecting", Level.class, bboxInterface);
            bboxByAABB = bboxClass.getConstructor(AABB.class);
            Class<?> subLevel = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
            logicalPose = subLevel.getMethod("logicalPose");
            lastPose = subLevel.getMethod("lastPose");
            Class<?> pose = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc");
            transformPosition = pose.getMethod("transformPosition", Vec3.class);
            transformPosInverse = pose.getMethod("transformPositionInverse", Vec3.class);
            present = true;
        } catch (Throwable t) {
            present = false;
        }
    }

    /**
     * Мировая скорость (блоков/тик) точки физичной постройки Sable,
     * либо null, если Sable отсутствует или точка вне постройки.
     *
     * ВАЖНО: pos должна быть в плот-координатах (позиции сущностей,
     * прилипших к постройке, - именно плот-координаты).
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
     * Центры взрыва в плот-пространстве: для каждого плота, чья МИРОВАЯ рамка
     * пересекает сферу взрыва, переводит мировую точку взрыва в координаты
     * этого плота (там реально лежат его блоки). Возвращает пустой список,
     * если Sable отсутствует или взрыв вне построек.
     */
    public static List<BlockPos> plotBlastCenters(Level level, Vec3 worldCenter, double radius) {
        if (level == null || worldCenter == null || radius <= 0.0) return List.of();
        init();
        if (!present) return List.of();
        try {
            double r = Math.max(1.0, radius);
            AABB box = new AABB(worldCenter.x - r, worldCenter.y - r, worldCenter.z - r,
                    worldCenter.x + r, worldCenter.y + r, worldCenter.z + r);
            Object bbox = bboxByAABB.newInstance(box);
            Iterable<?> plots = (Iterable<?>) getAllIntersecting.invoke(helper, level, bbox);
            if (plots == null) return List.of();
            List<BlockPos> out = new ArrayList<>(1);
            for (Object plot : plots) {
                Object pose = logicalPose.invoke(plot);
                if (pose == null) continue;
                Vec3 local = (Vec3) transformPosInverse.invoke(pose, worldCenter);
                if (local == null) continue;
                out.add(BlockPos.containing(local.x, local.y, local.z));
            }
            return out;
        } catch (Throwable t) {
            return List.of();
        }
    }
}
