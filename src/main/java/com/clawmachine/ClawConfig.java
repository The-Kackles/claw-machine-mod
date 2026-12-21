package com.clawmachine;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-side limits that admins can tune in serverconfig/clawmachine-server.toml. */
public final class ClawConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue DEFAULT_WIN_CHANCE;
    public static final ModConfigSpec.IntValue MIN_WIN_CHANCE;
    public static final ModConfigSpec.IntValue MAX_WIN_CHANCE;
    public static final ModConfigSpec.BooleanValue OWNER_ONLY_BREAK;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        DEFAULT_WIN_CHANCE = b.comment("Grab chance (percent) for a newly placed machine when the claw is lined up well.")
                .defineInRange("defaultWinChance", 35, 1, 100);
        MIN_WIN_CHANCE = b.comment("Lowest grab chance (percent) an owner can set.")
                .defineInRange("minWinChance", 5, 1, 100);
        MAX_WIN_CHANCE = b.comment("Highest grab chance (percent) an owner can set.")
                .defineInRange("maxWinChance", 100, 1, 100);
        OWNER_ONLY_BREAK = b.comment("If true, only the owner (or a creative-mode player) can break a claw machine.")
                .define("ownerOnlyBreak", true);
        SPEC = b.build();
    }

    private ClawConfig() {}
}
