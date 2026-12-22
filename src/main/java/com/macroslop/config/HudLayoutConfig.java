package com.macroslop.config;


public class HudLayoutConfig {
    public HudElementLayout timerHud = new HudElementLayout(false, 0.44f, 0.04f, 1.0f);
    public HudElementLayout statusHud = new HudElementLayout(false, 0.015f, 0.02f, 1.0f);
    public HudElementLayout alertHud = new HudElementLayout(false, 0.25f, 0.14f, 1.0f);
    public HudElementLayout statsHud = new HudElementLayout(false, 0.015f, 0.16f, 1.0f);

    public void normalize() {
        if (timerHud == null) timerHud = new HudElementLayout(false, 0.44f, 0.04f, 1.0f);
        if (statusHud == null) statusHud = new HudElementLayout(false, 0.015f, 0.02f, 1.0f);
        if (alertHud == null) alertHud = new HudElementLayout(false, 0.25f, 0.14f, 1.0f);
        if (statsHud == null) statsHud = new HudElementLayout(false, 0.015f, 0.16f, 1.0f);
        timerHud.normalize();
        statusHud.normalize();
        alertHud.normalize();
        statsHud.normalize();
    }
}
