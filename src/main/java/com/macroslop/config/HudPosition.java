package com.macroslop.config;


public enum HudPosition {
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_RIGHT("Bottom Right");

    public final String displayName;

    HudPosition(String displayName) {
        this.displayName = displayName;
    }

    public HudPosition next() {
        HudPosition[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
