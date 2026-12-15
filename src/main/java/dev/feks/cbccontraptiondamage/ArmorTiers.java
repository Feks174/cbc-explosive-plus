package dev.feks.cbccontraptiondamage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.16.0: классификация блоков брони SAB по шаблонам ID.
 * 1.16.1: результат классификации зависит только от Block - кэшируется
 * (ConcurrentHashMap по Block), чтобы не выполнять строковые проверки
 * и поиск в реестре на каждый блок взрыва/снаряда.
 * SAB - закрытый мод; шаблоны сверены с jar SAB 1.4.3:
 *  - SAB-пространство: namespace "sab"/"s_a_b" ИЛИ путь содержит "steel";
 *  - COMPOSITE: путь содержит "copmosite" (реальный ID композитной брони SAB 1.4.3 -
 *    s_a_b:copmositearmor, опечатка в самом SAB; проверено по jar SAB 1.4.3)
 *    или "composite" (на случай исправления в будущих версиях SAB);
 *    1.17.0: также createbigcannons:nethersteel_block и minecraft:netherite_block
 *    (приравнены к композитной брони по прочности и свойствам - запрос 1.17.0);
 *  - HEAVY: путь содержит "hardsteel" (подтверждено по jar SAB 1.4.3: блоки тяжёлой
 *    брони = hardsteelblock и цветные варианты) или "nickel" (s_a_b:nickelalloysteel,
 *    никелевая броня приравнена к тяжёлой по свойствам - запрос 1.16.0 п.7);
 *  - остальная SAB-броня (steelblock, lightsteelblock, doublesteelblock, камуфляж) = SAB_ARMOR.
 */
public final class ArmorTiers {

    public enum Tier { NONE, SAB_ARMOR, HEAVY, COMPOSITE }

    /**
     * 1.18.0: класс разрушения брони ВЗРЫВОМ динамита (ТНТ/ТНТ-вагонетка) -
     * форма области, в которой динамит ломает этот блок брони (запрос 1.18.0):
     *  - CROSS: крест 1 блока от центра (6 соседних блоков) - тяжёлая броня
     *    (hardsteelblock и цветные варианты);
     *  - CUBE1: куб 1 блока от центра (3x3x3) - никелевая (nickelalloysteel)
     *    и двуслойная (doublesteelblock и цветные варианты) броня;
     *  - CUBE2: куб 2 блока от центра (5x5x5) - мешок с песком (sandbag),
     *    лёгкая (lightsteelblock) и средняя (steelblock) броня и прочая сталь SAB;
     *  - COMPOSITE: не разрушается взрывом вообще (незерит/незер-сталь = композит);
     *  - NONE: не броня - разрушается ванильным конвейером взрыва.
     * Порядок проверок важен: "hardsteel"/"doublesteel" содержат подстроку
     * "steelblock" (hardSTEELBLOCK), поэтому проверяются раньше.
     */
    public enum Blast { NONE, CROSS, CUBE1, CUBE2, COMPOSITE }

    private static final Map<Block, Tier> CACHE = new ConcurrentHashMap<>();
    private static final Map<Block, Blast> BLAST_CACHE = new ConcurrentHashMap<>();

    private ArmorTiers() {}

    public static Tier tier(BlockState state) {
        if (state == null || state.isAir()) return Tier.NONE;
        return CACHE.computeIfAbsent(state.getBlock(), ArmorTiers::classify);
    }

    public static Blast blast(BlockState state) {
        if (state == null || state.isAir()) return Blast.NONE;
        return BLAST_CACHE.computeIfAbsent(state.getBlock(), ArmorTiers::classifyBlast);
    }

    private static Tier classify(Block block) {
        ResourceLocation loc = BuiltInRegistries.BLOCK.getKey(block);
        if (loc == null) return Tier.NONE;
        String ns = loc.getNamespace();
        String path = loc.getPath();
        boolean sab = ns.equals("sab") || ns.equals("s_a_b");
        if (!sab && !path.contains("steel") && !path.contains("netherite")) return Tier.NONE;
        if (path.contains("copmosite") || path.contains("composite")) return Tier.COMPOSITE;
        if (ns.equals("createbigcannons") && path.equals("nethersteel_block")) return Tier.COMPOSITE;
        if (ns.equals("minecraft") && path.equals("netherite_block")) return Tier.COMPOSITE;
        if (path.contains("hardsteel") || path.contains("hard_steel") || path.contains("nickel")) return Tier.HEAVY;
        return sab ? Tier.SAB_ARMOR : Tier.NONE;
    }

    private static Blast classifyBlast(Block block) {
        ResourceLocation loc = BuiltInRegistries.BLOCK.getKey(block);
        if (loc == null) return Blast.NONE;
        String ns = loc.getNamespace();
        String path = loc.getPath();
        if (path.contains("copmosite") || path.contains("composite")) return Blast.COMPOSITE;
        if (ns.equals("createbigcannons") && path.equals("nethersteel_block")) return Blast.COMPOSITE;
        if (ns.equals("minecraft") && path.equals("netherite_block")) return Blast.COMPOSITE;
        boolean sab = ns.equals("sab") || ns.equals("s_a_b");
        if (!sab) return Blast.NONE;
        if (path.contains("hardsteel")) return Blast.CROSS;
        if (path.contains("nickel") || path.contains("doublesteel")) return Blast.CUBE1;
        return Blast.CUBE2;
    }
}
