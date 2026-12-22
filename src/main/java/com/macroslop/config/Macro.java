package com.macroslop.config;

import com.macroslop.MacroslopConfig;
import java.util.*;

public class Macro {
    public String name;
    public boolean loop = false;
    public boolean autoLockMouse = false;
    public int linkedPresetIndex = -1; // -1 = None
    public boolean jitterEnabled = false;
    public int jitterMinMs = 40;
    public int jitterMaxMs = 180;
    public StartFromAction startFromAction = new StartFromAction();
    public List<MacroStep> steps = new ArrayList<>();

    public Macro() {
        this("Macro", false);
    }

    public Macro(String name, boolean loop) {
        this.name = name;
        this.loop = loop;
    }

    public Macro copy() {
        Macro clone = MacroslopConfig.GSON.fromJson(MacroslopConfig.GSON.toJson(this), Macro.class);
        if (clone != null) {
            clone.name = this.name + " (Copy)";
            clone.normalize(1);
        }
        return clone;
    }

    public String toJson() {
        return MacroslopConfig.GSON.toJson(this);
    }

    public static Macro fromJson(String json) {
        try {
            Macro m = MacroslopConfig.GSON.fromJson(json, Macro.class);
            if (m != null && m.steps != null) {
                m.normalize(1);
                return m;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public void normalize(int fallbackNum) {
        if (name == null || name.isBlank()) name = "Macro " + fallbackNum;
        if (steps == null) steps = new ArrayList<>();
        if (startFromAction == null) startFromAction = new StartFromAction();
        startFromAction.normalize();
        jitterMinMs = Math.max(0, Math.min(10_000, jitterMinMs));
        jitterMaxMs = Math.max(jitterMinMs, Math.min(10_000, jitterMaxMs));
        for (int i = 0; i < steps.size(); i++) {
            MacroStep s = steps.get(i);
            if (s == null) {
                s = MacroStep.waitMs(500);
                steps.set(i, s);
            }
            s.normalize();
        }
    }
}
