package com.macroslop.config;


public class TimerConfig {
    public boolean enabled = true;
    public boolean showMillis = true;
    public boolean textShadow = true;
    public float scale = 2.0f;
    public TimerPosition position = TimerPosition.TOP_CENTER;
    public TimerFont font = TimerFont.LIVESPLIT_SANS;
    public TimerBackground background = TimerBackground.NONE;
    public float bgOpacity = 0.42f;
    public int runningColor = 0xFFFFFFFF;
    public int pausedColor = 0xFFA1A1AA;

    public void normalize() {
        if (position == null) position = TimerPosition.TOP_CENTER;
        if (font == null) font = TimerFont.LIVESPLIT_SANS;
        if (background == null) background = TimerBackground.NONE;
        scale = Math.max(1.0f, Math.min(3.5f, scale));
        bgOpacity = Math.max(0.0f, Math.min(1.0f, bgOpacity));
        if ((runningColor >>> 24) == 0) runningColor = 0xFFFFFFFF;
        if ((pausedColor >>> 24) == 0) pausedColor = 0xFFA1A1AA;
    }
}
