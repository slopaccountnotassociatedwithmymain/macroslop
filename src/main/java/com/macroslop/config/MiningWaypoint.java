package com.macroslop.config;


public class MiningWaypoint {
    public String name = "Spot 1";
    public double x = 0.0;
    public double y = 64.0;
    public double z = 0.0;
    public RouteTravelMode travelMode = RouteTravelMode.AUTO;
    public WaypointAction action = WaypointAction.MINE_ALL;
    public int actionSeconds = 8;
    public String actionCommand = "";

    public MiningWaypoint() {}

    public MiningWaypoint(String name, double x, double y, double z, RouteTravelMode travelMode) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        this.travelMode = travelMode != null ? travelMode : RouteTravelMode.AUTO;
    }

    public void normalize(int idx) {
        if (name == null || name.isBlank()) name = "Spot " + idx;
        if (travelMode == null) travelMode = RouteTravelMode.AUTO;
        if (action == null) action = WaypointAction.MINE_ALL;
        actionSeconds = Math.max(1, Math.min(600, actionSeconds));
        if (actionCommand == null) actionCommand = "";
    }
}
