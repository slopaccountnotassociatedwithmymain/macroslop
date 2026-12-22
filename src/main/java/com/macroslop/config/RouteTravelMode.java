package com.macroslop.config;


public enum RouteTravelMode {
    AUTO("Auto (AOTE/Walk)"),
    WALK("Walk Only"),
    AOTE("AOTE Teleport"),
    ETHERWARP("Etherwarp (AOTV)");

    public final String displayName;
    RouteTravelMode(String displayName) { this.displayName = displayName; }
    public RouteTravelMode next() {
        RouteTravelMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
