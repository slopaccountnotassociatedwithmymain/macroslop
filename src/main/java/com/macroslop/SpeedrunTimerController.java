package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Sleek, customizable floating Timer HUD rendered directly in Minecraft.
 * Features smooth 8x-oversampled custom TrueType fonts (LiveSplit Sans, JetBrains Mono, etc.),
 * custom running/paused colors, and None (100% Transparent), Frosted Glass, or Dark Pill backgrounds.
 */
public class SpeedrunTimerController {
    private boolean running = false;
    private long accumulatedMs = 0L;
    private long startTimeMs = 0L;

    private final Map<com.macroslop.config.TimerFont, FontDescription> fontCache =
            new EnumMap<>(com.macroslop.config.TimerFont.class);

    public boolean isRunning() {
        return running;
    }

    public long getElapsedMs() {
        if (!running) return accumulatedMs;
        return accumulatedMs + Math.max(0L, System.currentTimeMillis() - startTimeMs);
    }

    public void toggleStartPause(MacroslopConfig config) {
        if (config != null && !config.timer.enabled) {
            config.timer.enabled = true;
            config.save();
        }
        if (running) {
            accumulatedMs = getElapsedMs();
            running = false;
        } else {
            startTimeMs = System.currentTimeMillis();
            running = true;
        }
    }

    public void reset() {
        running = false;
        accumulatedMs = 0L;
        startTimeMs = 0L;
    }

