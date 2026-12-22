package com.macroslop.tasks.mining;

import com.macroslop.LocalPathfinder;
import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.MiningMacroController;
import com.macroslop.PathWalker;
import com.macroslop.input.InputController;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Custom Route runner, Multi-Route Scheduler, per-waypoint actions, AOTE/Etherwarp leg travel,
 * optional foot centering, and local vein walk fallback.
 */
public final class RouteRunnerTask {
    public interface Host {
        int getSavedPickaxeSlot();
        void setSavedPickaxeSlot(int slot);
        void setState(MiningMacroController.State state);
        long getWaitUntilMs();
        void setWaitUntilMs(long ms);
        void setSuppressTpCheckUntilMs(long ms);
        void stopWithReason(String reason);
        boolean startRefuelSequence(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now, int drillSlot, String reason);
        BlockPos findNearestVeinBlockInRadius(Minecraft mc, com.macroslop.config.MiningConfig cfg, int radius);
    }

    private int routeWaypointIndex = 0;
    private int aoteHopsThisLeg = 0;
    private com.macroslop.config.MiningWaypoint activeWaypoint = null;
    private int activeWaypointIdx = -1;
    private com.macroslop.config.MiningWaypoint currentArrivedWaypoint = null;
    private int currentArrivedWaypointIdx = -1;
    private com.macroslop.config.MiningWaypoint pendingCenterWaypoint = null;
    private int pendingCenterWaypointIdx = -1;
    private long waypointArrivedMs = 0L;
    private long waypointActionEndMs = 0L;
    private long legStartMs = 0L;
    private final Map<Integer, Integer> legFailureCounts = new HashMap<>();
    private int totalRouteFailures = 0;
    private int totalRouteRepaths = 0;
    private int schedulerLoopsCompleted = 0;
    private long schedulerRouteStartMs = 0L;
    private boolean pendingPostRefuelAdvance = false;

    // Written by chat thread, read by client tick
    private volatile boolean outOfManaDetected = false;

    private double aoteStartX = 0.0, aoteStartY = 0.0, aoteStartZ = 0.0;
    private long aoteCastMs = 0L;
    private double centerTargetX = 0.0, centerTargetZ = 0.0;
    private long centerUntilMs = 0L;

    // Positions already mined at the current route waypoint
    private final Set<BlockPos> minedAtCurrentWaypoint = new HashSet<>();

    public int getRouteWaypointIndex() { return routeWaypointIndex; }
    public int getActiveWaypointIdx() { return activeWaypointIdx; }
    public com.macroslop.config.MiningWaypoint getCurrentArrivedWaypoint() { return currentArrivedWaypoint; }
    public int getCurrentArrivedWaypointIdx() { return currentArrivedWaypointIdx; }
    public long getWaypointActionEndMs() { return waypointActionEndMs; }
    public long getLegStartMs() { return legStartMs; }
    public int getTotalRouteFailures() { return totalRouteFailures; }
    public int getTotalRouteRepaths() { return totalRouteRepaths; }
    public int getSchedulerLoopsCompleted() { return schedulerLoopsCompleted; }
    public boolean isOutOfManaDetected() { return outOfManaDetected; }
    public void onOutOfManaChat() { outOfManaDetected = true; }
    public void clearOutOfMana() { outOfManaDetected = false; }
    public Set<BlockPos> getMinedAtCurrentWaypoint() { return minedAtCurrentWaypoint; }

    public void clearCurrentArrivedWaypoint() {
        currentArrivedWaypoint = null;
        currentArrivedWaypointIdx = -1;
    }

    public boolean resumeAfterProximity(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            PathWalker pathWalker,
            MiningMacroController.State prev,
            long now,
            Host host
    ) {
        if (prev == MiningMacroController.State.CENTERING && pendingCenterWaypoint != null) {
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aArea clear — resuming route"));
            beginCentering(pendingCenterWaypoint.x, pendingCenterWaypoint.z, now, host);
            return true;
        }
        if ((prev == MiningMacroController.State.WALKING_ROUTE
                || prev == MiningMacroController.State.AOTE_AIMING || prev == MiningMacroController.State.AOTE_SETTLE
                || prev == MiningMacroController.State.ETHERWARP_AIMING || prev == MiningMacroController.State.ETHERWARP_SETTLE)
                && activeWaypoint != null) {
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aArea clear — resuming route"));
            if (beginTravelToWaypoint(mc, cfg, pathWalker, activeWaypoint, now, host)) {
                return true;
            }
            activeWaypoint = null;
        }
        return false;
    }

