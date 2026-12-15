package dev.feks.cbccontraptiondamage;

import com.electronwill.nightconfig.core.Config;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;

import java.util.List;

/**
 * 1.15.0: конфиг CBC (ALL_DAMAGE, отдача 0), наследование скорости носителя,
 * разборка wreck'ов.
 * 1.16.0: правила снарядов против SAB-брони (CannonArmorPenetrationMixin) и
 * пробитие ТНТ/ТНТ-вагонеток через всю SAB-броню кроме композитной.
 * 1.17.0: переработка взрывов против брони (ExplosionArmorHandler, приоритет
 * LOWEST): динамит ломает броню кроме композитной в диаметре 2 блоков (мир + плот
 * Sable), прочие взрывы (снаряды-бомбы) броню не разрушают; совместимость с
 * Explosion Overhaul (ExplosionOverhaulCompat, инжекция в DestroyingBlacklist).
 */
@Mod(CbcContraptionDamage.MOD_ID)
public final class CbcContraptionDamage {

    public static final String MOD_ID = "cbccontraptiondamage";
    static final Logger LOGGER = LogUtils.getLogger();
    private static final String TARGET_MOD = "createbigcannons";

    public CbcContraptionDamage(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::onLoading);
        modEventBus.addListener(this::onReloading);
        modEventBus.addListener(this::registerPayloads);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ExplosionArmorHandler::onDetonate);
        NeoForge.EVENT_BUS.addListener(TntFallGuard::onEntityTick);
        NeoForge.EVENT_BUS.addListener((ServerAboutToStartEvent event) -> ExplosionOverhaulCompat.apply());
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(WreckDisassemblePayload.TYPE, WreckDisassemblePayload.STREAM_CODEC,
                WreckDisassembly::handle);
    }

    private void onLoading(ModConfigEvent.Loading event) {
        apply(event.getConfig());
    }

    private void onReloading(ModConfigEvent.Reloading event) {
        apply(event.getConfig());
    }

    private static void apply(ModConfig config) {
        if (!TARGET_MOD.equals(config.getModId()) || config.getType() != ModConfig.Type.SERVER)
            return;
        ModConfigSpec spec = (ModConfigSpec) config.getSpec();
        boolean changed = false;
        changed |= force(spec, List.of("munitions", "damageRestriction"), "ALL_DAMAGE");
        changed |= force(spec, List.of("cannons", "bigCannonRecoilScale"), 0.0);
        changed |= force(spec, List.of("cannons", "autocannonRecoilScale"), 0.0);

        if (changed) {
            spec.save();
            LOGGER.info("[CBC Contraption Damage] enforced: damageRestriction=ALL_DAMAGE, bigCannonRecoilScale=0, autocannonRecoilScale=0");
        }
    }

    private static boolean force(ModConfigSpec spec, List<String> path, Object desired) {
        return walk(spec.getValues().valueMap().values(), path, desired);
    }

    private static boolean walk(Iterable<Object> values, List<String> path, Object desired) {
        for (Object entry : values) {
            if (entry instanceof Config nested) {
                if (walk(nested.valueMap().values(), path, desired))
                    return true;
            } else if (entry instanceof ModConfigSpec.ConfigValue<?> value) {
                if (!value.getPath().equals(path))
                    continue;
                Object converted = convert(value.get(), desired);
                if (!converted.equals(value.get())) {
                    @SuppressWarnings("unchecked")
                    ModConfigSpec.ConfigValue<Object> raw = (ModConfigSpec.ConfigValue<Object>) value;
                    raw.set(converted);
                    LOGGER.info("[CBC Contraption Damage] set {} = {}", String.join(".", path), converted);
                }
                return true;
            }
        }
        LOGGER.warn("[CBC Contraption Damage] key {} not found in config", String.join(".", path));
        return false;
    }

    private static Object convert(Object current, Object desired) {
        if (current instanceof Enum<?> enumValue)
            return Enum.valueOf(enumValue.getDeclaringClass(), desired.toString());
        if (current instanceof Double)
            return ((Number) toNumber(desired)).doubleValue();
        if (current instanceof Float)
            return ((Number) toNumber(desired)).floatValue();
        if (current instanceof Integer)
            return ((Number) toNumber(desired)).intValue();
        if (current instanceof Long)
            return ((Number) toNumber(desired)).longValue();
        if (current instanceof Boolean)
            return Boolean.parseBoolean(desired.toString());
        return desired;
    }

    private static Number toNumber(Object value) {
        return value instanceof Number number ? number : Double.parseDouble(value.toString());
    }
}
