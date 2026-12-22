package com.macroslop.config;


public enum DivanSubMode {
    GOLD_MINING("Gold Mining"),
    TREASURE_FINDING("Treasure Finding");

    public final String displayName;
    DivanSubMode(String displayName) { this.displayName = displayName; }

    public DivanSubMode next() {
        return this == GOLD_MINING ? TREASURE_FINDING : GOLD_MINING;
    }
}
