package com.macroslop.config;


public enum EventType {
    REACH_Y("Reach Y Level"),
    LAND_ON_GROUND("Land On Ground"),
    LEAVE_GROUND("Leave Ground"),
    HIT_WALL("Hit Wall"),
    CHAT_CONTAINS("Chat Contains");

    public final String displayName;

    EventType(String displayName) {
        this.displayName = displayName;
    }

    public EventType next() {
        EventType[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