    public boolean consumePendingPostRefuelAdvance() {
        if (!pendingPostRefuelAdvance) return false;
        pendingPostRefuelAdvance = false;
        currentArrivedWaypoint = null;
        currentArrivedWaypointIdx = -1;
        activeWaypoint = null;
        activeWaypointIdx = -1;
        return true;
    }

    public void resetOnStart() {
        outOfManaDetected = false;
        activeWaypoint = null;
        activeWaypointIdx = -1;
        currentArrivedWaypoint = null;
        currentArrivedWaypointIdx = -1;
        pendingCenterWaypoint = null;
        pendingCenterWaypointIdx = -1;
        waypointArrivedMs = 0L;
        waypointActionEndMs = 0L;
        long now = System.currentTimeMillis();
        legStartMs = now;
        legFailureCounts.clear();
        totalRouteFailures = 0;
        totalRouteRepaths = 0;
        schedulerLoopsCompleted = 0;
        schedulerRouteStartMs = now;
        pendingPostRefuelAdvance = false;
        routeWaypointIndex = 0;
        aoteHopsThisLeg = 0;
        minedAtCurrentWaypoint.clear();
    }

    public void resetOnStop() {
        outOfManaDetected = false;
        activeWaypoint = null;
        activeWaypointIdx = -1;
        currentArrivedWaypoint = null;
        currentArrivedWaypointIdx = -1;
        pendingCenterWaypoint = null;
        pendingCenterWaypointIdx = -1;
        pendingPostRefuelAdvance = false;
        legFailureCounts.clear();
        minedAtCurrentWaypoint.clear();
    }

    public boolean shouldIgnoreMinedAtCurrentWaypoint(com.macroslop.config.MiningConfig cfg) {
        if (cfg == null || !cfg.useRoute || currentArrivedWaypoint == null) return true;
        com.macroslop.config.WaypointAction a = currentArrivedWaypoint.action;
        return a != com.macroslop.config.WaypointAction.MINE_FOR_SECONDS
                && a != com.macroslop.config.WaypointAction.WAIT_RESPAWN;
    }

    public void handlePathWalkerDone(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            PathWalker pathWalker,
            PathWalker.Status ws,
            boolean wasRoute,
            long now,
            Host host
    ) {
        totalRouteRepaths += pathWalker.getTotalRepaths();
        pathWalker.stop(mc);
        com.macroslop.config.MiningWaypoint arrivedWp = activeWaypoint;
        int arrivedIdx = activeWaypointIdx;
        activeWaypoint = null;
        activeWaypointIdx = -1;

        if (wasRoute && ws == PathWalker.Status.FAILED && arrivedWp != null) {
            totalRouteFailures++;
            int fails = legFailureCounts.merge(arrivedIdx, 1, Integer::sum);
            if (fails < cfg.maxLegFailures) {
                activeWaypoint = arrivedWp;
                activeWaypointIdx = arrivedIdx;
                if (beginTravelToWaypoint(mc, cfg, pathWalker, arrivedWp, now, host)) {
                    return;
                }
            }
            legFailureCounts.remove(arrivedIdx);
            String skipMsg = "§e[Route] Skipped unreachable §f" + arrivedWp.name + " §e(" + fails + " fails)";
            mc.player.sendOverlayMessage(Component.literal(skipMsg));
            mc.player.sendSystemMessage(Component.literal(skipMsg));
            if (!tryMoveToMoreOreOrNextWaypoint(mc, cfg, pathWalker, now, host)) {
                host.setState(MiningMacroController.State.SEARCHING);
                host.setWaitUntilMs(now + 200L);
            }
            return;
        }

        if (wasRoute && arrivedWp != null) {
            if (cfg.centerToBlock) {
                pendingCenterWaypoint = arrivedWp;
                pendingCenterWaypointIdx = arrivedIdx;
                beginCentering(arrivedWp.x, arrivedWp.z, now, host);
            } else {
                onArrivedAtWaypoint(mc, cfg, arrivedWp, arrivedIdx, now, host);
            }
        } else {
            host.setWaitUntilMs(now + MiningContext.randomInt(25, 65));
            host.setState(MiningMacroController.State.SEARCHING);
        }
    }

