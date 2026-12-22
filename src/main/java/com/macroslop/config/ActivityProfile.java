package com.macroslop.config;


public enum ActivityProfile {
    MINING("Mining"),
    FARMING("Farming"),
    FISHING("Fishing"),
    CUSTOM("Custom");

    public final String displayName;
    ActivityProfile(String displayName) { this.displayName = displayName; }
    public ActivityProfile next() {
        ActivityProfile[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
