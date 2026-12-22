package com.macroslop.config;


public enum WaypointAction {
    MINE_ALL("Mine All"),
    MINE_FOR_SECONDS("Mine Ns"),
    WAIT_RESPAWN("Wait Respawn"),
    INTERACT_REFUEL("Refuel"),
    PAUSE("Pause"),
    COMMAND("Command");

    public final String displayName;
    WaypointAction(String displayName) { this.displayName = displayName; }
    public WaypointAction next() {
        WaypointAction[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }
}
