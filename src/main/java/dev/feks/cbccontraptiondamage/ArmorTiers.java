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

    private static final Map<Block, Tier> CACHE = new ConcurrentHashMap<>();

    private ArmorTiers() {}

    public static Tier tier(BlockState state) {
        if (state == null || state.isAir()) return Tier.NONE;
        return CACHE.computeIfAbsent(state.getBlock(), ArmorTiers::classify);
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
}
