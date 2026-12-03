package dev.feks.cbccontraptiondamage;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class ContraptionDamageConfig {

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue COMBAT_SETTINGS_ENABLED;

    public static final ModConfigSpec.BooleanValue SPLASH_ENABLED;
    public static final ModConfigSpec.DoubleValue SPLASH_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue SPLASH_RADIUS_BONUS;
    public static final ModConfigSpec.DoubleValue SPLASH_STACK_WINDOW;
    public static final ModConfigSpec.DoubleValue MINECART_BLAST_RADIUS;
    public static final ModConfigSpec.IntValue SPLASH_MAX_BLOCKS;

    public static final ModConfigSpec.BooleanValue DIRECT_HIT_ENABLED;
    public static final ModConfigSpec.DoubleValue DIRECT_HIT_RADIUS;
    public static final ModConfigSpec.DoubleValue DIRECT_HIT_MULTIPLIER;

    public static final ModConfigSpec.BooleanValue DEBUG_LOGGING;
    public static final ModConfigSpec.BooleanValue DEBUG_CHAT;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("combatSettings");
        COMBAT_SETTINGS_ENABLED = builder
                .comment("Force CBC combat defaults on every config load (damageRestriction=ALL_DAMAGE, cannon recoil 0)")
                .define("enabled", true);
        builder.pop();

        builder.push("splashDamage");
        SPLASH_ENABLED = builder
                .comment("Splash block damage to Sable contraptions from explosions detonating nearby")
                .define("enabled", true);
        SPLASH_MULTIPLIER = builder
                .comment("Damage strength multiplier; higher values break tougher blocks at the same distance")
                .defineInRange("multiplier", 1.0, 0.0, 10.0);
        SPLASH_RADIUS_BONUS = builder
                .comment("Extra radius (blocks) added on top of the vanilla explosion radius when damaging contraptions; helps when the contraption hovers above the explosion center (e.g. TNT minecart blasts)")
                .defineInRange("radiusBonus", 2.0, 0.0, 16.0);
        SPLASH_STACK_WINDOW = builder
                .comment("Seconds a partial damage from an explosion stays accumulated on a block; repeated explosions in the same spot stack up until the block breaks (0 disables stacking)")
                .defineInRange("stackingWindowSeconds", 10.0, 0.0, 60.0);
        MINECART_BLAST_RADIUS = builder
                .comment("Guaranteed blast radius (blocks) for TNT minecart explosions when damaging contraptions; the minecart wave reaches this far even if the vanilla blast is smaller (0 = no bonus)")
                .defineInRange("minecartBlastRadius", 8.0, 0.0, 32.0);
        SPLASH_MAX_BLOCKS = builder
                .comment("Maximum contraption blocks destroyed per single explosion")
                .defineInRange("maxBlocks", 400, 1, 100000);
        builder.pop();

        builder.push("directHitDamage");
        DIRECT_HIT_ENABLED = builder
                .comment("Block damage to Sable contraptions on direct projectile/impact hit")
                .define("enabled", true);
        DIRECT_HIT_RADIUS = builder
                .comment("Radius of the damage sphere around the impact point (blocks)")
                .defineInRange("radius", 1.75, 0.5, 16.0);
        DIRECT_HIT_MULTIPLIER = builder
                .comment("Damage strength multiplier for direct hits")
                .defineInRange("multiplier", 1.0, 0.0, 10.0);
        builder.pop();

        builder.push("debug");
        DEBUG_LOGGING = builder
                .comment("Log explosion/impact processing details to the game log for troubleshooting")
                .define("logging", true);
        DEBUG_CHAT = builder
                .comment("Show damage diagnostics as chat messages in game (useful when server logs are unavailable)")
                .define("chatFeedback", true);
        builder.pop();

        SPEC = builder.build();
    }

    private ContraptionDamageConfig() {
    }
}