    public boolean tryMoveToMoreOreOrNextWaypoint(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            PathWalker pathWalker,
            long now,
            Host host
    ) {
        com.macroslop.config.MiningRoute route = cfg.useRoute ? MiningMacroController.getSelectedRoute(cfg) : null;
        if (route != null && !route.waypoints.isEmpty()) {
            if (cfg.routeSchedulerEnabled && schedulerRotationDue(cfg, now)) {
                if (rotateScheduledRoute(mc, cfg, now, host)) return true;
                route = MiningMacroController.getSelectedRoute(cfg);
                if (route != null) routeWaypointIndex = 0;
            }
            if (route != null && !route.waypoints.isEmpty()) {
                int size = route.waypoints.size();
                for (int attempt = 0; attempt < size; attempt++) {
                    if (routeWaypointIndex >= size) {
                        schedulerLoopsCompleted++;
                        if (cfg.routeSchedulerEnabled && schedulerRotationDue(cfg, now)) {
                            if (rotateScheduledRoute(mc, cfg, now, host)) return true;
                            route = MiningMacroController.getSelectedRoute(cfg);
                            if (route == null || route.waypoints == null || route.waypoints.isEmpty()) break;
                            size = route.waypoints.size();
                            routeWaypointIndex = 0;
                        } else if (route.loop) {
                            routeWaypointIndex = 0;
                        } else {
                            host.stopWithReason("Route Finished");
                            return true;
                        }
                    }
                    if (routeWaypointIndex >= size) break;
                    com.macroslop.config.MiningWaypoint wp = route.waypoints.get(routeWaypointIndex);
                    double dist = mc.player.position().distanceTo(new Vec3(wp.x, wp.y, wp.z));
                    if (dist < 2.0 && size > 1) {
                        routeWaypointIndex++;
                        continue;
                    }

                    activeWaypoint = wp;
                    activeWaypointIdx = routeWaypointIndex;
                    aoteHopsThisLeg = 0;
                    legStartMs = now;
                    routeWaypointIndex++;
                    if (beginTravelToWaypoint(mc, cfg, pathWalker, wp, now, host)) {
                        return true;
                    }
                    activeWaypoint = null;
                    activeWaypointIdx = -1;
                }
            }
            minedAtCurrentWaypoint.clear();
            return false;
        }

        if (cfg.localVeinWalk) {
            BlockPos nearbyOre = host.findNearestVeinBlockInRadius(mc, cfg, cfg.localWalkRadius);
            if (nearbyOre != null) {
                BlockPos stand = LocalPathfinder.findStandableNear(mc.level, mc.player.blockPosition(), nearbyOre);
                if (stand != null && pathWalker.startTo(mc, stand, 1)) {
                    host.setState(MiningMacroController.State.WALKING_LOCAL);
                    return true;
                }
            }
        }
        return false;
    }

    public boolean beginTravelToWaypoint(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            PathWalker pathWalker,
            com.macroslop.config.MiningWaypoint wp,
            long now,
            Host host
    ) {
        minedAtCurrentWaypoint.clear();

        Vec3 targetVec = new Vec3(wp.x, wp.y + 1.35, wp.z);
        double dist = mc.player.position().distanceTo(new Vec3(wp.x, wp.y, wp.z));
        int aoteSlot = MiningContext.resolveAoteSlot(mc, cfg);

        if (wp.travelMode == com.macroslop.config.RouteTravelMode.ETHERWARP && aoteSlot >= 0) {
            Vec3 topFace = new Vec3(wp.x, wp.y - 0.08, wp.z);
            if (dist >= 2.2 && dist <= 58.0 && hasClearEtherwarpSight(mc, topFace)) {
                host.setSavedPickaxeSlot(mc.player.getInventory().getSelectedSlot());
                mc.player.getInventory().setSelectedSlot(aoteSlot);
                mc.options.keyShift.setDown(true);
                MiningContext.aimAtPointNatural(mc, topFace, Math.min(0.20f, cfg.rotateDurationSec));
                host.setState(MiningMacroController.State.ETHERWARP_AIMING);
                host.setWaitUntilMs(now + MiningContext.randomInt(110, 170));
                return true;
            }
        }

        boolean allowAote = (wp.travelMode == com.macroslop.config.RouteTravelMode.AOTE && dist >= 7.0)
                || (wp.travelMode == com.macroslop.config.RouteTravelMode.AUTO && dist >= 11.5);

        if (allowAote && aoteSlot >= 0 && aoteHopsThisLeg < 4 && hasClearAoteSight(mc, targetVec)) {
            host.setSavedPickaxeSlot(mc.player.getInventory().getSelectedSlot());
            mc.player.getInventory().setSelectedSlot(aoteSlot);
            MiningContext.aimAtPointNatural(mc, targetVec, Math.min(0.20f, cfg.rotateDurationSec));
            host.setState(MiningMacroController.State.AOTE_AIMING);
            host.setWaitUntilMs(now + MiningContext.randomInt(110, 170));
            return true;
        }

        BlockPos goalPos = BlockPos.containing(wp.x, wp.y, wp.z);
        int walkAoteSlot = (wp.y - mc.player.getY() >= 3.0) ? aoteSlot : -1;
        if (pathWalker.startTo(mc, goalPos, 1, true, walkAoteSlot)
                || pathWalker.startTo(mc, goalPos, 2, true, walkAoteSlot)) {
            host.setState(MiningMacroController.State.WALKING_ROUTE);
            return true;
        }
        return false;
    }

