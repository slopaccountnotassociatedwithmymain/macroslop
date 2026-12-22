package com.macroslop.config;


public enum MiningMode {
    VEIN_MINER("Vein Miner"),
    POWDER_GRIND("Powder & Chests"),
    MINES_OF_DIVAN("Mines of Divan");

    public final String displayName;
    MiningMode(String displayName) { this.displayName = displayName; }
    public MiningMode next() {
        MiningMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
