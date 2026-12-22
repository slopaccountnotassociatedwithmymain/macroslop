package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * Monitors nearby real players whenever ANY Macroslop macro is active.
 * Filters out NPCs (entities not in the real tab-list connection info) and invisible spectators,
 * then renders a big, impossible-to-miss pulsing HUD warning banner + chime!
 */
public class PlayerProximityAlert {
    private String alertPlayerName = null;
    private double alertDistance = 0.0;
    private long lastSoundMs = 0L;
    private long lastAlertSeenMs = 0L;

    public boolean isPlayerNearby() {
        return alertPlayerName != null;
    }

    public boolean isAnyMacroActive() {
        return com.macroslop.core.AutomationManager.isAnyRunning(true);
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (config == null || !config.playerAlertEnabled || mc == null || mc.player == null || mc.level == null) {
            alertPlayerName = null;
            return;
        }
        if (!isAnyMacroActive()) {
            alertPlayerName = null;
            return;
        }

        double maxDist = Math.max(5, Math.min(64, config.playerAlertRadius));
        double maxDistSq = maxDist * maxDist;
        ClientPacketListener conn = mc.getConnection();

        Player closest = null;
        double closestSq = Double.MAX_VALUE;

        for (Player other : mc.level.players()) {
            if (other == null || other == mc.player) continue;
            if (other.isSpectator() || other.isInvisible()) continue;
            // Filter out Hypixel/RecTec fake NPCs (NPCs have UUID v2 or aren't in tab-list player info)
            if (conn != null && conn.getPlayerInfo(other.getUUID()) == null) continue;
            String name = other.getName().getString();
            if (name == null || name.isBlank() || name.contains(" ")) continue;

            double dSq = mc.player.distanceToSqr(other);
            if (dSq <= maxDistSq && dSq < closestSq) {
                closestSq = dSq;
                closest = other;
            }
        }

        long now = System.currentTimeMillis();
        if (closest != null) {
            boolean newlyDetected = (alertPlayerName == null || !alertPlayerName.equals(closest.getName().getString()));
            alertPlayerName = closest.getName().getString();
            alertDistance = Math.sqrt(closestSq);
            lastAlertSeenMs = now;

            if (config.playerAlertSound && (newlyDetected || now - lastSoundMs >= 2500L)) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BELL_BLOCK, 1.15f, 1.0f));
                lastSoundMs = now;
            }

            if (newlyDetected) {
                mc.player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        "§c§l[ALERT] §ePlayer §f%s §eis §c%.1fm §eaway!", alertPlayerName, alertDistance)));
                if (config.playerAlertAutoPause) {
                    if (MacroslopClient.getMacroController().isRunning() && !MacroslopClient.getMacroController().isPaused()) {
                        MacroslopClient.getMacroController().togglePause(config);
                    }
                    if (MacroslopClient.getMiningController().isRunning()) {
                        if (config.mining != null && config.mining.useRoute && config.mining.schedulerPauseOnProximity) {
                            MacroslopClient.getMiningController().pauseForProximity();
                        } else {
                            MacroslopClient.getMiningController().stop("Player Nearby");
                        }
                    }
                    if (MacroslopClient.getFishingController().isRunning()) {
                        MacroslopClient.getFishingController().stop("Player Nearby");
                    }
                    if (MacroslopClient.getRecorderController().isPlaying()) {
                        MacroslopClient.getRecorderController().stopPlayback();
                    }
                    if (MacroslopClient.getKeyHolder().isPresetActive()) {
                        MacroslopClient.getKeyHolder().setPresetActive(false, config);
                    }
                }
            }
        } else if (now - lastAlertSeenMs > 1200L) {
            alertPlayerName = null;
        }
    }

    public void renderPreview(GuiGraphicsExtractor g, MacroslopConfig config, int[] outRect) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || config == null) return;
        String name = alertPlayerName != null ? alertPlayerName : "PreviewPlayer";
        double dist = alertPlayerName != null ? alertDistance : 18.5;
        int[] r = drawAlertBox(g, config, mc, name, dist);
        if (outRect != null && outRect.length >= 4) {
            System.arraycopy(r, 0, outRect, 0, 4);
        }
    }

    public void renderHud(GuiGraphicsExtractor g, MacroslopConfig config) {
        if (alertPlayerName == null || config == null || !config.playerAlertEnabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;
        drawAlertBox(g, config, mc, alertPlayerName, alertDistance);
    }

    private int[] drawAlertBox(GuiGraphicsExtractor g, MacroslopConfig config, Minecraft mc,
                               String name, double distance) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        long now = System.currentTimeMillis();
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 140.0);

        String title = "⚠ PLAYER NEARBY ⚠";
        String sub = String.format(Locale.ROOT, "%s  •  %.1f blocks away", name, distance);

        float titleScale = 1.65f;
        int titleW = (int) (mc.font.width(title) * titleScale);
        int subW = mc.font.width(sub);
        int baseW = Math.max(titleW, subW) + 34;
        int baseH = 44;

        com.macroslop.config.HudElementLayout lay = config.hudLayout != null ? config.hudLayout.alertHud : null;
        float userScale = lay != null ? lay.scale : 1.0f;
        int scaledW = Math.round(baseW * userScale);
        int scaledH = Math.round(baseH * userScale);

        int boxX = (lay != null && lay.custom) ? lay.resolveX(sw, scaledW) : ((sw - scaledW) / 2);
        int boxY = (lay != null && lay.custom) ? lay.resolveY(sh, scaledH) : 38;

        int borderColor = ModernUi.mixColor(0xFFEF4444, 0xFFF59E0B, pulse);
        int bgColor = ModernUi.mixColor(0xE8220A0E, 0xE83D1116, pulse);

        g.pose().pushMatrix();
        g.pose().translate(boxX, boxY);
        g.pose().scale(userScale, userScale);

        RoundedRectRenderer.shadowRounded(g, 0, 2, baseW, baseH, 9.0f, 12.0f, 0xAA000000);
        RoundedRectRenderer.card(g, 0, 0, baseW, baseH, 9.0f, bgColor, borderColor);
        RoundedRectRenderer.strokeRounded(g, -1, -1, baseW + 2, baseH + 2, 10.0f, 1.5f,
                ModernUi.withAlpha(borderColor, Math.round(110 + 110 * pulse)));

        float tx = (baseW - titleW) * 0.5f;
        g.pose().pushMatrix();
        g.pose().translate(tx, 7.0f);
        g.pose().scale(titleScale, titleScale);
        g.text(mc.font, Component.literal(title), 0, 0, 0xFFFFFFFF, true);
        g.pose().popMatrix();

        int sx = (baseW - subW) / 2;
        g.text(mc.font, Component.literal(sub), sx, 28, 0xFFFDE68A, true);

        g.pose().popMatrix();
        return new int[]{boxX, boxY, scaledW, scaledH};
    }
}
