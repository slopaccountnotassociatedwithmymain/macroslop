package com.macroslop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Imports and exports MiningRoutes in both Macroslop JSON and ColeWeight JSON formats.
 */
public final class RouteSerializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private RouteSerializer() {}

    public static String exportRouteJson(com.macroslop.config.MiningRoute route) {
        if (route == null) return "{}";
        return GSON.toJson(route);
    }

    public static String exportColeWeightJson(com.macroslop.config.MiningRoute route) {
        JsonArray arr = new JsonArray();
        if (route != null && route.waypoints != null) {
            for (int i = 0; i < route.waypoints.size(); i++) {
                com.macroslop.config.MiningWaypoint wp = route.waypoints.get(i);
                JsonObject obj = new JsonObject();
                obj.addProperty("x", Math.floor(wp.x));
                obj.addProperty("y", Math.floor(wp.y));
                obj.addProperty("z", Math.floor(wp.z));
                JsonObject opts = new JsonObject();
                opts.addProperty("name", String.valueOf(i + 1));
                obj.add("options", opts);
                arr.add(obj);
            }
        }
        return GSON.toJson(arr);
    }

    public static com.macroslop.config.MiningRoute importRouteFromJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            JsonElement root = JsonParser.parseString(json.trim());
            if (root.isJsonArray()) {
                // ColeWeight format: [{"x":..., "y":..., "z":..., "options":{"name":"1"}}]
                JsonArray arr = root.getAsJsonArray();
                List<com.macroslop.config.MiningWaypoint> wps = new ArrayList<>();
                int idx = 1;
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject obj = el.getAsJsonObject();
                    if (!obj.has("x") || !obj.has("y") || !obj.has("z")) continue;
                    double x = obj.get("x").getAsDouble() + 0.5;
                    double y = obj.get("y").getAsDouble();
                    double z = obj.get("z").getAsDouble() + 0.5;
                    String name = "Spot " + idx;
                    if (obj.has("options") && obj.get("options").isJsonObject()) {
                        JsonObject opts = obj.getAsJsonObject("options");
                        if (opts.has("name") && !opts.get("name").getAsString().isBlank()) {
                            name = opts.get("name").getAsString();
                        }
                    } else if (obj.has("name") && !obj.get("name").getAsString().isBlank()) {
                        name = obj.get("name").getAsString();
                    }
                    wps.add(new com.macroslop.config.MiningWaypoint(
                            name, x, y, z, com.macroslop.config.RouteTravelMode.AUTO));
                    idx++;
                }
                if (wps.isEmpty()) return null;
                com.macroslop.config.MiningRoute r = new com.macroslop.config.MiningRoute("Imported Route", true);
                r.waypoints = wps;
                r.normalize(1);
                return r;
            } else if (root.isJsonObject()) {
                com.macroslop.config.MiningRoute r = GSON.fromJson(root, com.macroslop.config.MiningRoute.class);
                if (r == null || r.waypoints == null || r.waypoints.isEmpty()) return null;
                r.normalize(1);
                return r;
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