    public void tickAoteStates(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            PathWalker pathWalker,
            MiningMacroController.State state,
            long now,
            Host host
    ) {
        mc.options.keyAttack.setDown(false);
        if (state == MiningMacroController.State.AOTE_AIMING) {
            if (!MacroslopClient.getController().isActive() && now >= host.getWaitUntilMs()) {
                int aoteSlot = MiningContext.resolveAoteSlot(mc, cfg);
                if (aoteSlot >= 0) {
                    if (mc.player.getInventory().getSelectedSlot() != aoteSlot) {
                        mc.player.getInventory().setSelectedSlot(aoteSlot);
                        host.setWaitUntilMs(now + MiningContext.randomInt(80, 130));
                        return;
                    }
                    outOfManaDetected = false;
                    aoteStartX = mc.player.getX();
                    aoteStartY = mc.player.getY();
                    aoteStartZ = mc.player.getZ();
                    aoteCastMs = now;
                    host.setSuppressTpCheckUntilMs(now + 900L);
                    InputController.clickVanillaKey(mc.options.keyUse);
                    aoteHopsThisLeg++;
                }
                host.setState(MiningMacroController.State.AOTE_SETTLE);
                host.setWaitUntilMs(now + MiningContext.randomInt(440, 540));
            }
        } else if (state == MiningMacroController.State.AOTE_SETTLE) {
            boolean noMana = outOfManaDetected;
            double movedDist = Math.hypot(
                    Math.hypot(mc.player.getX() - aoteStartX, mc.player.getZ() - aoteStartZ),
                    mc.player.getY() - aoteStartY);
            boolean landedEarly = (now - aoteCastMs) >= 120L && movedDist >= 2.0;
            if (!noMana && !landedEarly && now < host.getWaitUntilMs()) return;
            restorePickaxeSlot(mc, host.getSavedPickaxeSlot());

            if (noMana || movedDist < 2.0) {
                handleTeleportFailure(mc, pathWalker, now, host);
                return;
            }

            if (activeWaypoint != null) {
                double dist = mc.player.position().distanceTo(new Vec3(activeWaypoint.x, activeWaypoint.y, activeWaypoint.z));
                if (dist > 4.2 && aoteHopsThisLeg < 4) {
                    if (beginTravelToWaypoint(mc, cfg, pathWalker, activeWaypoint, now, host)) {
                        return;
                    }
                }
            }
            finishTeleportArrival(mc, cfg, now, host);
        }
    }

