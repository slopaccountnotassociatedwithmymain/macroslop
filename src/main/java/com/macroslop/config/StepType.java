package com.macroslop.config;


public enum StepType {
    HOLD_KEYS("Hold Keys"),
    HOLD_UNTIL_WALL("Hold Until Wall"),
    HOLD_UNTIL_DELTA("Hold Until Coords Change"),
    HOLD_UNTIL_POS("Hold Until Coords"),
    WAIT_UNTIL_POS("Wait Until Coords"),
    WAIT_EVENT("Wait For Event"),
    WHILE_START("While Loop Start"),
    WHILE_END("While Loop End"),
    WAIT("Wait"),
    ROTATE("Smooth Rotate"),
    HOTBAR_SLOT("Hotbar Slot (1-9)"),
    ALERT("Sound / Alert"),
    COMMAND("Run Command"),
    SWAP_FORM("Preset / Form Action");

    public final String displayName;

    StepType(String displayName) {
        this.displayName = displayName;
    }

    public StepType next() {
        StepType[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
