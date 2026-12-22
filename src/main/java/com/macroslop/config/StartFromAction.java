package com.macroslop.config;


public class StartFromAction {
    public boolean enabled = false;
    public boolean doRotate = false;
    public float pitch = 0.0f;
    public float yaw = 0.0f;
    public int hotbarSlot = -1; // -1 = keep, 0..8 = slot 1..9
    public int presetForm = 0;  // 0 = keep, 1 = primary, 2 = alt
    public String command = "";

    public void normalize() {
        pitch = Math.max(-90.0f, Math.min(90.0f, pitch));
        hotbarSlot = Math.max(-1, Math.min(8, hotbarSlot));
        presetForm = Math.max(0, Math.min(2, presetForm));
        if (command == null) command = "";
    }
}
