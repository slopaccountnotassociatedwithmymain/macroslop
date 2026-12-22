package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Validates every leg of a {@link com.macroslop.config.MiningRoute} before running:
 * checks reachability with {@link LocalPathfinder}, estimates path length & ETA, and flags
 * hazards (lava, fire, magma, cactus, or >3-block drops).
 */
public final class RouteValidator {
    public record LegReport(
            int fromIdx,
            int toIdx,
            boolean reachable,
            double lengthBlocks,
            double etaSec,
            boolean hasHazards,
            String warning
    ) {}

    public record RouteReport(
            List<LegReport> legs,
            double totalLength,
            double totalEtaSec,
            int unreachableCount,
            int hazardCount
    ) {
        public static RouteReport empty() {
            return new RouteReport(Collections.emptyList(), 0.0, 0.0, 0, 0);
        }

        public LegReport reportForDestination(int wpIdx) {
            for (LegReport leg : legs) {
                if (leg.toIdx == wpIdx) return leg;
            }
            return null;
        }
    }

    private RouteValidator() {}

    public static RouteReport validate(Minecraft mc, com.macroslop.config.MiningRoute route, com.macroslop.config.MiningConfig cfg) {
        if (mc == null || mc.level == null || route == null || route.waypoints == null || route.waypoints.size() < 2) {
            return RouteReport.empty();
        }
        int n = route.waypoints.size();
        int maxJump = com.macroslop.nav.WorldPredicates.computeSafeMaxJump(mc);
        boolean autoStep = PathWalker.hasAutoStep(mc);
        int aoteSlot = MiningMacroController.resolveAoteSlot(mc, cfg);
        boolean hasAote = aoteSlot >= 0;

        List<LegReport> legs = new ArrayList<>();
        double totalLen = 0.0;
        double totalEta = 0.0;
        int unreachable = 0;
        int hazards = 0;

        int legCount = route.loop ? n : (n - 1);
        for (int i = 0; i < legCount; i++) {
            int fromIdx = i;
            int toIdx = (i + 1) % n;
            com.macroslop.config.MiningWaypoint fromWp = route.waypoints.get(fromIdx);
            com.macroslop.config.MiningWaypoint toWp = route.waypoints.get(toIdx);

            double dx = toWp.x - fromWp.x;
            double dy = toWp.y - fromWp.y;
            double dz = toWp.z - fromWp.z;
            double directDist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            boolean reachable;
            double length;
            double eta;
            boolean hasHaz = false;

            if (toWp.travelMode == com.macroslop.config.RouteTravelMode.ETHERWARP && hasAote && directDist <= 58.0) {
                reachable = true;
                length = directDist;
                eta = 1.2;
            } else if (toWp.travelMode == com.macroslop.config.RouteTravelMode.AOTE && hasAote && directDist <= 32.0) {
                reachable = true;
                length = directDist;
                eta = 1.6;
            } else {
                BlockPos fromPos = BlockPos.containing(fromWp.x, fromWp.y, fromWp.z);
                BlockPos toPos = BlockPos.containing(toWp.x, toWp.y, toWp.z);
                PathPlan plan = LocalPathfinder.plan(mc.level, fromPos, toPos, maxJump, 2, true, autoStep, hasAote);
                reachable = !plan.isEmpty() && (plan.complete() || plan.last().pos().distSqr(toPos) <= 9.0);
                List<PathNode> raw = plan.rawNodes();
                length = raw.size() >= 2 ? (raw.size() - 1) : directDist;
                length = Math.max(directDist, length);

                int stepOrJump = 0;
                for (int k = 1; k < raw.size(); k++) {
                    PathNode prev = raw.get(k - 1);
                    PathNode cur = raw.get(k);
                    PathMove mv = cur.move();
                    if (mv == PathMove.STEP_UP || mv == PathMove.JUMP || mv == PathMove.GAP_JUMP) {
                        stepOrJump++;
                    }
                    if (mv == PathMove.DROP && (prev.pos().getY() - cur.pos().getY()) > 3) {
                        hasHaz = true;
                    }
                    if (!hasHaz && hasNearbyHazard(mc.level, cur.pos())) {
                        hasHaz = true;
                    }
                }
                eta = Math.max(0.4, length / 5.2 + stepOrJump * 0.30);
            }

            String warning = !reachable ? "UNREACHABLE" : (hasHaz ? "HAZARD" : "");
            if (!reachable) unreachable++;
            if (hasHaz) hazards++;
            totalLen += length;
            totalEta += eta;

            legs.add(new LegReport(fromIdx, toIdx, reachable, length, eta, hasHaz, warning));
        }

        return new RouteReport(legs, totalLen, totalEta, unreachable, hazards);
    }

    private static boolean hasNearbyHazard(ClientLevel level, BlockPos feet) {
        return com.macroslop.nav.WorldPredicates.hasNearbyHazard(level, feet, false);
    }
}
