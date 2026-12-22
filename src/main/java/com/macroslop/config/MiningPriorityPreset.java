package com.macroslop.config;


public enum MiningPriorityPreset {
    TITANIUM_FIRST("Titanium First"),
    MITHRIL_FIRST("Mithril First"),
    GEMSTONE_FIRST("Gemstone First"),
    ORES_FIRST("Classic Ores First");

    public final String displayName;
    MiningPriorityPreset(String displayName) { this.displayName = displayName; }
    public MiningPriorityPreset next() {
        MiningPriorityPreset[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
