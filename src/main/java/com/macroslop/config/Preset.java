package com.macroslop.config;

import java.util.*;

public class Preset {
    public String name;
    // Primary form fields kept at top level for backward compatibility with older macroslop.json
    public float yaw;
    public float pitch;
    public RotationMode mode;
    public List<String> heldKeys = new ArrayList<>();

    // Optional Alternative Form (a preset inside a preset)
    public boolean hasAltForm = false;
    public PresetForm alt = new PresetForm();

    public Preset() {
        this("Preset", 0.0f, 0.0f, RotationMode.BOTH);
    }

    public Preset(String name, float yaw, float pitch, RotationMode mode) {
        this.name = name;
        this.yaw = yaw;
        this.pitch = pitch;
        this.mode = mode;
    }

    public PresetForm primaryView() {
        PresetForm f = new PresetForm(yaw, pitch, mode);
        f.heldKeys = heldKeys;
        return f;
    }

    public PresetForm getForm(boolean useAlt) {
        if (useAlt && hasAltForm && alt != null) {
            return alt;
        }
        return primaryView();
    }

    public void normalize(int fallbackNum) {
        if (name == null || name.isBlank()) name = "Preset " + fallbackNum;
        if (mode == null) mode = RotationMode.BOTH;
        pitch = Math.max(-90.0f, Math.min(90.0f, pitch));
        if (heldKeys == null) heldKeys = new ArrayList<>();
        if (alt == null) alt = new PresetForm();
        alt.normalize();
    }
}
