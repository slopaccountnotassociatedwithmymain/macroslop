package com.macroslop.config;


public enum WallDir {
    ANY("Any Wall"),
    NORTH("North (-Z)"),
    SOUTH("South (+Z)"),
    EAST("East (+X)"),
    WEST("West (-X)"),
    UP("Up / Ceiling (+Y)"),
    DOWN("Down / Floor (-Y)");

    public final String displayName;

    WallDir(String displayName) {
        this.displayName = displayName;
    }

    public WallDir next() {
        WallDir[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
