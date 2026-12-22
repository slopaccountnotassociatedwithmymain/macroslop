package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Automatic Mining Route Recorder:
 * Toggle with a keybind (default F7), walk your route across veins/platforms, and waypoints are
 * automatically inserted at teleports (AOTE/Etherwarp), elevation changes, sharp turns/corners,
 * stops/POIs, and max spacing intervals.
 */
public class RouteRecorderController {
    private boolean recording = false;
    private com.macroslop.config.MiningRoute targetRoute = null;

    private double lastX = 0.0, lastY = 0.0, lastZ = 0.0;
    private double prevTickX = 0.0, prevTickY = 0.0, prevTickZ = 0.0;
    private float lastHeadingYaw = 0.0f;
    private boolean hasLastHeading = false;

    private double stillAnchorX = 0.0, stillAnchorZ = 0.0;
    private long stillSinceMs = 0L;
    private int recordedCount = 0;

    public boolean isRecording() { return recording; }
    public com.macroslop.config.MiningRoute getTargetRoute() { return targetRoute; }

    public void toggle(MacroslopConfig config) {
        if (recording) {
            stop(config);
        } else {
            start(config);
        }
    }

    public void start(MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || config == null || config.mining == null) return;
        com.macroslop.config.MiningConfig cfg = config.mining;
        cfg.normalize();

        com.macroslop.config.MiningRoute existing = MiningMacroController.getSelectedRoute(cfg);
        if (existing != null && existing.waypoints.isEmpty()) {
            targetRoute = existing;
        } else {
            targetRoute = new com.macroslop.config.MiningRoute("Recorded " + (cfg.routes.size() + 1), true);
            cfg.routes.add(targetRoute);
            cfg.selectedRouteIndex = cfg.routes.size() - 1;
        }
        cfg.useRoute = true;
        cfg.showPathPreview = true;

        double x = Math.floor(mc.player.getX()) + 0.5;
        double y = Math.floor(mc.player.getY());
        double z = Math.floor(mc.player.getZ()) + 0.5;

        targetRoute.waypoints.clear();
        recordedCount = 0;
        addWaypoint(x, y, z, com.macroslop.config.RouteTravelMode.AUTO);

        prevTickX = mc.player.getX();
        prevTickY = mc.player.getY();
        prevTickZ = mc.player.getZ();
        stillAnchorX = mc.player.getX();
        stillAnchorZ = mc.player.getZ();
        stillSinceMs = System.currentTimeMillis();
        hasLastHeading = false;
        recording = true;

