package dev.feks.cbccontraptiondamage;

import net.createmod.catnip.config.ConfigBase;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Секция настроек, встраиваемая в серверный конфиг Create Big Cannons
 * (появляется в игровом экране настроек CBC последним разделом).
 * Регистрируется через механизм ConfigBase (catnip) миксином в CBCCfgServer,
 * поэтому значения хранятся в createbigcannons-server.toml и редактируются
 * прямо в игре через Server Config экран CBC.
 */
public class CfgContraptionDamage extends ConfigBase {

    public static CfgContraptionDamage CFG;

    public final ConfigBool enabled = b(true, "enabled",
            "Enable all contraption damage features of this companion mod");
    public final ConfigBool forceCombatDefaults = b(true, "forceCombatDefaults",
            "Force CBC defaults on every server config load: damageRestriction = ALL_DAMAGE, big cannon and autocannon recoil = 0");

    public final ConfigGroup splashDamage = group(0, "splashDamage",
            "Explosion splash damage to contraptions from nearby blasts (projectiles, TNT, minecart bombs)");
    public final ConfigFloat splashMultiplier = f(1.0f, 0f, 10f, "splashMultiplier",
            "Damage strength; higher values break tougher blocks at the same distance");
    public final ConfigFloat splashRadiusBonus = f(2.0f, 0f, 16f, "splashRadiusBonus",
            "Extra radius (blocks) added on top of the vanilla blast radius when damaging contraptions");
    public final ConfigInt splashMaxBlocks = i(400, 1, 100000, "splashMaxBlocks",
            "Maximum contraption blocks destroyed per single explosion");

    public final ConfigGroup minecartBomb = group(0, "minecartBomb",
            "TNT minecart bombs: the more TNT minecarts are clustered together, the stronger the blast against contraptions");
    public final ConfigFloat minecartBaseBlastRadius = f(6.0f, 0f, 32f, "baseBlastRadius",
            "Guaranteed blast radius (blocks) of a single TNT minecart explosion against contraptions");
    public final ConfigFloat minecartBonusPerCart = f(2.0f, 0f, 16f, "bonusPerExtraCart",
            "Extra blast radius (blocks) added for every additional TNT minecart near the explosion");
    public final ConfigFloat minecartCartScanRadius = f(8.0f, 2f, 32f, "cartScanRadius",
            "Radius (blocks) in which other TNT minecarts are counted to scale the blast");

    public final ConfigGroup directHitDamage = group(0, "directHitDamage",
            "Direct projectile hit damage to contraptions");
    public final ConfigFloat directHitRadius = f(1.75f, 0.5f, 16f, "radius",
            "Radius of the damage sphere around the impact point (blocks)");
    public final ConfigFloat directHitMultiplier = f(1.0f, 0f, 10f, "multiplier",
            "Damage strength for direct hits");

    @Override
    public String getName() {
        return "contraptionDamage";
    }

    public static boolean isEnabled() {
        return CFG != null && CFG.enabled.get();
    }

    /**
     * Встраивает секцию в чужой ConfigBase (CBCCfgServer). Точная копия логики
     * ConfigBase.nested(...): маркер группы + значение-регистратор, которые
     * добавляются в конец списка значений родителя, поэтому раздел появляется
     * последним (в самом низу экрана настроек CBC).
     */
    public static void attachTo(ConfigBase parent) {
        CfgContraptionDamage cfg = new CfgContraptionDamage();
        CFG = cfg;
        parent.new ConfigGroup(cfg.getName(), 0,
                "Settings of the CBC Contraption Damage companion mod");
        parent.new CValue<Object, ModConfigSpec.ConfigValue<Object>>(cfg.getName(), builder -> {
            cfg.depth = 0;
            cfg.registerAll(builder);
            if (cfg.depth > 0)
                builder.pop(cfg.depth);
            return null;
        });
    }
}