    public String formatMain(long ms) {
        long totalSec = ms / 1000L;
        long hours = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, mins, secs);
        }
        return String.format(Locale.ROOT, "%02d:%02d", mins, secs);
    }

    public String formatCentis(long ms) {
        long centis = (ms % 1000L) / 10L;
        return String.format(Locale.ROOT, ".%02d", centis);
    }

    private FontDescription resolveFont(com.macroslop.config.TimerFont tf) {
        if (tf == null || tf.fontId == null) return null;
        return fontCache.computeIfAbsent(tf,
                f -> new FontDescription.Resource(Identifier.fromNamespaceAndPath("macroslop", f.fontId)));
    }

    private MutableComponent styled(String text, FontDescription fd) {
        if (fd == null) return Component.literal(text);
        return Component.literal(text).withStyle(Style.EMPTY.withFont(fd));
    }

    public void renderPreview(GuiGraphicsExtractor g, MacroslopConfig config, int[] outRect) {
        if (config == null || config.timer == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        long sampleMs = Math.max(getElapsedMs(), 75432L);
        int[] rect = renderTimerInternal(g, mc, config, sampleMs, running);
        if (outRect != null && outRect.length >= 4) {
            System.arraycopy(rect, 0, outRect, 0, 4);
        }
    }

    public void renderHud(GuiGraphicsExtractor g, MacroslopConfig config) {
        if (config == null || config.timer == null || !config.timer.enabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;
        renderTimerInternal(g, mc, config, getElapsedMs(), running);
    }

    private int[] computeTimerBox(Minecraft mc, MacroslopConfig config, long elapsed) {
        com.macroslop.config.TimerConfig tc = config.timer;
        FontDescription fd = resolveFont(tc.font);
        MutableComponent mainComp = styled(formatMain(elapsed), fd);
        MutableComponent centisComp = tc.showMillis ? styled(formatCentis(elapsed), fd) : null;

        float scale = (config.hudLayout != null && config.hudLayout.timerHud != null && config.hudLayout.timerHud.custom)
                ? Math.max(0.5f, Math.min(3.5f, config.hudLayout.timerHud.scale))
                : Math.max(1.0f, Math.min(3.5f, tc.scale));
        float milliScale = scale * 0.60f;

        int mainW = mc.font.width(mainComp);
        int centisW = centisComp != null ? mc.font.width(centisComp) : 0;

        float textW = mainW * scale + (centisComp != null ? (centisW * milliScale + 1.0f) : 0.0f);
        float textH = 9.0f * scale;

        boolean hasBg = tc.background != null && tc.background != com.macroslop.config.TimerBackground.NONE && tc.bgOpacity > 0.01f;
        float padX = hasBg ? (6.0f + scale * 3.0f) : 0.0f;
        float padY = hasBg ? (3.0f + scale * 1.5f) : 0.0f;

        float boxW = textW + padX * 2.0f;
        float boxH = textH + padY * 2.0f;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        float boxX;
        float boxY;
        com.macroslop.config.HudElementLayout lay = config.hudLayout != null ? config.hudLayout.timerHud : null;
        if (lay != null && lay.custom) {
            boxX = lay.resolveX(sw, Math.round(boxW));
            boxY = lay.resolveY(sh, Math.round(boxH));
        } else {
            com.macroslop.config.TimerPosition pos = tc.position != null ? tc.position : com.macroslop.config.TimerPosition.TOP_CENTER;
            switch (pos) {
                case TOP_LEFT -> {
                    boxX = 8.0f;
                    boxY = 6.0f;
                }
                case TOP_RIGHT -> {
                    boxX = sw - boxW - 8.0f;
                    boxY = 6.0f;
                }
                case BOTTOM_CENTER -> {
                    boxX = (sw - boxW) * 0.5f;
                    boxY = sh - boxH - 42.0f;
                }
                default -> { // TOP_CENTER
                    boxX = (sw - boxW) * 0.5f;
                    boxY = 6.0f;
                }
            }
        }
        return new int[]{Math.round(boxX), Math.round(boxY), Math.max(8, Math.round(boxW)), Math.max(8, Math.round(boxH))};
    }

    private int[] renderTimerInternal(GuiGraphicsExtractor g, Minecraft mc, MacroslopConfig config,
                                      long elapsed, boolean isActive) {
        com.macroslop.config.TimerConfig tc = config.timer;
        FontDescription fd = resolveFont(tc.font);

        MutableComponent mainComp = styled(formatMain(elapsed), fd);
        MutableComponent centisComp = tc.showMillis ? styled(formatCentis(elapsed), fd) : null;

        float scale = (config.hudLayout != null && config.hudLayout.timerHud != null && config.hudLayout.timerHud.custom)
                ? Math.max(0.5f, Math.min(3.5f, config.hudLayout.timerHud.scale))
                : Math.max(1.0f, Math.min(3.5f, tc.scale));
        float milliScale = scale * 0.60f;

        int mainW = mc.font.width(mainComp);
        int centisW = centisComp != null ? mc.font.width(centisComp) : 0;

        float textW = mainW * scale + (centisComp != null ? (centisW * milliScale + 1.0f) : 0.0f);
        float textH = 9.0f * scale;

        boolean hasBg = tc.background != null && tc.background != com.macroslop.config.TimerBackground.NONE && tc.bgOpacity > 0.01f;
        float padX = hasBg ? (6.0f + scale * 3.0f) : 0.0f;
        float padY = hasBg ? (3.0f + scale * 1.5f) : 0.0f;

        float boxW = textW + padX * 2.0f;
        float boxH = textH + padY * 2.0f;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        float boxX;
        float boxY;
        com.macroslop.config.HudElementLayout lay = config.hudLayout != null ? config.hudLayout.timerHud : null;
        if (lay != null && lay.custom) {
            boxX = lay.resolveX(sw, Math.round(boxW));
            boxY = lay.resolveY(sh, Math.round(boxH));
        } else {
            com.macroslop.config.TimerPosition pos = tc.position != null ? tc.position : com.macroslop.config.TimerPosition.TOP_CENTER;
            switch (pos) {
                case TOP_LEFT -> {
                    boxX = 8.0f;
                    boxY = 6.0f;
                }
                case TOP_RIGHT -> {
                    boxX = sw - boxW - 8.0f;
                    boxY = 6.0f;
                }
                case BOTTOM_CENTER -> {
                    boxX = (sw - boxW) * 0.5f;
                    boxY = sh - boxH - 42.0f;
                }
                default -> { // TOP_CENTER
                    boxX = (sw - boxW) * 0.5f;
                    boxY = 6.0f;
                }
            }
        }

        // Optional Background (None / Frosted Glass / Dark Pill)
        if (hasBg) {
            float radius = Math.min(10.0f, boxH * 0.36f);
            float op = Math.max(0.0f, Math.min(1.0f, tc.bgOpacity));
            if (tc.background == com.macroslop.config.TimerBackground.FROSTED_GLASS) {
                int shadowA = Math.round(95 * op);
                int baseA = Math.round(145 * op);
                int frostTintA = Math.round(38 * op);
                int sheenA = Math.round(34 * op);
                int borderA = Math.round(90 * op);

                RoundedRectRenderer.shadowRounded(g, boxX, boxY + 1.5f, boxW, boxH, radius, 8.0f,
                        ModernUi.withAlpha(0xFF000000, shadowA));
                RoundedRectRenderer.fillRounded(g, boxX, boxY, boxW, boxH, radius,
                        ModernUi.withAlpha(0xFF111622, baseA));
                RoundedRectRenderer.fillRounded(g, boxX + 0.5f, boxY + 0.5f, boxW - 1.0f, boxH - 1.0f,
                        Math.max(1.0f, radius - 0.5f), ModernUi.withAlpha(0xFFDCE8FF, frostTintA));
                RoundedRectRenderer.fillRounded(g, boxX + 1.5f, boxY + 1.0f, boxW - 3.0f, boxH * 0.45f,
                        Math.max(1.0f, radius - 1.5f), ModernUi.withAlpha(0xFFFFFFFF, sheenA));
                RoundedRectRenderer.strokeRounded(g, boxX, boxY, boxW, boxH, radius, 1.0f,
                        ModernUi.withAlpha(0xFFFFFFFF, borderA));
            } else if (tc.background == com.macroslop.config.TimerBackground.DARK_PILL) {
                int fillA = Math.round(235 * op);
                int borderA = Math.round(220 * op);
                RoundedRectRenderer.shadowRounded(g, boxX, boxY + 1.5f, boxW, boxH, radius, 7.0f,
                        ModernUi.withAlpha(0xFF000000, Math.round(110 * op)));
                RoundedRectRenderer.card(g, boxX, boxY, boxW, boxH, radius,
                        ModernUi.withAlpha(ModernUi.shellBg(), fillA),
                        ModernUi.withAlpha(ModernUi.border(), borderA));
            }
        }

        float textX = boxX + padX;
        float textY = boxY + padY;

        int mainColor = isActive ? tc.runningColor : tc.pausedColor;
        int centisColor = ModernUi.withAlpha(mainColor, 205);

        g.pose().pushMatrix();
        g.pose().translate(textX, textY);
        g.pose().scale(scale, scale);
        g.text(mc.font, mainComp, 0, 0, mainColor, tc.textShadow);
        g.pose().popMatrix();

        if (centisComp != null) {
            float cx = textX + mainW * scale + 1.0f;
            float cy = textY + (8.0f * scale) - (8.0f * milliScale);
            g.pose().pushMatrix();
            g.pose().translate(cx, cy);
            g.pose().scale(milliScale, milliScale);
            g.text(mc.font, centisComp, 0, 0, centisColor, tc.textShadow);
            g.pose().popMatrix();
        }
        return new int[]{Math.round(boxX), Math.round(boxY), Math.max(8, Math.round(boxW)), Math.max(8, Math.round(boxH))};
    }
}
