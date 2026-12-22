package com.macroslop;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Polls Scoreboard & Tablist once per second for active Commissions, Heat, and Cold,
 * and renders a draggable, scalable Session Stats & Coords HUD widget.
 */
public class SessionRatesHud {
    private static final Pattern HEAT_PATTERN = Pattern.compile("(?i)Heat:\\s*(\\d+)");
    private static final Pattern COLD_PATTERN = Pattern.compile("(?i)Cold:\\s*-?(\\d+)");

    private long lastPollMs = 0L;
    private final List<String> activeCommissions = new ArrayList<>();
    private boolean titaniumCommissionActive = false;
    private boolean anyCommissionDone = false;
    private int currentHeat = 0;
    private int currentCold = 0;

    public boolean isTitaniumCommissionActive() {
        return titaniumCommissionActive;
    }

    public boolean isAnyCommissionDone() {
        return anyCommissionDone;
    }

    public int getCurrentHeat() {
        return currentHeat;
    }

    public int getCurrentCold() {
        return currentCold;
    }

    public void onClientTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            activeCommissions.clear();
            titaniumCommissionActive = false;
            anyCommissionDone = false;
            currentHeat = 0;
            currentCold = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastPollMs < 1000L) return;
        lastPollMs = now;
        pollScoreboardAndTab(mc);
    }

    private void pollScoreboardAndTab(Minecraft mc) {
        activeCommissions.clear();
        titaniumCommissionActive = false;
        anyCommissionDone = false;
        currentHeat = 0;
        currentCold = 0;

        // 1. Poll Sidebar Scoreboard for Heat / Cold / DONE markers
        Scoreboard sb = mc.level.getScoreboard();
        if (sb != null) {
            Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
            if (obj != null) {
                for (PlayerScoreEntry entry : sb.listPlayerScores(obj)) {
                    if (entry.isHidden()) continue;
                    String owner = entry.owner();
                    PlayerTeam team = sb.getPlayersTeam(owner);
                    Component comp = PlayerTeam.formatNameForTeam(team, Component.literal(owner));
                    String clean = strip(comp.getString());
                    if (clean.isEmpty()) continue;

                    Matcher hm = HEAT_PATTERN.matcher(clean);
                    if (hm.find()) {
                        currentHeat = parseIntSafe(hm.group(1));
                    }
                    Matcher cm = COLD_PATTERN.matcher(clean);
                    if (cm.find()) {
                        currentCold = parseIntSafe(cm.group(1));
                    }
                }
            }
        }

        // 2. Poll TabList for Dwarven / Glacite Commissions
        ClientPacketListener conn = mc.getConnection();
        if (conn != null) {
            boolean inCommSection = false;
            for (PlayerInfo pi : conn.getListedOnlinePlayers()) {
                Component disp = pi.getTabListDisplayName();
                if (disp == null) continue;
                String clean = strip(disp.getString());
                if (clean.isEmpty()) continue;

                String lower = clean.toLowerCase(Locale.ROOT);
                if (lower.startsWith("commissions")) {
                    inCommSection = true;
                    continue;
                }
                if (inCommSection) {
                    if (clean.contains(":") && (clean.contains("%") || lower.contains("done"))) {
                        activeCommissions.add(clean);
                        if (lower.contains("titanium")) titaniumCommissionActive = true;
                        if (lower.contains("done") || lower.contains("100%")) anyCommissionDone = true;
                    } else if (!clean.startsWith(" ")) {
                        inCommSection = false;
                    }
                }
            }
        }
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;
        }
    }

    private static String strip(String s) {
        if (s == null) return "";
        String c = ChatFormatting.stripFormatting(s);
        return c == null ? "" : c.trim();
    }

    public void renderPreview(GuiGraphicsExtractor g, MacroslopConfig config, int[] outRect) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || config == null) return;
        int[] rect = renderBox(g, mc, config, true);
        if (outRect != null && outRect.length >= 4) {
            System.arraycopy(rect, 0, outRect, 0, 4);
        }
    }

    public void renderHud(GuiGraphicsExtractor g, MacroslopConfig config) {
        if (config == null || !config.showStatsHud) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;
        renderBox(g, mc, config, false);
    }

    private int[] renderBox(GuiGraphicsExtractor g, Minecraft mc, MacroslopConfig config, boolean preview) {
        MiningMacroController miner = MacroslopClient.getMiningController();
        FishingMacroController fish = MacroslopClient.getFishingController();

        float yaw = mc.player != null ? Mth.wrapDegrees(mc.player.getYRot()) : 0.0f;
        float pitch = mc.player != null ? mc.player.getXRot() : 0.0f;
        int px = mc.player != null ? Mth.floor(mc.player.getX()) : 0;
        int py = mc.player != null ? Mth.floor(mc.player.getY()) : 64;
        int pz = mc.player != null ? Mth.floor(mc.player.getZ()) : 0;

        String line1 = String.format(Locale.ROOT, "P %.2f°  Y %.2f°  •  %d, %d, %d", pitch, yaw, px, py, pz);
        String line2;
        if (miner.isRunning() || miner.getBlocksMined() > 0 || preview) {
            int mined = preview && miner.getBlocksMined() == 0 ? 418 : miner.getBlocksMined();
            int rate = preview && miner.getBlocksMined() == 0 ? 1840 : (int) Math.round(miner.getBlocksPerHour());
            int ti = preview && miner.getTitaniumMined() == 0 ? 27 : miner.getTitaniumMined();
            line2 = String.format(Locale.ROOT, "Mined: %d (%d/h)  •  Ti: %d  •  [%s]",
                    mined, rate, ti, config.activeProfile.displayName);
        } else if (fish.isRunning() || fish.getCatchCount() > 0) {
            line2 = String.format(Locale.ROOT, "Caught: %d (%.0f/h)  •  [%s]",
                    fish.getCatchCount(), fish.getCatchesPerHour(), config.activeProfile.displayName);
        } else {
            line2 = "Profile: " + config.activeProfile.displayName + "  •  Ready";
        }

        List<String> lines = new ArrayList<>(3);
        lines.add(line1);
        lines.add(line2);
        if (!activeCommissions.isEmpty()) {
            lines.add("Comm: " + activeCommissions.get(0));
        } else if (preview) {
            lines.add("Comm: Titanium Mithril: 84%");
        }

        int maxW = 0;
        for (String l : lines) {
            maxW = Math.max(maxW, ModernUi.widthMono(mc.font, l));
        }
        int baseW = maxW + 18;
        int baseH = 10 + lines.size() * 11;

        com.macroslop.config.HudElementLayout lay = config.hudLayout != null ? config.hudLayout.statsHud : null;
        float scale = lay != null ? lay.scale : 1.0f;
        int scaledW = Math.round(baseW * scale);
        int scaledH = Math.round(baseH * scale);

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int boxX = (lay != null && lay.custom) ? lay.resolveX(sw, scaledW) : 8;
        int boxY = (lay != null && lay.custom) ? lay.resolveY(sh, scaledH) : 52;

        g.pose().pushMatrix();
        g.pose().translate(boxX, boxY);
        g.pose().scale(scale, scale);

        RoundedRectRenderer.shadowRounded(g, 0, 1.5f, baseW, baseH, 7.0f, 6.0f, 0x55000000);
        RoundedRectRenderer.card(g, 0, 0, baseW, baseH, 7.0f, ModernUi.withAlpha(ModernUi.sidebarBg(), 236), ModernUi.border());
        RoundedRectRenderer.fillRounded(g, 3.0f, 4.0f, 2.5f, baseH - 8.0f, 1.25f, ModernUi.primary());

        for (int i = 0; i < lines.size(); i++) {
            int col = (i == 0) ? ModernUi.textPrimary() : (i == 1 ? ModernUi.secondary() : ModernUi.AMBER);
            ModernUi.drawMono(g, mc.font, lines.get(i), 9, 5 + i * 11, col);
        }

        g.pose().popMatrix();
        return new int[]{boxX, boxY, scaledW, scaledH};
    }
}
