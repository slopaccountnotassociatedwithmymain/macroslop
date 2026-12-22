package com.macroslop.config;


public enum TimerPosition {
    TOP_CENTER("Top Center"),
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right"),
    BOTTOM_CENTER("Bottom Center");

    public final String displayName;
    TimerPosition(String displayName) { this.displayName = displayName; }
    public TimerPosition next() {
        TimerPosition[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
