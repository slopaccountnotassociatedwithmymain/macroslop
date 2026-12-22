package com.macroslop.config;


public enum PresetAction {
    SWAP_FORM("Swap Main/Alt Form"),
    SET_PRIMARY("Set Primary Form"),
    SET_ALT("Set Alt Form"),
    START_PRESET("Start Preset"),
    STOP_PRESET("Stop Preset");

    public final String displayName;

    PresetAction(String displayName) {
        this.displayName = displayName;
    }

    public PresetAction next() {
        PresetAction[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
