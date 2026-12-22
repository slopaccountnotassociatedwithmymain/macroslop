package com.macroslop.config;

import com.macroslop.KeyHolderController;
import java.util.*;

public class PresetForm {
    public float yaw;
    public float pitch;
    public RotationMode mode;
    public List<String> heldKeys = new ArrayList<>();

    public PresetForm() {
        this(0.0f, 0.0f, RotationMode.BOTH);
    }

    public PresetForm(float yaw, float pitch, RotationMode mode) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.mode = mode;
    }

    public void normalize() {
        if (mode == null) mode = RotationMode.BOTH;
        pitch = Math.max(-90.0f, Math.min(90.0f, pitch));
        if (heldKeys == null) heldKeys = new ArrayList<>();
    }

    public boolean hasKey(KeyHolderController.HoldableKey key) {
        return heldKeys != null && heldKeys.contains(key.name());
    }

    public void setKey(KeyHolderController.HoldableKey key, boolean enabled) {
        if (heldKeys == null) heldKeys = new ArrayList<>();
        if (enabled) {
            if (!heldKeys.contains(key.name())) heldKeys.add(key.name());
        } else {
            heldKeys.remove(key.name());
        }
    }

    public Set<KeyHolderController.HoldableKey> getHeldKeySet() {
        Set<KeyHolderController.HoldableKey> set = EnumSet.noneOf(KeyHolderController.HoldableKey.class);
        if (heldKeys != null) {
            for (String name : heldKeys) {
                try {
                    set.add(KeyHolderController.HoldableKey.valueOf(name));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return set;
    }

    public String formatKeysShort() {
        Set<KeyHolderController.HoldableKey> set = getHeldKeySet();
        if (set.isEmpty()) return "No keys";
        List<String> parts = new ArrayList<>();
        for (KeyHolderController.HoldableKey k : set) {
            parts.add(k.shortLabel);
        }
        return String.join("+", parts);
    }
}
