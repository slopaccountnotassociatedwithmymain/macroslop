package com.macroslop.config;


public enum TimerFont {
    LIVESPLIT_SANS("LiveSplit Sans", "timer_sans_bold"),
    JETBRAINS_BOLD("JetBrains Bold", "timer_mono_bold"),
    JETBRAINS_CLEAN("JetBrains Clean", "timer_mono_clean"),
    SANS_CLEAN("Sans Clean", "timer_sans_clean"),
    MINECRAFT("Minecraft", null);

    public final String displayName;
    public final String fontId;

    TimerFont(String displayName, String fontId) {
        this.displayName = displayName;
        this.fontId = fontId;
    }

    public TimerFont next() {
        TimerFont[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
