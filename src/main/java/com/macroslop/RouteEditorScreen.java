package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Collections;
import java.util.Locale;

/**
 * SBO-style Custom Mining Route Editor:
 * Rename route, toggle Loop, capture current position as a waypoint, set per-waypoint Walk/AOTE/Auto mode,
 * per-waypoint action (Mine All / Mine Ns / Wait Respawn / Refuel / Pause / Command) with duration and command,
 * live RouteValidator badges/ETA, and reorder.
 */
public class RouteEditorScreen extends Screen {
    private static final int PAGE_SIZE = 3;
    private static final int ROW_H = 54;

    private final Screen parent;
    private final MacroslopConfig config;
    private final com.macroslop.config.MiningRoute route;
    private int page = 0;

    private int shellX, shellY, shellW, shellH;
    private int left, panelWidth, listTop;
    private RouteValidator.RouteReport report = RouteValidator.RouteReport.empty();

    public RouteEditorScreen(Screen parent, com.macroslop.config.MiningRoute route) {
        super(Component.literal("Edit Mining Route"));
        this.parent = parent;
        this.config = MacroslopClient.getConfig();
        this.route = route;
    }

    private int totalPages() {
        return Math.max(1, (route.waypoints.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private void refreshReport() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && config != null && config.mining != null) {
            report = RouteValidator.validate(mc, route, config.mining);
        } else {
            report = RouteValidator.RouteReport.empty();
        }
    }

    @Override
    protected void init() {
        route.normalize(1);
        page = Mth.clamp(page, 0, totalPages() - 1);
        refreshReport();

        panelWidth = config.uiSize.panelWidth(this.width);
        shellW = panelWidth + 24;
        shellH = Math.max(300, Math.min(372, this.height - 20));
        shellX = (this.width - shellW) / 2;
        shellY = (this.height - shellH) / 2;
        left = shellX + 12;

        // Back `<` and Close `×`
        this.addRenderableWidget(ModernUi.button(shellX + 10, shellY + 9, 20, 20, "<", ModernUi.Style.GHOST, this::onClose));
        this.addRenderableWidget(ModernUi.button(shellX + shellW - 28, shellY + 9, 20, 20, "×", ModernUi.Style.GHOST, this::onClose));

        // Row 1: Route Name + Loop toggle + Add Current Pos
        int topY = shellY + 44;
        int loopW = 78;
        int addW = 132;
        int nameW = panelWidth - loopW - addW - 10;

        EditBox nameBox = ModernUi.editBox(this.font, left, topY, nameW, 20, "Route Name", false);
        nameBox.setMaxLength(28);
        nameBox.setValue(route.name);
        nameBox.setResponder(v -> {
            route.name = v.isBlank() ? "Route" : v.trim();
        });
        this.addRenderableWidget(nameBox);

        this.addRenderableWidget(ModernUi.button(
                left + nameW + 5, topY, loopW, 20,
                "Loop: " + (route.loop ? "ON" : "OFF"),
                route.loop ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                btn -> {
                    route.loop = !route.loop;
                    btn.setLabel("Loop: " + (route.loop ? "ON" : "OFF"));
                    btn.setStyle(route.loop ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                    config.save();
                    refreshReport();
                }));

        this.addRenderableWidget(ModernUi.button(
                left + nameW + loopW + 10, topY, addW, 20,
                "+ Add Current Pos", ModernUi.Style.SUCCESS,
                () -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null) {
                        double x = Math.floor(mc.player.getX()) + 0.5;
                        double y = Math.floor(mc.player.getY());
                        double z = Math.floor(mc.player.getZ()) + 0.5;
                        String wpName = "Spot " + (route.waypoints.size() + 1);
                        RouteValidator.RouteReport old = report;
                        route.waypoints.add(new com.macroslop.config.MiningWaypoint(
                                wpName, x, y, z, com.macroslop.config.RouteTravelMode.AUTO));
                        config.save();
                        report = old;
                        page = totalPages() - 1;
                        this.rebuildWidgets();
                    }
                }));

        // Waypoint rows
        listTop = topY + 28;
        int startIdx = page * PAGE_SIZE;
        int endIdx = Math.min(route.waypoints.size(), startIdx + PAGE_SIZE);
        int modeW = 70, moveW = 18, delW = 18, gap = 3;
        int actionW = 84, durW = 42;

        for (int i = startIdx; i < endIdx; i++) {
            final int idx = i;
            com.macroslop.config.MiningWaypoint wp = route.waypoints.get(i);
            int rowY = listTop + (i - startIdx) * ROW_H;
            int line2Y = rowY + 24;

            int delX = left + panelWidth - delW;
            int downX = delX - gap - moveW;
            int upX = downX - gap - moveW;
            int modeX = upX - gap - modeW;

            String shortMode = switch (wp.travelMode) {
                case AUTO -> "Auto";
                case WALK -> "Walk";
                case AOTE -> "AOTE";
                case ETHERWARP -> "Warp";
            };
            this.addRenderableWidget(ModernUi.button(
                    modeX, rowY, modeW, 20, "Mode: " + shortMode,
                    (wp.travelMode == com.macroslop.config.RouteTravelMode.AOTE
                            || wp.travelMode == com.macroslop.config.RouteTravelMode.ETHERWARP)
                            ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                    btn -> {
                        wp.travelMode = wp.travelMode.next();
                        config.save();
                        this.rebuildWidgets();
                    }));

            ModernUi.ModernButton upBtn = ModernUi.button(upX, rowY, moveW, 20, "↑", ModernUi.Style.DEFAULT, () -> {
                if (idx > 0) {
                    Collections.swap(route.waypoints, idx, idx - 1);
                    config.save();
                    this.rebuildWidgets();
                }
            });
            upBtn.active = idx > 0;
            this.addRenderableWidget(upBtn);

            ModernUi.ModernButton downBtn = ModernUi.button(downX, rowY, moveW, 20, "↓", ModernUi.Style.DEFAULT, () -> {
                if (idx < route.waypoints.size() - 1) {
                    Collections.swap(route.waypoints, idx, idx + 1);
                    config.save();
                    this.rebuildWidgets();
                }
            });
            downBtn.active = idx < route.waypoints.size() - 1;
            this.addRenderableWidget(downBtn);

            this.addRenderableWidget(ModernUi.button(delX, rowY, delW, 20, "×", ModernUi.Style.DANGER, () -> {
                route.waypoints.remove(idx);
                config.save();
                this.rebuildWidgets();
            }));

            // Line 2: Action cycle + duration field + command box (or hint)
            String actionLabel = wp.action != null ? wp.action.displayName : "Mine All";
            ModernUi.Style actionStyle = switch (wp.action != null ? wp.action : com.macroslop.config.WaypointAction.MINE_ALL) {
                case MINE_FOR_SECONDS -> ModernUi.Style.PRIMARY;
                case WAIT_RESPAWN -> ModernUi.Style.DEFAULT;
                case INTERACT_REFUEL -> ModernUi.Style.SUCCESS;
                case PAUSE -> ModernUi.Style.DEFAULT;
                case COMMAND -> ModernUi.Style.DANGER;
                case MINE_ALL -> ModernUi.Style.DEFAULT;
            };
            this.addRenderableWidget(ModernUi.button(
                    left, line2Y, actionW, 20, "Act: " + actionLabel, actionStyle,
                    btn -> {
                        wp.action = (wp.action != null ? wp.action : com.macroslop.config.WaypointAction.MINE_ALL).next();
                        config.save();
                        this.rebuildWidgets();
                    }));

            EditBox durBox = ModernUi.editBox(this.font, left + actionW + 4, line2Y, durW, 20, "Sec", false);
            durBox.setMaxLength(3);
            durBox.setValue(String.valueOf(wp.actionSeconds));
            durBox.setResponder(v -> {
                String digits = v == null ? "" : v.replaceAll("[^0-9]", "");
                int val = digits.isEmpty() ? 1 : Integer.parseInt(digits);
                wp.actionSeconds = Mth.clamp(val, 1, 600);
            });
            this.addRenderableWidget(durBox);

            if (wp.action == com.macroslop.config.WaypointAction.COMMAND) {
                int cmdX = left + actionW + 4 + durW + 4;
                int cmdW = Math.max(60, panelWidth - (actionW + 4 + durW + 4));
                EditBox cmdBox = ModernUi.editBox(this.font, cmdX, line2Y, cmdW, 20, "Command (no slash needed)", false);
                cmdBox.setMaxLength(160);
                cmdBox.setValue(wp.actionCommand == null ? "" : wp.actionCommand);
                cmdBox.setResponder(v -> wp.actionCommand = v == null ? "" : v);
                this.addRenderableWidget(cmdBox);
            }
        }

        // Bottom bar: pagination + validate + Import/Copy JSON & ColeWeight + Save & Back
        int bottomY = shellY + shellH - 28;
        ModernUi.ModernButton prevBtn = ModernUi.button(left, bottomY, 30, 20, "<", ModernUi.Style.DEFAULT, () -> {
            page = Math.max(0, page - 1);
            this.rebuildWidgets();
        });
        prevBtn.active = page > 0;
        this.addRenderableWidget(prevBtn);

        ModernUi.ModernButton nextBtn = ModernUi.button(left + 34, bottomY, 30, 20, ">", ModernUi.Style.DEFAULT, () -> {
            page = Math.min(totalPages() - 1, page + 1);
            this.rebuildWidgets();
        });
        nextBtn.active = page < totalPages() - 1;
        this.addRenderableWidget(nextBtn);

        this.addRenderableWidget(ModernUi.button(
                left + 68, bottomY, 54, 20, "Validate", ModernUi.Style.PRIMARY, btn -> {
                    refreshReport();
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.player != null) {
                        if (report.unreachableCount() > 0 || report.hazardCount() > 0) {
                            mc.player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                                    "§e[Route Validator] §f%s: §c%d unreachable§f, §6%d hazards§f (%.0fm, ~%.0fs)",
                                    route.name, report.unreachableCount(), report.hazardCount(),
                                    report.totalLength(), report.totalEtaSec())));
                        } else {
                            mc.player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                                    "§a[Route Validator] §f%s: OK (%.0fm, ~%.0fs)",
                                    route.name, report.totalLength(), report.totalEtaSec())));
                        }
                    }
                    this.rebuildWidgets();
                }));

        this.addRenderableWidget(ModernUi.button(
                left + 126, bottomY, 64, 20, "Import", ModernUi.Style.DEFAULT, btn -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        com.macroslop.config.MiningRoute imported = RouteSerializer.importRouteFromJson(mc.keyboardHandler.getClipboard());
                        if (imported != null && !imported.waypoints.isEmpty()) {
                            route.waypoints.clear();
                            route.waypoints.addAll(imported.waypoints);
                            config.save();
                            page = 0;
                            this.rebuildWidgets();
                        } else {
                            btn.setLabel("Invalid");
                        }
                    }
                }));

        this.addRenderableWidget(ModernUi.button(
                left + 194, bottomY, 62, 20, "Copy", ModernUi.Style.DEFAULT, btn -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.keyboardHandler.setClipboard(RouteSerializer.exportRouteJson(route));
                        btn.setLabel("Copied!");
                    }
                }));

        this.addRenderableWidget(ModernUi.button(
                left + 260, bottomY, 54, 20, "Copy CW", ModernUi.Style.DEFAULT, btn -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.keyboardHandler.setClipboard(RouteSerializer.exportColeWeightJson(route));
                        btn.setLabel("Copied!");
                    }
                }));

        this.addRenderableWidget(ModernUi.button(
                left + panelWidth - 80, bottomY, 80, 20, "Save & Back", ModernUi.Style.PRIMARY, this::onClose));
    }

    private static String actionHint(com.macroslop.config.MiningWaypoint wp) {
        if (wp == null || wp.action == null) return "Mine all blocks within reach";
        return switch (wp.action) {
            case MINE_ALL -> "Mine all blocks within reach, then advance";
            case MINE_FOR_SECONDS -> "Mine continuously for " + wp.actionSeconds + "s then advance";
            case WAIT_RESPAWN -> "Wait up to " + wp.actionSeconds + "s for blocks to respawn";
            case INTERACT_REFUEL -> "Run Abiphone drill refuel, then advance";
            case PAUSE -> "Pause " + wp.actionSeconds + "s then advance";
            case COMMAND -> "Run command, wait " + wp.actionSeconds + "s then advance";
        };
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        String pill = String.format(Locale.ROOT, "ETA ~%.0fs  •  %d unreach  •  %d hazard",
                report.totalEtaSec(), report.unreachableCount(), report.hazardCount());
        String subtitle = route.name + "  (" + (page + 1) + "/" + totalPages() + ")  •  "
                + route.waypoints.size() + " spots  •  "
                + String.format(Locale.ROOT, "%.0fm", report.totalLength());
        ModernUi.drawSubShell(g, this.font, this.width, this.height,
                shellX, shellY, shellW, shellH,
                "Route Editor", subtitle,
                pill, ModernUi.primary());

        int startIdx = page * PAGE_SIZE;
        int endIdx = Math.min(route.waypoints.size(), startIdx + PAGE_SIZE);
        int infoW = panelWidth - 136;

        // Row backgrounds are drawn before widgets so buttons/edit boxes stay on top.
        for (int i = startIdx; i < endIdx; i++) {
            int rowY = listTop + (i - startIdx) * ROW_H;
            ModernUi.drawRoundedBox(g, left, rowY, panelWidth, 50, ModernUi.cardBg(), ModernUi.border());
        }

        super.extractRenderState(g, mouseX, mouseY, delta);

        if (route.waypoints.isEmpty()) {
            ModernUi.drawText(g, this.font, "No waypoints yet. Stand at a vein and click '+ Add Current Pos'.",
                    left + 4, listTop + 8, ModernUi.textMuted());
        } else {
            for (int i = startIdx; i < endIdx; i++) {
                com.macroslop.config.MiningWaypoint wp = route.waypoints.get(i);
                int rowY = listTop + (i - startIdx) * ROW_H;
                int line2Y = rowY + 24;

                RouteValidator.LegReport leg = report.reportForDestination(i);
                String badge = "";
                int badgeColor = ModernUi.success();
                if (leg != null) {
                    if (!leg.reachable()) {
                        badge = "UNREACHABLE";
                        badgeColor = ModernUi.danger();
                    } else if (leg.hasHazards()) {
                        badge = String.format(Locale.ROOT, "HAZARD %.0fs", leg.etaSec());
                        badgeColor = ModernUi.AMBER;
                    } else {
                        badge = String.format(Locale.ROOT, "OK %.0fs", leg.etaSec());
                        badgeColor = ModernUi.success();
                    }
                }
                int badgeTextW = badge.isEmpty() ? 0 : ModernUi.widthMono(this.font, badge);
                int badgeW = badge.isEmpty() ? 0 : badgeTextW + 10;
                int maxW = Math.max(40, infoW - badgeW - (badge.isEmpty() ? 0 : 8) - 8);
                String line = String.format(Locale.ROOT, "%d. %s  •  %.0f, %.0f, %.0f",
                        i + 1, wp.name, wp.x, wp.y, wp.z);
                if (this.font.width(line) > maxW) {
                    line = this.font.plainSubstrByWidth(line, maxW - 6) + "…";
                }
                ModernUi.drawText(g, this.font, line, left + 8, rowY + 6, ModernUi.textPrimary());
                if (!badge.isEmpty()) {
                    int bx = left + infoW - badgeW;
                    ModernUi.drawRoundedBox(g, bx, rowY + 3, badgeW, 15, ModernUi.mixColor(ModernUi.cardBg(), badgeColor, 0.16f), ModernUi.mixColor(ModernUi.border(), badgeColor, 0.55f));
                    ModernUi.drawMono(g, this.font, badge, bx + 5, rowY + 7, badgeColor);
                }

                if (wp.action != com.macroslop.config.WaypointAction.COMMAND) {
                    String hint = actionHint(wp);
                    int hintX = left + 84 + 4 + 42 + 6;
                    int hintMax = Math.max(40, panelWidth - (hintX - left) - 6);
                    if (this.font.width(hint) > hintMax) {
                        hint = this.font.plainSubstrByWidth(hint, hintMax - 6) + "…";
                    }
                    ModernUi.drawText(g, this.font, hint, hintX, line2Y + 6, ModernUi.textMuted());
                }
            }
        }
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) this.minecraft.gui.setScreen(this.parent);
    }
}
