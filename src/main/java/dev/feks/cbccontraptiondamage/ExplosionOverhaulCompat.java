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
 *
 * 1.17.1: дополнительно EO-взрывы наших источников (взрывы снарядов CBC, ТНТ,
 * ТНТ-вагонетки) переводятся в режим VANILLA через приватную карту
 * ExplosionOverhaul.SOURCE_MODES (sourceId -> ExplosionSourceMode.VANILLA):
 * в этом режиме EO-обработчик Detonate делает ранний return и не трогает
 * список разрушений - урон по физ-постройкам идёт ванильным конвейером
 * без потерь записей кораблей из toBlow.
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

            injectSourceModes();
        }
    }

    /**
     * EO: ExplosionOverhaul.SOURCE_MODES (Map<String, ExplosionSourceMode>) -
     * режим обработки взрыва по id источника (ns:path entity type). VANILLA =
     * EO-обработчик не вмешивается. Наши источники (взрывы снарядов CBC, ТНТ,
     * ТНТ-вагонетки) переводятся в VANILLA, чтобы EO не чистил toBlow и не
     * терял записи блоков кораблей (главная причина «нет урона по физ-постройкам»).
     */
    private static void injectSourceModes() {
        try {
            Class<?> eo = Class.forName("com.vinlanx.explosionoverhaul.ExplosionOverhaul");
            Field field = eo.getDeclaredField("SOURCE_MODES");
            field.setAccessible(true);
            Object obj = field.get(null);
            if (!(obj instanceof java.util.Map<?, ?> raw)) return;

            Class<?> modeClass = Class.forName("com.vinlanx.explosionoverhaul.ExplosionOverhaul$ExplosionSourceMode");
            Object vanilla = null;
            for (Object constant : modeClass.getEnumConstants()) {
                if ("VANILLA".equals(((Enum<?>) constant).name())) {
                    vanilla = constant;
                    break;
                }
            }
            if (vanilla == null) {
                CbcContraptionDamage.LOGGER.warn("[CBC Contraption Damage] Explosion Overhaul: ExplosionSourceMode.VANILLA not found, source-mode injection skipped");
                return;
            }

            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> modes = (java.util.Map<String, Object>) raw;
            int count = 0;
            for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
                ResourceLocation id = entry.getKey().location();
                String ns = id.getNamespace();
                if ("createbigcannons".equals(ns)
                        || ("minecraft".equals(ns) && ("tnt".equals(id.getPath()) || "tnt_minecart".equals(id.getPath())))) {
                    modes.putIfAbsent(id.toString(), vanilla);
                    ++count;
                }
            }
            CbcContraptionDamage.LOGGER.info("[CBC Contraption Damage] Explosion Overhaul: {} source ids set to VANILLA mode", count);
        } catch (NoSuchFieldException noMap) {
            CbcContraptionDamage.LOGGER.warn("[CBC Contraption Damage] Explosion Overhaul: SOURCE_MODES not found, source-mode injection skipped");
        } catch (Throwable t) {
            CbcContraptionDamage.LOGGER.warn("[CBC Contraption Damage] Explosion Overhaul source-mode injection failed: {}", t.toString());
        }
    }
}
