package com.macroslop.config;

import java.util.*;

public class MiningRoute {
    public String name = "Route 1";
    public boolean loop = true;
    public List<MiningWaypoint> waypoints = new ArrayList<>();

    public MiningRoute() {}

    public MiningRoute(String name, boolean loop) {
        this.name = name;
        this.loop = loop;
    }

    public void normalize(int idx) {
        if (name == null || name.isBlank()) name = "Route " + idx;
        if (waypoints == null) waypoints = new ArrayList<>();
        for (int i = 0; i < waypoints.size(); i++) {
            MiningWaypoint wp = waypoints.get(i);
            if (wp == null) {
                wp = new MiningWaypoint("Spot " + (i + 1), 0, 64, 0, RouteTravelMode.AUTO);
                waypoints.set(i, wp);
            }
            wp.normalize(i + 1);
        }
    }
}
