package com.macroslop.config;


public enum UiSize {
    COMPACT("Compact", 460, 260),
    STANDARD("Standard", 510, 294),
    LARGE("Large", 560, 326),
    FULL("Full Screen", 640, 376);

    public final String displayName;
    public final int maxWidth;
    public final int maxHeight;

    UiSize(String displayName, int maxWidth, int maxHeight) {
        this.displayName = displayName;
        this.maxWidth = maxWidth;
        this.maxHeight = maxHeight;
    }

    public int panelWidth(int screenW) {
        return Math.max(420, Math.min(maxWidth, screenW - 24));
    }

    public int panelHeight(int screenH) {
        return Math.max(230, Math.min(maxHeight, screenH - 24));
    }

    public UiSize next() {
        UiSize[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
