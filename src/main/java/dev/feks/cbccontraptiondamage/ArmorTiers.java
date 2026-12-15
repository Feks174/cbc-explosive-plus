package dev.feks.cbccontraptiondamage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.16.0: классификация блоков брони SAB по шаблонам ID.
 * SAB ("Create: Steel armor blocks") закрытый мод, точные ID не опубликованы,
 * поэтому используются шаблоны, согласованные с пользователем:
 *  - SAB-пространство: namespace "sab"/"s_a_b" ИЛИ путь содержит "steel";
 *  - COMPOSITE: путь содержит "composite";
 *  - HEAVY: путь содержит "hardsteel"/"hard_steel" (подтверждено HANDOVER 1.14.5:
 *    все ID тяжёлой брони SAB 1.4.3 содержат hardsteel) или "nickel"
 *    (никелевая броня приравнена к тяжёлой по свойствам - запрос 1.16.0 п.7);
 *  - остальная SAB-броня (сталь, лёгкая, камуфляж, цветные) = SAB_ARMOR.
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
        if (path.contains("composite")) return Tier.COMPOSITE;
        if (path.contains("hardsteel") || path.contains("hard_steel") || path.contains("nickel")) return Tier.HEAVY;
        return sab ? Tier.SAB_ARMOR : Tier.NONE;
    }
}
