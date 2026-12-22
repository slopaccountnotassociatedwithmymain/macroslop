package com.macroslop.config;


public enum LoopCondition {
    ABOVE_Y("Y > Target Y"),
    BELOW_Y("Y < Target Y"),
    NOT_AT_Y("Y != Target Y"),
    NOT_ON_GROUND("Not On Ground"),
    NOT_AT_WALL("Not At Wall"),
    REPEAT_N("Repeat N Times");

    public final String displayName;

    LoopCondition(String displayName) {
        this.displayName = displayName;
    }

    public LoopCondition next() {
        LoopCondition[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
