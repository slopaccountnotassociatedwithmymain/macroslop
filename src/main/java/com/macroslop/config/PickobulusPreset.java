package com.macroslop.config;


public class PickobulusPreset {
    public String name = "Throw 1";
    public float pitch = 0.0f;
    public float yaw = 0.0f;

    public PickobulusPreset() {}

    public PickobulusPreset(String name, float pitch, float yaw) {
        this.name = name;
        this.pitch = pitch;
        this.yaw = yaw;
    }

    public void normalize(int idx) {
        if (name == null || name.isBlank()) name = "Throw " + idx;
        pitch = Math.max(-90.0f, Math.min(90.0f, pitch));
    }
}