        mc.player.sendOverlayMessage(Component.literal(
                "§c● §fRoute Recording: §aSTARTED §7(" + targetRoute.name + " • Walk & press F7 to stop)"));
    }

    public void stop(MacroslopConfig config) {
        if (!recording) return;
        recording = false;

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && targetRoute != null) {
            double x = Math.floor(mc.player.getX()) + 0.5;
            double y = Math.floor(mc.player.getY());
            double z = Math.floor(mc.player.getZ()) + 0.5;
            double distFromLast = dist3D(x, y, z, lastX, lastY, lastZ);
            if (distFromLast >= 2.0) {
                addWaypoint(x, y, z, com.macroslop.config.RouteTravelMode.AUTO);
            }
        }
        if (config != null) {
            config.save();
        }
        if (mc != null && mc.player != null && targetRoute != null) {
            mc.player.sendOverlayMessage(Component.literal(
                    "§b[Macroslop] §aSaved §e" + recordedCount + " waypoints §ato §f" + targetRoute.name));
        }
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (!recording) return;
        if (mc == null || mc.player == null || mc.level == null || config == null || config.mining == null || targetRoute == null) {
            stop(config);
            return;
        }
        com.macroslop.config.MiningConfig cfg = config.mining;
        long now = System.currentTimeMillis();

        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        double wx = Math.floor(px) + 0.5;
        double wy = Math.floor(py);
        double wz = Math.floor(pz) + 0.5;

        double tickStep = dist3D(px, py, pz, prevTickX, prevTickY, prevTickZ);
        double distFromLast = dist3D(wx, wy, wz, lastX, lastY, lastZ);
        double horizFromLast = Math.hypot(wx - lastX, wz - lastZ);

        // Update stationary / POI anchor
        if (Math.hypot(px - stillAnchorX, pz - stillAnchorZ) > 0.35) {
            stillAnchorX = px;
            stillAnchorZ = pz;
            stillSinceMs = now;
        }

        // Compute current movement heading when actually moving horizontally
        if (horizFromLast >= 1.2) {
            float curHeading = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(wz - lastZ, wx - lastX)) - 90.0));
            if (!hasLastHeading) {
                lastHeadingYaw = curHeading;
                hasLastHeading = true;
            }
        }

        // 1. Teleport / AOTE / Etherwarp detection
        if (tickStep >= 4.5 && distFromLast >= 3.0) {
            com.macroslop.config.RouteTravelMode mode = mc.player.isShiftKeyDown()
                    ? com.macroslop.config.RouteTravelMode.ETHERWARP
                    : com.macroslop.config.RouteTravelMode.AOTE;
            addWaypoint(wx, wy, wz, mode);
            hasLastHeading = false;
            stillSinceMs = now;
        }
        // 2. Significant elevation change
        else if (Math.abs(wy - lastY) >= 2.2 && distFromLast >= 2.2) {
            addWaypoint(wx, wy, wz, com.macroslop.config.RouteTravelMode.AUTO);
            hasLastHeading = false;
            stillSinceMs = now;
        }
        // 3. Sharp turn / corner
        else if (horizFromLast >= 3.0 && hasLastHeading) {
            float curHeading = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(wz - lastZ, wx - lastX)) - 90.0));
            float deltaYaw = Math.abs(Mth.wrapDegrees(curHeading - lastHeadingYaw));
            if (deltaYaw >= 38.0f) {
                addWaypoint(wx, wy, wz, com.macroslop.config.RouteTravelMode.AUTO);
                lastHeadingYaw = curHeading;
                stillSinceMs = now;
            } else if (distFromLast >= cfg.routeRecordMinSpacing) {
                addWaypoint(wx, wy, wz, com.macroslop.config.RouteTravelMode.AUTO);
                lastHeadingYaw = curHeading;
                stillSinceMs = now;
            }
        }
        // 4. POI / brief stop (>= 1.1s stationary away from last waypoint)
        else if ((now - stillSinceMs) >= 1100L && distFromLast >= 2.8) {
            addWaypoint(wx, wy, wz, com.macroslop.config.RouteTravelMode.AUTO);
            hasLastHeading = false;
            stillSinceMs = now;
        }
        // 5. Regular spacing cap
        else if (distFromLast >= cfg.routeRecordMinSpacing) {
            addWaypoint(wx, wy, wz, com.macroslop.config.RouteTravelMode.AUTO);
            if (horizFromLast >= 0.8) {
                lastHeadingYaw = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(wz - lastZ, wx - lastX)) - 90.0));
                hasLastHeading = true;
            }
            stillSinceMs = now;
        }

        prevTickX = px;
        prevTickY = py;
        prevTickZ = pz;
    }

    private void addWaypoint(double x, double y, double z, com.macroslop.config.RouteTravelMode mode) {
        if (targetRoute == null) return;
        String name = "Spot " + (targetRoute.waypoints.size() + 1);
        targetRoute.waypoints.add(new com.macroslop.config.MiningWaypoint(name, x, y, z, mode));
        lastX = x;
        lastY = y;
        lastZ = z;
        recordedCount = targetRoute.waypoints.size();
    }

    private static double dist3D(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public void renderHud(GuiGraphicsExtractor graphics, MacroslopConfig config) {
        if (!recording || config == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;
        String name = targetRoute != null ? targetRoute.name : "Route";
        String text = String.format(Locale.ROOT, "⏺ Recording Route • %s • %d spots", name, recordedCount);
        ModernUi.drawStatusBadge(graphics, mc.font, config, text, ModernUi.danger(), ModernUi.nextStatusSlot());
    }
}
