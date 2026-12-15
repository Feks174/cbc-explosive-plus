package dev.feks.cbccontraptiondamage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.17.0: совместимость с Explosion Overhaul (com.vinlanx.explosionoverhaul).
 * EO в Detonate перестраивает список разрушений взрыва (а в async-режиме кратеров
 * вообще чистит его и разрушает блоки своим планировщиком), поэтому наша защита
 * брони через мутацию списка на него не действует. Решение: вся броня, известная
 * модпу (ArmorTiers != NONE), добавляется в приватный статический список
 * ExplosionOverhaul.EXPLOSION_BLACKLIST - тот же, что наполняется из
 * config/explosionoverhaul/DestroyingBlacklist.json. Кратеры EO перестают
 * разрушать броню; разрушение брони остаётся за нашими правилами
 * (ExplosionArmorHandler + CannonArmorPenetrationMixin).
 */
public final class ExplosionOverhaulCompat {

    private static volatile boolean applied = false;

    private ExplosionOverhaulCompat() {}

    public static void apply() {
        if (applied) return;
        synchronized (ExplosionOverhaulCompat.class) {
            if (applied) return;
            applied = true;
            try {
                Class<?> eo = Class.forName("com.vinlanx.explosionoverhaul.ExplosionOverhaul");
                Field field = eo.getDeclaredField("EXPLOSION_BLACKLIST");
                field.setAccessible(true);
                Object obj = field.get(null);
                if (!(obj instanceof List<?> list)) return;

                Set<String> ids = new HashSet<>();
                for (Block block : BuiltInRegistries.BLOCK) {
                    if (ArmorTiers.tier(block.defaultBlockState()) != ArmorTiers.Tier.NONE) {
                        ResourceLocation loc = BuiltInRegistries.BLOCK.getKey(block);
                        if (loc != null) ids.add(loc.toString());
                    }
                }
                @SuppressWarnings("unchecked")
                List<String> blacklist = (List<String>) list;
                List<String> addition = new ArrayList<>(ids);
                blacklist.addAll(addition);
                CbcContraptionDamage.LOGGER.info("[CBC Contraption Damage] Explosion Overhaul detected: {} armor blocks added to DestroyingBlacklist", addition.size());
            } catch (ClassNotFoundException missing) {
                // Explosion Overhaul не установлен - нечего делать
            } catch (Throwable t) {
                CbcContraptionDamage.LOGGER.warn("[CBC Contraption Damage] Explosion Overhaul blacklist injection failed: {}", t.toString());
            }
        }
    }
}
