package com.macroslop;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Locale;

public class RadialWheelScreen extends Screen {
    private static final double DEADZONE_RADIUS = 24.0;
    private static final double ORBIT_RADIUS = 100.0;
    private static final int CARD_W = 104;
    private static final int CARD_H = 34;

    private static boolean lastMacroMode = false;

    private final MacroslopConfig config;
    private final KeyMapping triggerKey;
    private boolean macroMode = lastMacroMode;
    private int hoveredIndex = -1;

    public RadialWheelScreen(KeyMapping triggerKey) {
        super(Component.literal("Macroslop Radial Wheel"));
        this.config = MacroslopClient.getConfig();
        this.triggerKey = triggerKey;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int itemCount() {
        return macroMode ? config.macros.size() : config.presets.size();
    }

    private void toggleMode() {
        macroMode = !macroMode;
        lastMacroMode = macroMode;
        hoveredIndex = -1;
    }

    private int computeHoveredIndex(double mouseX, double mouseY) {
        int count = itemCount();
        if (count == 0) return -1;

        double cx = this.width / 2.0;
        double cy = this.height / 2.0;
        double dx = mouseX - cx;
        double dy = mouseY - cy;
        double dist = Math.hypot(dx, dy);

        if (dist < DEADZONE_RADIUS) {
            return -1;
        }

        double angle = Math.atan2(dy, dx) + Math.PI / 2.0;
        if (angle < 0.0) angle += Math.PI * 2.0;

        double slice = (Math.PI * 2.0) / count;
        int idx = (int) Math.floor((angle + slice * 0.5) / slice) % count;
        return Mth.clamp(idx, 0, count - 1);
    }

    private void confirmAndClose(int index) {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(null);
        }
        if (macroMode) {
            if (index >= 0 && index < config.macros.size()) {
                MacroslopClient.getMacroController().selectMacro(index, config);
            }
        } else {
            if (index >= 0 && index < config.presets.size()) {
                MacroslopClient.getKeyHolder().selectPreset(index, config);
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        this.hoveredIndex = computeHoveredIndex(mouseX, mouseY);

        int cx = this.width / 2;
        int cy = this.height / 2;
        int count = itemCount();

        int accent = macroMode ? ModernUi.secondary() : ModernUi.primary();
        int accentLight = ModernUi.mixColor(accent, 0xFFFFFFFF, 0.25f);
        int selectedBg = ModernUi.withAlpha(ModernUi.mixColor(ModernUi.cardBg(), accent, 0.18f), 225);
        int hoveredBg = ModernUi.withAlpha(ModernUi.mixColor(ModernUi.cardBg(), accent, 0.30f), 238);
        int selectedBorder = ModernUi.mixColor(ModernUi.border(), accent, 0.75f);

        graphics.fill(0, 0, this.width, this.height, 0x44080A10);

        // Center hub
        int hubW = 96;
        int hubH = 44;
        drawRoundedBox(graphics, cx - hubW / 2, cy - hubH / 2, hubW, hubH,
                ModernUi.withAlpha(ModernUi.shellBg(), 225), hoveredIndex >= 0 ? accent : ModernUi.border());

        if (hoveredIndex >= 0 && hoveredIndex < count) {
            if (macroMode) {
                com.macroslop.config.Macro m = config.macros.get(hoveredIndex);
                graphics.centeredText(this.font, truncate(m.name, 14), cx, cy - 16, ModernUi.textPrimary());
                graphics.centeredText(this.font, m.steps.size() + " step(s)", cx, cy - 4, accentLight);
                graphics.centeredText(this.font, m.loop ? "LOOP ON" : "One-shot", cx, cy + 7, m.loop ? ModernUi.AMBER : ModernUi.textMuted());
            } else {
                com.macroslop.config.Preset sel = config.presets.get(hoveredIndex);
                graphics.centeredText(this.font, truncate(sel.name, 14), cx, cy - 16, ModernUi.textPrimary());
                graphics.centeredText(this.font, formatShortAngle(sel.primaryView()), cx, cy - 4, accentLight);
                graphics.centeredText(this.font, truncate(sel.primaryView().formatKeysShort(), 15), cx, cy + 7,
                        sel.hasAltForm ? ModernUi.AMBER : ModernUi.textMuted());
            }
        } else {
            graphics.centeredText(this.font, macroMode ? "MACROS" : "PRESETS", cx, cy - 10, accentLight);
            graphics.centeredText(this.font, "RMB / Tab: Swap", cx, cy + 3, ModernUi.textMuted());
        }

        // Directional pointer dot
        if (hoveredIndex >= 0 && count > 0) {
            double slice = (Math.PI * 2.0) / count;
            double ang = hoveredIndex * slice - Math.PI / 2.0;
            int px = cx + (int) Math.round(Math.cos(ang) * (ORBIT_RADIUS - 40.0));
            int py = cy + (int) Math.round(Math.sin(ang) * (ORBIT_RADIUS - 40.0));
            graphics.fill(px - 2, py - 2, px + 3, py + 3, accent);
        }

        int currentSelected = macroMode
                ? MacroslopClient.getMacroController().getSelectedMacroIndex()
                : MacroslopClient.getKeyHolder().getSelectedPresetIndex();

        double orbit = count > 8 ? ORBIT_RADIUS + 20.0 : ORBIT_RADIUS;
        for (int i = 0; i < count; i++) {
            double slice = (Math.PI * 2.0) / count;
            double ang = i * slice - Math.PI / 2.0;

            int bx = cx + (int) Math.round(Math.cos(ang) * orbit) - CARD_W / 2;
            int by = cy + (int) Math.round(Math.sin(ang) * orbit) - CARD_H / 2;

            boolean hovered = (i == hoveredIndex);
            boolean selected = (i == currentSelected);
            int bg = hovered ? hoveredBg : (selected ? selectedBg : ModernUi.withAlpha(ModernUi.cardBg(), 210));
            int border = hovered ? accentLight : (selected ? selectedBorder : ModernUi.border());

            drawRoundedBox(graphics, bx, by, CARD_W, CARD_H, bg, border);
            if (hovered) {
                RoundedRectRenderer.fillRounded(graphics, bx + 6, by + 1.5f, CARD_W - 12, 2.0f, 1.0f, accentLight);
            }

            if (macroMode) {
                com.macroslop.config.Macro m = config.macros.get(i);
                String label = (i + 1) + ". " + truncate(m.name, 11) + (m.loop ? " ↻" : "");
                String sub = m.steps.size() + " steps" + (m.autoLockMouse ? " • Lock" : "");
                graphics.centeredText(this.font, label, bx + CARD_W / 2, by + 7, hovered ? 0xFFFFFFFF : ModernUi.textPrimary());
                graphics.centeredText(this.font, sub, bx + CARD_W / 2, by + 19, hovered ? accentLight : ModernUi.textMuted());
            } else {
                com.macroslop.config.Preset p = config.presets.get(i);
                String label = (i + 1) + ". " + truncate(p.name, 11) + (p.hasAltForm ? "*" : "");
                String sub = formatShortAngle(p.primaryView()) + "  " + truncate(p.primaryView().formatKeysShort(), 7);
                graphics.centeredText(this.font, label, bx + CARD_W / 2, by + 7, hovered ? 0xFFFFFFFF : ModernUi.textPrimary());
                graphics.centeredText(this.font, sub, bx + CARD_W / 2, by + 19, hovered ? accentLight : ModernUi.textMuted());
            }
        }

        String modeHint = macroMode
                ? "Release / Left-Click: Choose Macro  •  Right-Click / Tab: Switch to Presets  •  Esc: Cancel"
                : "Release / Left-Click: Choose Preset  •  Right-Click / Tab: Switch to Macros  •  Esc: Cancel";
        graphics.centeredText(this.font, modeHint, cx, this.height - 20, ModernUi.withAlpha(ModernUi.textMuted(), 200));
    }

    private void drawRoundedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int bg, int border) {
        RoundedRectRenderer.shadowRounded(g, x, y + 2, w, h, 7.0f, 6.0f, 0x55000000);
        RoundedRectRenderer.card(g, x, y, w, h, 7.0f, bg, border);
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen - 1) + "…";
    }

    private static String formatShortAngle(com.macroslop.config.PresetForm f) {
        return switch (f.mode) {
            case YAW_ONLY -> String.format(Locale.ROOT, "Y %.0f°", f.yaw);
            case PITCH_ONLY -> String.format(Locale.ROOT, "P %.0f°", f.pitch);
            case BOTH -> String.format(Locale.ROOT, "%.0f°/%.0f°", f.yaw, f.pitch);
        };
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (triggerKey != null && triggerKey.matches(event)) {
            confirmAndClose(hoveredIndex);
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_TAB) {
            toggleMode();
            return true;
        }
        if (key >= 49 && key <= 57) {
            int idx = key - 49;
            if (idx < itemCount()) {
                confirmAndClose(idx);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == 0) {
            int idx = computeHoveredIndex(event.x(), event.y());
            confirmAndClose(idx);
            return true;
        }
        if (event.button() == 1) {
            toggleMode();
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (triggerKey != null && triggerKey.matchesMouse(event)) {
            int idx = computeHoveredIndex(event.x(), event.y());
            confirmAndClose(idx);
            return true;
        }
        return super.mouseReleased(event);
    }
}
