package com.macroslop.render;

import com.macroslop.MacroslopConfig;
import com.macroslop.MiningMacroController;
import com.macroslop.ModernUi;
import com.macroslop.PathWalker;
import com.macroslop.RoundedRectRenderer;
import com.macroslop.tasks.mining.MiningContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Renders 3D mining gizmos (active/lookahead blocks, chests, Divan treasure, route waypoints, A* path)
 * and 2D mining HUD elements (status badge, Route Runtime HUD card, and Debug Telemetry overlay).
 */
public final class MiningHudRenderer {
    public record Snapshot(
            boolean running,
            MiningMacroController.State state,
            BlockPos currentTarget,
            BlockPos nextTarget,
            BlockPos chestPos,
            BlockPos divanTreasureTarget,
            BlockPos powderFocusBlock,
            Vec3 chestParticlePos,
            long chestParticleMs,
            PathWalker pathWalker,
            int blocksMined,
            double blocksPerHour,
            boolean abilityReady,
            int abilitySecondsLeft,
            int activeWaypointIdx,
            int currentArrivedWaypointIdx,
            int routeWaypointIndex,
            long legStartMs,
            int totalRouteRepaths,
            int totalRouteFailures,
            int schedulerLoopsCompleted,
            double lastWallDistDebug,
            double[] lastDensityCardinals,
            int chestsOpened,
            int treasuresFound
    ) {}

