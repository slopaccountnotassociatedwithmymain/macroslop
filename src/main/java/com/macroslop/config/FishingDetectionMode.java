package com.macroslop.config;


public enum FishingDetectionMode {
    HOLOGRAM_ONLY("SkyBlock Hologram (!!!)"),
    BOBBER_ONLY("Vanilla Bobber Dip"),
    BOTH("Both (Hologram + Bobber)");

    public final String displayName;
    FishingDetectionMode(String displayName) { this.displayName = displayName; }
    public FishingDetectionMode next() {
        FishingDetectionMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
