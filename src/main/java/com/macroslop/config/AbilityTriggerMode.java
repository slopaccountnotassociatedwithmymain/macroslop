package com.macroslop.config;


public enum AbilityTriggerMode {
    CHAT_AND_COOLDOWN("Chat + Cooldown"),
    CHAT_ONLY("Chat Message Only"),
    COOLDOWN_ONLY("Cooldown Timer Only");

    public final String displayName;
    AbilityTriggerMode(String displayName) { this.displayName = displayName; }
    public AbilityTriggerMode next() {
        AbilityTriggerMode[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