    public void emitGizmos(MacroslopConfig config, Snapshot s) {
        if (config == null || config.mining == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return;

        if (s.running && config.mining.highlightTarget) {
            emitTargetGizmos(mc, config.mining, s);
        }
        if (s.running && config.mining.showPathPreview) {
            s.pathWalker.emitPathGizmos(ModernUi.primary());
        }
        if (config.mining.showPathPreview && config.mining.useRoute) {
            emitRouteGizmos(config.mining);
        }
    }

    private void emitTargetGizmos(Minecraft mc, com.macroslop.config.MiningConfig cfg, Snapshot s) {
        if (s.currentTarget != null) {
            boolean isTi = MiningMacroController.isTitanium(mc.level.getBlockState(s.currentTarget));
            int baseColor = isTi ? ModernUi.AMBER : ModernUi.secondary();
            Gizmos.cuboid(s.currentTarget, 0.004f, GizmoStyle.strokeAndFill(
                    ModernUi.withAlpha(baseColor, 240), 2.0f, ModernUi.withAlpha(baseColor, 55)));
        }
        if (s.nextTarget != null && !s.nextTarget.equals(s.currentTarget)) {
            Gizmos.cuboid(s.nextTarget, 0.003f, GizmoStyle.strokeAndFill(
                    ModernUi.withAlpha(ModernUi.primary(), 170), 1.4f, ModernUi.withAlpha(ModernUi.primary(), 26)));
        }
        if (s.chestPos != null) {
            Gizmos.cuboid(s.chestPos, 0.005f, GizmoStyle.strokeAndFill(
                    ModernUi.withAlpha(ModernUi.AMBER, 245), 2.0f, ModernUi.withAlpha(ModernUi.AMBER, 60)));
        }
        if (s.divanTreasureTarget != null && cfg.divanShowTreasureBox) {
            Gizmos.cuboid(s.divanTreasureTarget, 0.006f, GizmoStyle.strokeAndFill(
                    ModernUi.withAlpha(0xFFFFD700, 255), 2.4f, ModernUi.withAlpha(0xFFFFD700, 75)));
        }
        if (cfg.debugOverlay) {
            if (s.powderFocusBlock != null) {
                Gizmos.cuboid(s.powderFocusBlock, 0.006f, GizmoStyle.strokeAndFill(
                        ModernUi.withAlpha(0xFF38BDF8, 255), 2.2f, ModernUi.withAlpha(0xFF38BDF8, 60)));
            }
            if (s.chestParticlePos != null && (System.currentTimeMillis() - s.chestParticleMs) < 1300L) {
                Vec3 cp = s.chestParticlePos;
                Gizmos.cuboid(new AABB(cp.x - 0.14, cp.y - 0.14, cp.z - 0.14, cp.x + 0.14, cp.y + 0.14, cp.z + 0.14),
                        GizmoStyle.strokeAndFill(ModernUi.withAlpha(0xFF4CC38A, 255), 2.5f, ModernUi.withAlpha(0xFF4CC38A, 120)));
            }
            s.pathWalker.emitPathGizmos(ModernUi.primary());
        }
    }

    private void emitRouteGizmos(com.macroslop.config.MiningConfig cfg) {
        com.macroslop.config.MiningRoute route = MiningContext.getSelectedRoute(cfg);
        if (route == null || route.waypoints.isEmpty()) return;
        int wpColor = ModernUi.primary();
        int lineColor = ModernUi.withAlpha(ModernUi.primary(), 170);
        GizmoStyle wpStyle = GizmoStyle.strokeAndFill(
                ModernUi.withAlpha(wpColor, 220), 1.8f, ModernUi.withAlpha(wpColor, 42));

        for (int i = 0; i < route.waypoints.size(); i++) {
            com.macroslop.config.MiningWaypoint wp = route.waypoints.get(i);
            BlockPos bp = BlockPos.containing(wp.x, wp.y, wp.z);
            Gizmos.cuboid(bp.below(), 0.01f, wpStyle).setAlwaysOnTop();
            if (i + 1 < route.waypoints.size()) {
                com.macroslop.config.MiningWaypoint next = route.waypoints.get(i + 1);
                Gizmos.line(new Vec3(wp.x, wp.y + 0.35, wp.z), new Vec3(next.x, next.y + 0.35, next.z), lineColor, 1.5f);
            } else if (route.loop && route.waypoints.size() > 1) {
                com.macroslop.config.MiningWaypoint first = route.waypoints.get(0);
                Gizmos.line(new Vec3(wp.x, wp.y + 0.35, wp.z), new Vec3(first.x, first.y + 0.35, first.z),
                        ModernUi.withAlpha(ModernUi.AMBER, 140), 1.5f);
            }
        }
    }

    public void renderHud(GuiGraphicsExtractor graphics, MacroslopConfig config, Minecraft mc, Snapshot s) {
        String abTag = config.mining.autoAbility
                ? (s.abilityReady ? "  •  Ability: READY" : ("  •  Ability: " + s.abilitySecondsLeft + "s"))
                : "";
        String text = String.format(Locale.ROOT, "⛏ Mining: %s  •  %d mined (%.0f/h)%s",
                s.state.label, s.blocksMined, s.blocksPerHour, abTag);

        int accent = (s.state == MiningMacroController.State.ABILITY_ROTATING
                || s.state == MiningMacroController.State.ABILITY_FIRING
                || s.state == MiningMacroController.State.AOTE_AIMING
                || s.state == MiningMacroController.State.AOTE_SETTLE)
                ? ModernUi.AMBER : ModernUi.secondary();
        ModernUi.drawStatusBadge(graphics, mc.font, config, text, accent, ModernUi.nextStatusSlot());

        com.macroslop.config.MiningConfig cfg = config.mining;
        if (cfg != null && cfg.showRouteHud && cfg.useRoute) {
            renderRouteCard(graphics, mc, cfg, s);
        }
        if (cfg != null && cfg.debugOverlay) {
            renderDebugOverlay(graphics, mc, s);
        }
    }

    private void renderRouteCard(GuiGraphicsExtractor graphics, Minecraft mc, com.macroslop.config.MiningConfig cfg, Snapshot s) {
        com.macroslop.config.MiningRoute route = MiningContext.getSelectedRoute(cfg);
        if (route == null || route.waypoints == null || route.waypoints.isEmpty()) return;

        int n = route.waypoints.size();
        int curIdx = (s.activeWaypointIdx >= 0 && s.activeWaypointIdx < n) ? s.activeWaypointIdx
                : (s.currentArrivedWaypointIdx >= 0 && s.currentArrivedWaypointIdx < n) ? s.currentArrivedWaypointIdx
                : Math.max(0, Math.min(n - 1, s.routeWaypointIndex % n));

        com.macroslop.config.MiningWaypoint curWp = route.waypoints.get(curIdx);
        String curName = waypointLabel(curWp, curIdx);
        int nextIdx = curIdx + 1;
        String nextName;
        if (nextIdx < n) {
            nextName = waypointLabel(route.waypoints.get(nextIdx), nextIdx);
        } else if (route.loop) {
            nextName = waypointLabel(route.waypoints.get(0), 0);
            nextIdx = 0;
        } else {
            nextName = "Finish";
            nextIdx = -1;
        }

        double remaining = computeRemainingRouteDist(mc, route, curIdx, nextIdx, curWp, s.pathWalker);
        int legsLeft = nextIdx < 0 ? 0 : (route.loop ? n - 1 : Math.max(0, n - 1 - curIdx));
        double etaSec = remaining / 5.2 + legsLeft * 0.35;
        long legMs = s.legStartMs > 0L ? Math.max(0L, System.currentTimeMillis() - s.legStartMs) : 0L;
        String schedTag = cfg.routeSchedulerEnabled
                ? String.format(Locale.ROOT, "  •  Sched %d/%d", s.schedulerLoopsCompleted, Math.max(1, cfg.routeRotateLoops))
                : "";
        String l1 = String.format(Locale.ROOT, "Route: %s  •  Node %d/%d: %s → %s", route.name, curIdx + 1, n, curName, nextName);
        String l2 = String.format(Locale.ROOT, "Leg %.1fs  •  ETA %.0fs  •  Repaths %d  •  Failures %d%s",
                legMs / 1000.0, etaSec, s.totalRouteRepaths + s.pathWalker.getTotalRepaths(), s.totalRouteFailures, schedTag);

        int cardW = Math.max(ModernUi.widthMono(mc.font, l1), ModernUi.widthMono(mc.font, l2)) + 16;
        int cardH = 30;
        int cx = Math.max(8, mc.getWindow().getGuiScaledWidth() - cardW - 8);
        int cy = Math.max(8, mc.getWindow().getGuiScaledHeight() - cardH - 8);
        RoundedRectRenderer.card(graphics, cx, cy, cardW, cardH, 6.0f, ModernUi.withAlpha(ModernUi.shellBg(), 224), ModernUi.border());
        ModernUi.drawMono(graphics, mc.font, l1, cx + 8, cy + 5, ModernUi.textPrimary());
        ModernUi.drawMono(graphics, mc.font, l2, cx + 8, cy + 17, ModernUi.secondary());
    }

    private void renderDebugOverlay(GuiGraphicsExtractor graphics, Minecraft mc, Snapshot s) {
        int sh = mc.getWindow().getGuiScaledHeight();
        String focusStr = s.powderFocusBlock != null
                ? String.format(Locale.ROOT, "%d,%d,%d", s.powderFocusBlock.getX(), s.powderFocusBlock.getY(), s.powderFocusBlock.getZ())
                : "Sweep";
        String l1 = String.format(Locale.ROOT, "[DBG] %s  |  Wall: %.1fm  |  Focus: %s  |  AutoStep: %s",
                s.state.label, s.lastWallDistDebug, focusStr, PathWalker.hasAutoStep(mc) ? "ON" : "OFF");
        String l2 = String.format(Locale.ROOT, "Density S:%.0f  W:%.0f  N:%.0f  E:%.0f  |  Chests: %d  |  Treasures: %d",
                s.lastDensityCardinals[0], s.lastDensityCardinals[1], s.lastDensityCardinals[2], s.lastDensityCardinals[3],
                s.chestsOpened, s.treasuresFound);
        int w = Math.max(ModernUi.widthMono(mc.font, l1), ModernUi.widthMono(mc.font, l2)) + 16;
        int h = 30;
        int x = 8, y = sh - h - 8;
        RoundedRectRenderer.card(graphics, x, y, w, h, 5.0f, ModernUi.withAlpha(ModernUi.shellBg(), 220), ModernUi.border());
        ModernUi.drawMono(graphics, mc.font, l1, x + 8, y + 5, ModernUi.textPrimary());
        ModernUi.drawMono(graphics, mc.font, l2, x + 8, y + 17, ModernUi.secondary());
    }

    private static String waypointLabel(com.macroslop.config.MiningWaypoint wp, int idx) {
        return (wp != null && wp.name != null && !wp.name.isBlank()) ? wp.name : ("Spot " + (idx + 1));
    }

    private static double computeRemainingRouteDist(Minecraft mc, com.macroslop.config.MiningRoute route, int curIdx,
                                                    int nextIdx, com.macroslop.config.MiningWaypoint curWp, PathWalker walker) {
        double remaining = 0.0;
        if (curWp != null) {
            remaining += walker.isWalking()
                    ? walker.getRemainingDistance(mc.player.position())
                    : mc.player.position().distanceTo(new Vec3(curWp.x, curWp.y, curWp.z));
        }
        int n = route.waypoints.size();
        int legsLeft = nextIdx < 0 ? 0 : (route.loop ? n - 1 : Math.max(0, n - 1 - curIdx));
        for (int k = 1; k <= legsLeft; k++) {
            int a = (curIdx + k) % n;
            int b = (curIdx + k + 1) % n;
            if (!route.loop && curIdx + k + 1 >= n) break;
            com.macroslop.config.MiningWaypoint aw = route.waypoints.get(a);
            com.macroslop.config.MiningWaypoint bw = route.waypoints.get(b);
            if (aw != null && bw != null) {
                remaining += Math.sqrt(Math.pow(bw.x - aw.x, 2.0) + Math.pow(bw.y - aw.y, 2.0) + Math.pow(bw.z - aw.z, 2.0));
            }
        }
        return remaining;
    }
}
