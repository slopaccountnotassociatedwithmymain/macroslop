package com.macroslop.config;


public enum TimerBackground {
    NONE("None (Transparent)"),
    FROSTED_GLASS("Frosted Glass"),
    DARK_PILL("Dark Pill");

    public final String displayName;
    TimerBackground(String displayName) { this.displayName = displayName; }
    public TimerBackground next() {
        TimerBackground[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
