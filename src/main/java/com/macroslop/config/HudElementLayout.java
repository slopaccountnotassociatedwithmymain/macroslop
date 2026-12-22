package com.macroslop.config;


public class HudElementLayout {
    public boolean custom = false;
    public float normX = 0.02f;
    public float normY = 0.03f;
    public float scale = 1.0f;

    public HudElementLayout() {}

    public HudElementLayout(boolean custom, float normX, float normY, float scale) {
        this.custom = custom;
        this.normX = normX;
        this.normY = normY;
        this.scale = scale;
    }

    public void normalize() {
        if (!Float.isFinite(normX)) normX = 0.02f;
        if (!Float.isFinite(normY)) normY = 0.03f;
        if (!Float.isFinite(scale)) scale = 1.0f;
        normX = Math.max(0.0f, Math.min(0.98f, normX));
        normY = Math.max(0.0f, Math.min(0.98f, normY));
        scale = Math.max(0.5f, Math.min(3.5f, scale));
    }

    public int resolveX(int screenW, int scaledW) {
        int maxX = Math.max(4, screenW - scaledW - 4);
        return Math.max(4, Math.min(maxX, Math.round(normX * screenW)));
    }

    public int resolveY(int screenH, int scaledH) {
        int maxY = Math.max(4, screenH - scaledH - 4);
        return Math.max(4, Math.min(maxY, Math.round(normY * screenH)));
    }
}
