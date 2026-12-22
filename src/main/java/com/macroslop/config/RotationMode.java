package com.macroslop.config;


public enum RotationMode {
    BOTH("Both"),
    YAW_ONLY("Yaw Only"),
    PITCH_ONLY("Pitch Only");

    public final String displayName;

    RotationMode(String displayName) {
        this.displayName = displayName;
    }

    public RotationMode next() {
        RotationMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
