package dev.feks.cbccontraptiondamage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.16.0: классификация блоков брони SAB по шаблонам ID.
 * SAB ("Create: Steel armor blocks") закрытый мод, точные ID не опубликованы,
 * поэтому используются шаблоны, согласованные с пользователем:
 *  - SAB-пространство: namespace "sab"/"s_a_b" ИЛИ путь содержит "steel";
 *  - COMPOSITE: путь содержит "copmosite" (реальный ID композитной брони SAB 1.4.3 -
 *    s_a_b:copmositearmor, опечатка в самом SAB; проверено по jar SAB 1.4.3)
 *    или "composite" (на случай исправления в будущих версиях SAB);
 *  - HEAVY: путь содержит "hardsteel" (подтверждено по jar SAB 1.4.3: блоки тяжёлой
 *    брони = hardsteelblock и цветные варианты) или "nickel" (s_a_b:nickelalloysteel,
 *    никелевая броня приравнена к тяжёлой по свойствам - запрос 1.16.0 п.7);
 *  - остальная SAB-броня (steelblock, lightsteelblock, doublesteelblock, камуфляж) = SAB_ARMOR.
 */
public final class ArmorTiers {

    public enum Tier { NONE, SAB_ARMOR, HEAVY, COMPOSITE }

    private ArmorTiers() {}

    public static Tier tier(BlockState state) {
        if (state == null || state.isAir()) return Tier.NONE;
        ResourceLocation loc = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (loc == null) return Tier.NONE;
        String ns = loc.getNamespace();
        String path = loc.getPath();
        boolean sab = ns.equals("sab") || ns.equals("s_a_b");
        if (!sab && !path.contains("steel")) return Tier.NONE;
        if (path.contains("copmosite") || path.contains("composite")) return Tier.COMPOSITE;
        if (path.contains("hardsteel") || path.contains("hard_steel") || path.contains("nickel")) return Tier.HEAVY;
        return sab ? Tier.SAB_ARMOR : Tier.NONE;
    }
}