    public void tickEtherwarpStates(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            PathWalker pathWalker,
            MiningMacroController.State state,
            long now,
            Host host
    ) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyShift.setDown(true);
        if (state == MiningMacroController.State.ETHERWARP_AIMING) {
            if (!MacroslopClient.getController().isActive() && now >= host.getWaitUntilMs()) {
                int aoteSlot = MiningContext.resolveAoteSlot(mc, cfg);
                if (aoteSlot >= 0) {
                    if (mc.player.getInventory().getSelectedSlot() != aoteSlot) {
                        mc.player.getInventory().setSelectedSlot(aoteSlot);
                        host.setWaitUntilMs(now + MiningContext.randomInt(80, 130));
                        return;
                    }
                    outOfManaDetected = false;
                    aoteStartX = mc.player.getX();
                    aoteStartY = mc.player.getY();
                    aoteStartZ = mc.player.getZ();
                    aoteCastMs = now;
                    host.setSuppressTpCheckUntilMs(now + 900L);
                    InputController.clickVanillaKey(mc.options.keyUse);
                }
                host.setState(MiningMacroController.State.ETHERWARP_SETTLE);
                host.setWaitUntilMs(now + MiningContext.randomInt(440, 540));
            }
        } else if (state == MiningMacroController.State.ETHERWARP_SETTLE) {
            boolean noMana = outOfManaDetected;
            double movedDist = Math.hypot(
                    Math.hypot(mc.player.getX() - aoteStartX, mc.player.getZ() - aoteStartZ),
                    mc.player.getY() - aoteStartY);
            boolean landedEarly = (now - aoteCastMs) >= 120L && movedDist >= 2.0;
            if (!noMana && !landedEarly && now < host.getWaitUntilMs()) return;
            mc.options.keyShift.setDown(false);
            restorePickaxeSlot(mc, host.getSavedPickaxeSlot());

            if (noMana || movedDist < 2.0) {
                handleTeleportFailure(mc, pathWalker, now, host);
                return;
            }
            finishTeleportArrival(mc, cfg, now, host);
        }
    }

    public void tickCentering(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now, Host host) {
        double dx = centerTargetX - mc.player.getX();
        double dz = centerTargetZ - mc.player.getZ();
        double dist = Math.hypot(dx, dz);
        if (dist <= 0.24 || now >= centerUntilMs) {
            mc.options.keyUp.setDown(false);
            mc.options.keyDown.setDown(false);
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
            mc.options.keyShift.setDown(false);
            if (pendingCenterWaypoint != null) {
                com.macroslop.config.MiningWaypoint arrivedWp = pendingCenterWaypoint;
                int arrivedIdx = pendingCenterWaypointIdx;
                pendingCenterWaypoint = null;
                pendingCenterWaypointIdx = -1;
                onArrivedAtWaypoint(mc, cfg, arrivedWp, arrivedIdx, now, host);
                return;
            }
            host.setState(MiningMacroController.State.SEARCHING);
            host.setWaitUntilMs(now + MiningContext.randomInt(60, 120));
            return;
        }
        double yawRad = Math.toRadians(mc.player.getYRot());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);
        double fwdDot = dx * fwdX + dz * fwdZ;
        double rightDot = dx * rightX + dz * rightZ;

        mc.options.keyShift.setDown(true);
        mc.options.keyUp.setDown(fwdDot > 0.10);
        mc.options.keyDown.setDown(fwdDot < -0.10);
        mc.options.keyRight.setDown(rightDot < -0.10);
        mc.options.keyLeft.setDown(rightDot > 0.10);
    }

    public void quickAddWaypoint(MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || config == null || config.mining == null) return;
        com.macroslop.config.MiningConfig cfg = config.mining;
        com.macroslop.config.MiningRoute route = MiningMacroController.getSelectedRoute(cfg);
        if (route == null) {
            route = new com.macroslop.config.MiningRoute("Route " + (cfg.routes.size() + 1), true);
            cfg.routes.add(route);
            cfg.selectedRouteIndex = cfg.routes.size() - 1;
        }
        double x = Math.floor(mc.player.getX()) + 0.5;
        double y = Math.floor(mc.player.getY());
        double z = Math.floor(mc.player.getZ()) + 0.5;
        com.macroslop.config.RouteTravelMode mode = mc.player.isShiftKeyDown()
                ? com.macroslop.config.RouteTravelMode.ETHERWARP
                : com.macroslop.config.RouteTravelMode.AUTO;
        String name = "Spot " + (route.waypoints.size() + 1);
        route.waypoints.add(new com.macroslop.config.MiningWaypoint(name, x, y, z, mode));
        cfg.useRoute = true;
        config.save();
        mc.player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                "§b[Macroslop] §aAdded %s Waypoint: §f%s (%.1f, %.0f, %.1f)",
                mode.displayName, name, x, y, z)));
    }

    private void beginCentering(double tx, double tz, long now, Host host) {
        centerTargetX = Math.floor(tx) + 0.5;
        centerTargetZ = Math.floor(tz) + 0.5;
        centerUntilMs = now + 650L;
        host.setState(MiningMacroController.State.CENTERING);
    }

    private void restorePickaxeSlot(Minecraft mc, int savedSlot) {
        if (savedSlot >= 0 && savedSlot <= 8) {
            mc.player.getInventory().setSelectedSlot(savedSlot);
        }
    }

    private void handleTeleportFailure(Minecraft mc, PathWalker pathWalker, long now, Host host) {
        outOfManaDetected = false;
        if (activeWaypoint != null) {
            BlockPos goalPos = BlockPos.containing(activeWaypoint.x, activeWaypoint.y, activeWaypoint.z);
            if (pathWalker.startTo(mc, goalPos, 2)) {
                host.setState(MiningMacroController.State.WALKING_ROUTE);
                return;
            }
        }
        activeWaypoint = null;
        activeWaypointIdx = -1;
        host.setState(MiningMacroController.State.SEARCHING);
        host.setWaitUntilMs(now + MiningContext.randomInt(100, 180));
    }

    private void finishTeleportArrival(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now, Host host) {
        com.macroslop.config.MiningWaypoint arrivedWp = activeWaypoint;
        int arrivedIdx = activeWaypointIdx;
        activeWaypoint = null;
        activeWaypointIdx = -1;
        if (arrivedWp != null) {
            if (cfg.centerToBlock) {
                pendingCenterWaypoint = arrivedWp;
                pendingCenterWaypointIdx = arrivedIdx;
                beginCentering(arrivedWp.x, arrivedWp.z, now, host);
            } else {
                onArrivedAtWaypoint(mc, cfg, arrivedWp, arrivedIdx, now, host);
            }
        } else {
            host.setState(MiningMacroController.State.SEARCHING);
            host.setWaitUntilMs(now + MiningContext.randomInt(80, 160));
        }
    }

    private void onArrivedAtWaypoint(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            com.macroslop.config.MiningWaypoint wp,
            int idx,
            long now,
            Host host
    ) {
        if (wp == null) {
            host.setState(MiningMacroController.State.SEARCHING);
            host.setWaitUntilMs(now + MiningContext.randomInt(60, 120));
            return;
        }
        currentArrivedWaypoint = wp;
        currentArrivedWaypointIdx = idx;
        waypointArrivedMs = now;
        legStartMs = now;
        minedAtCurrentWaypoint.clear();
        legFailureCounts.remove(idx);
        mc.options.keyAttack.setDown(false);

        com.macroslop.config.WaypointAction action = wp.action != null
                ? wp.action : com.macroslop.config.WaypointAction.MINE_ALL;
        int secs = Math.max(1, wp.actionSeconds);
        switch (action) {
            case MINE_FOR_SECONDS, WAIT_RESPAWN -> {
                waypointActionEndMs = now + secs * 1000L;
                host.setState(MiningMacroController.State.SEARCHING);
                host.setWaitUntilMs(now + MiningContext.randomInt(35, 85));
            }
            case PAUSE -> {
                waypointActionEndMs = now + secs * 1000L;
                InputController.releaseAllKeys(mc);
                host.setState(MiningMacroController.State.WAYPOINT_PAUSE);
                mc.player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                        "§b[Macroslop] §eWaypoint §f%s §7— pausing %ds", wp.name, secs)));
            }
            case COMMAND -> {
                String cmd = wp.actionCommand != null ? wp.actionCommand.trim() : "";
                if (!cmd.isEmpty()) sendPlayerCommand(mc, cmd);
                waypointActionEndMs = now + secs * 1000L;
                InputController.releaseAllKeys(mc);
                host.setState(MiningMacroController.State.WAYPOINT_PAUSE);
                if (!cmd.isEmpty()) {
                    mc.player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                            "§b[Macroslop] §dWaypoint §f%s §7— ran /%s", wp.name, cmd.replaceFirst("^/+", ""))));
                }
            }
            case INTERACT_REFUEL -> {
                pendingPostRefuelAdvance = true;
                int drillSlot = mc.player.getInventory().getSelectedSlot();
                host.startRefuelSequence(mc, cfg, now, drillSlot, "Waypoint refuel");
            }
            default -> {
                waypointActionEndMs = 0L;
                host.setState(MiningMacroController.State.SEARCHING);
                host.setWaitUntilMs(now + MiningContext.randomInt(35, 85));
            }
        }
    }

    private boolean schedulerRotationDue(com.macroslop.config.MiningConfig cfg, long now) {
        if (cfg == null || !cfg.routeSchedulerEnabled) return false;
        boolean loopRule = cfg.routeRotateLoops > 0;
        boolean timeRule = cfg.routeRotateMinutes > 0;
        if (!loopRule && !timeRule) return true;
        if (loopRule && schedulerLoopsCompleted >= cfg.routeRotateLoops) return true;
        return timeRule && schedulerRouteStartMs > 0
                && (now - schedulerRouteStartMs) >= cfg.routeRotateMinutes * 60_000L;
    }

    private boolean rotateScheduledRoute(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now, Host host) {
        if (cfg == null || !cfg.routeSchedulerEnabled || cfg.routes == null || cfg.routes.isEmpty()) return false;
        List<Integer> candidates = getSchedulerCandidates(cfg);
        if (candidates.isEmpty()) return false;
        int pos = candidates.indexOf(cfg.selectedRouteIndex);
        int nextIdx = candidates.get((pos + 1) % candidates.size());
        cfg.selectedRouteIndex = nextIdx;
        com.macroslop.config.MiningRoute nextRoute = cfg.routes.get(nextIdx);

        routeWaypointIndex = 0;
        activeWaypoint = null;
        activeWaypointIdx = -1;
        currentArrivedWaypoint = null;
        currentArrivedWaypointIdx = -1;
        pendingCenterWaypoint = null;
        pendingCenterWaypointIdx = -1;
        waypointActionEndMs = 0L;
        legFailureCounts.clear();
        schedulerLoopsCompleted = 0;
        schedulerRouteStartMs = now;
        legStartMs = now;

        if (mc != null && mc.player != null) {
            if (cfg.schedulerReturnDropoff && cfg.schedulerDropoffCommand != null
                    && !cfg.schedulerDropoffCommand.isBlank()) {
                sendPlayerCommand(mc, cfg.schedulerDropoffCommand);
            }
            mc.player.sendOverlayMessage(Component.literal(
                    "§b[Macroslop] §dScheduler: §fNow running §a"
                            + (nextRoute != null ? nextRoute.name : ("Route " + (nextIdx + 1)))));
        }

        if (cfg.schedulerAutoRefuelBetweenRoutes && cfg.autoRefuelDrill && mc != null && mc.player != null) {
            pendingPostRefuelAdvance = true;
            int drillSlot = mc.player.getInventory().getSelectedSlot();
            host.startRefuelSequence(mc, cfg, now, drillSlot, "Between-route refuel");
            return true;
        }
        return false;
    }

    private static List<Integer> getSchedulerCandidates(com.macroslop.config.MiningConfig cfg) {
        List<Integer> out = new ArrayList<>();
        if (cfg == null || cfg.routes == null) return out;
        if (cfg.scheduledRouteIndices != null) {
            for (Integer idx : cfg.scheduledRouteIndices) {
                if (idx != null && idx >= 0 && idx < cfg.routes.size() && !out.contains(idx)
                        && cfg.routes.get(idx) != null) {
                    out.add(idx);
                }
            }
        }
        if (out.isEmpty()) {
            for (int i = 0; i < cfg.routes.size(); i++) {
                com.macroslop.config.MiningRoute r = cfg.routes.get(i);
                if (r != null && r.waypoints != null && !r.waypoints.isEmpty()) out.add(i);
            }
        }
        return out;
    }

    private static void sendPlayerCommand(Minecraft mc, String command) {
        if (mc == null || mc.player == null || mc.player.connection == null || command == null) return;
        String cmd = command.trim();
        while (cmd.startsWith("/")) cmd = cmd.substring(1);
        if (!cmd.isEmpty()) {
            mc.player.connection.sendCommand(cmd);
        }
    }

    private static boolean hasClearEtherwarpSight(Minecraft mc, Vec3 targetTop) {
        Vec3 eye = mc.player.getEyePosition();
        BlockHitResult hit = mc.level.clip(new ClipContext(
                eye, targetTop, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        BlockPos bp = BlockPos.containing(targetTop);
        return hit.getBlockPos().equals(bp) && mc.level.getBlockState(bp.above()).isAir()
                && mc.level.getBlockState(bp.above(2)).isAir();
    }

    private static boolean hasClearAoteSight(Minecraft mc, Vec3 targetPoint) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 dir = targetPoint.subtract(eye);
        double dist = dir.length();
        if (dist < 2.0) return false;
        Vec3 checkEnd = eye.add(dir.normalize().scale(Math.min(dist, 7.5)));
        BlockHitResult hit = mc.level.clip(new ClipContext(
                eye, checkEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(eye) >= Math.min(dist - 1.0, 5.0);
    }
}
