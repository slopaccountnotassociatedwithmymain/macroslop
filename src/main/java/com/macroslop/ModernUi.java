package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

/**
 * Matte Graphite Studio UI toolkit & smooth 8x-oversampled TTF typography.
 * Neutral Graphite surface ramp & motion timing adapted from unslop by Damir Sokolovsky (@heydamir).
 */
public final class ModernUi {
    private ModernUi() {}

    public static final int BACKDROP = 0x7607090C;
    public static final int AMBER = 0xFFF59E0B;
    public static final int PURPLE = 0xFFA855F7;

    // Cached smooth 8x-oversampled TTF font definitions
    private static final FontDescription UI_SANS = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("macroslop", "ui_sans"));
    private static final FontDescription UI_SANS_BOLD = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("macroslop", "ui_sans_bold"));
    private static final FontDescription UI_SANS_LG = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("macroslop", "ui_sans_lg"));
    private static final FontDescription UI_MONO = new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("macroslop", "ui_mono"));

    private static final net.minecraft.network.chat.Style STYLE_SANS =
            net.minecraft.network.chat.Style.EMPTY.withFont(UI_SANS);
    private static final net.minecraft.network.chat.Style STYLE_BOLD =
            net.minecraft.network.chat.Style.EMPTY.withFont(UI_SANS_BOLD);
    private static final net.minecraft.network.chat.Style STYLE_LG =
            net.minecraft.network.chat.Style.EMPTY.withFont(UI_SANS_LG);
    private static final net.minecraft.network.chat.Style STYLE_MONO =
            net.minecraft.network.chat.Style.EMPTY.withFont(UI_MONO);

    public static net.minecraft.network.chat.Style sansStyle() { return STYLE_SANS; }
    public static net.minecraft.network.chat.Style boldStyle() { return STYLE_BOLD; }
    public static net.minecraft.network.chat.Style monoStyle() { return STYLE_MONO; }

    public static MutableComponent sans(String text) {
        String s = text == null ? "" : text;
        return theme().useSmoothFont ? Component.literal(s).withStyle(STYLE_SANS) : Component.literal(s);
    }

    public static MutableComponent sansBold(String text) {
        String s = text == null ? "" : text;
        return theme().useSmoothFont ? Component.literal(s).withStyle(STYLE_BOLD) : Component.literal(s);
    }

    public static MutableComponent sansLg(String text) {
        String s = text == null ? "" : text;
        return theme().useSmoothFont ? Component.literal(s).withStyle(STYLE_LG) : Component.literal(s);
    }

    public static MutableComponent mono(String text) {
        String s = text == null ? "" : text;
        return theme().useSmoothFont ? Component.literal(s).withStyle(STYLE_MONO) : Component.literal(s);
    }

    public static float btnRadius() {
        float r = theme().cornerRadius;
        return (Float.isFinite(r) && r >= 1.5f && r <= 6.0f) ? r : 3.5f;
    }

    public static float cardRadius() {
        return btnRadius() + 2.0f;
    }

    public static float shellRadius() {
        return btnRadius() + 4.0f;
    }

    public static int widthSans(Font font, String text) {
        return (font == null || text == null || text.isEmpty()) ? 0 : font.width(sans(text));
    }

    public static int widthBold(Font font, String text) {
        return (font == null || text == null || text.isEmpty()) ? 0 : font.width(sansBold(text));
    }

    public static int widthMono(Font font, String text) {
        return (font == null || text == null || text.isEmpty()) ? 0 : font.width(mono(text));
    }

    private static String truncateWithStyle(Font font, String text, int maxW, net.minecraft.network.chat.Style style) {
        if (text == null || text.isEmpty() || maxW <= 0) return "";
        if (font.width(Component.literal(text).withStyle(style)) <= maxW) return text;
        int ellW = font.width(Component.literal("…").withStyle(style));
        if (maxW <= ellW) return "";
        int lo = 0, hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            String sub = text.substring(0, mid);
            if (font.width(Component.literal(sub).withStyle(style)) + ellW <= maxW) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return text.substring(0, lo) + "…";
    }

    public static String truncateSans(Font font, String text, int maxW) {
        return truncateWithStyle(font, text, maxW, STYLE_SANS);
    }

    public static String truncateBold(Font font, String text, int maxW) {
        return truncateWithStyle(font, text, maxW, STYLE_BOLD);
    }

    public static String truncateMono(Font font, String text, int maxW) {
        return truncateWithStyle(font, text, maxW, STYLE_MONO);
    }

    public static void drawText(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) return;
        g.text(font, sans(text), x, y, color, false);
    }

    public static void drawBold(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) return;
        g.text(font, sansBold(text), x, y, color, false);
    }

    public static void drawMono(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        if (text == null || text.isEmpty()) return;
        g.text(font, mono(text), x, y, color, false);
    }

    public static void drawCenteredSans(GuiGraphicsExtractor g, Font font, String text, int centerX, int y, int color) {
        if (text == null || text.isEmpty()) return;
        int w = widthSans(font, text);
        g.text(font, sans(text), centerX - w / 2, y, color, false);
    }

    public static void drawRightMono(GuiGraphicsExtractor g, Font font, String text, int rightX, int y, int color) {
        if (text == null || text.isEmpty()) return;
        int w = widthMono(font, text);
        g.text(font, mono(text), rightX - w, y, color, false);
    }

    // Live theme accessors
    public static com.macroslop.config.ThemeConfig theme() {
        MacroslopConfig cfg = MacroslopClient.getConfig();
        if (cfg != null && cfg.theme != null) return cfg.theme;
        return new com.macroslop.config.ThemeConfig();
    }

    public static int shellBg() { return theme().shellBg; }
    public static int cardBg() { return theme().cardBg; }
    public static int border() { return theme().border; }
    public static int primary() { return theme().primary; }
    public static int secondary() { return theme().secondary; }
    public static int success() { return theme().success; }
    public static int danger() { return theme().danger; }
    public static int textPrimary() { return theme().textPrimary; }
    public static int textMuted() { return theme().textMuted; }

    public static int sidebarBg() { return mixColor(shellBg(), 0xFF000000, 0.24f); }
    public static int raisedBg() { return mixColor(cardBg(), 0xFFFFFFFF, 0.055f); }
    public static int inputBg() { return mixColor(sidebarBg(), 0xFF000000, 0.14f); }
    public static int hairline() { return withAlpha(border(), 220); }

    public static int mixColor(int c1, int c2, float t) {
        t = Math.max(0.0f, Math.min(1.0f, t));
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int argb, int alpha) {
        return ((alpha & 0xFF) << 24) | (argb & 0xFFFFFF);
    }

    public static void drawHairlineH(GuiGraphicsExtractor g, int x, int y, int w) {
        if (w <= 0) return;
        g.fill(x, y, x + w, y + 1, hairline());
    }

    public static void drawHairlineV(GuiGraphicsExtractor g, int x, int y, int h) {
        if (h <= 0) return;
        g.fill(x, y, x + 1, y + h, hairline());
    }

    public static void drawModalBackdrop(GuiGraphicsExtractor g, int screenW, int screenH) {
        g.fill(0, 0, screenW, screenH, 0x4407090C);
    }

    public static void drawGroupCard(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String headerTitle) {
        RoundedRectRenderer.card(g, x, y, w, h, cardRadius(), cardBg(), border());
        if (headerTitle != null && !headerTitle.isEmpty()) {
            drawBold(g, font, headerTitle, x + 10, y + 7, textPrimary());
            drawHairlineH(g, x + 1, y + 22, w - 2);
        }
    }

    public static int[] computeStatusHudOrigin(MacroslopConfig config, int boxW, int boxH,
                                               int slotIndex, int sw, int sh) {
        com.macroslop.config.HudElementLayout lay = (config != null && config.hudLayout != null)
                ? config.hudLayout.statusHud : null;
        float scale = lay != null ? lay.scale : 1.0f;
        int scaledW = Math.round(boxW * scale);
        int scaledH = Math.round(boxH * scale);
        int stepY = Math.round((boxH + 4) * scale);

        if (lay != null && lay.custom) {
            int baseX = lay.resolveX(sw, scaledW);
            int baseY = lay.resolveY(sh, scaledH);
            boolean growUp = lay.normY > 0.72f;
            int y = growUp ? (baseY - slotIndex * stepY) : (baseY + slotIndex * stepY);
            y = Math.max(4, Math.min(Math.max(4, sh - scaledH - 4), y));
            return new int[]{baseX, y, scaledW, scaledH};
        }

        com.macroslop.config.HudPosition pos = (config != null && config.hudPosition != null)
                ? config.hudPosition : com.macroslop.config.HudPosition.TOP_LEFT;
        int x = (pos == com.macroslop.config.HudPosition.TOP_RIGHT || pos == com.macroslop.config.HudPosition.BOTTOM_RIGHT)
                ? (sw - scaledW - 8) : 8;
        int y = (pos == com.macroslop.config.HudPosition.BOTTOM_LEFT || pos == com.macroslop.config.HudPosition.BOTTOM_RIGHT)
                ? (sh - scaledH - 8 - slotIndex * stepY)
                : (8 + slotIndex * stepY);
        return new int[]{x, y, scaledW, scaledH};
    }

    private static int statusSlotCounter = 0;

    public static void resetStatusSlots() {
        statusSlotCounter = 0;
    }

    public static int nextStatusSlot() {
        return statusSlotCounter++;
    }

    public static int[] drawStatusBadge(GuiGraphicsExtractor g, Font font, MacroslopConfig config,
                                        String text, int accent, int slotIndex) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || font == null) return new int[]{0, 0, 0, 0};
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int boxW = widthSans(font, text) + 16;
        int boxH = 16;
        com.macroslop.config.HudElementLayout lay = (config != null && config.hudLayout != null)
                ? config.hudLayout.statusHud : null;
        float scale = lay != null ? lay.scale : 1.0f;

        int[] rect = computeStatusHudOrigin(config, boxW, boxH, slotIndex, sw, sh);
        g.pose().pushMatrix();
        g.pose().translate(rect[0], rect[1]);
        g.pose().scale(scale, scale);
        RoundedRectRenderer.shadowRounded(g, 0, 1, boxW, boxH, btnRadius(), 4.0f, 0x55000000);
        RoundedRectRenderer.card(g, 0, 0, boxW, boxH, btnRadius(), withAlpha(sidebarBg(), 236), border());
        RoundedRectRenderer.fillRounded(g, 5.0f, 5.5f, 4.5f, 4.5f, 2.25f, accent);
        drawText(g, font, text, 13, 4, textPrimary());
        g.pose().popMatrix();
        return rect;
    }

    public enum Style {
        DEFAULT,
        PRIMARY,
        ACCENT_SOLID,
        SUCCESS,
        DANGER,
        TAB_ACTIVE,
        TAB_INACTIVE,
        SIDEBAR_ACTIVE,
        SIDEBAR_INACTIVE,
        GHOST
    }

    public static void drawRoundedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
        drawRoundedBox(g, x, y, w, h, btnRadius(), fill, border);
    }

    public static void drawRoundedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, float radius, int fill, int border) {
        if (w <= 2 || h <= 2) return;
        RoundedRectRenderer.card(g, x, y, w, h, radius, fill, border);
    }

    public static void drawAccentCard(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border, int accent) {
        RoundedRectRenderer.card(g, x, y, w, h, btnRadius(), fill, border);
        RoundedRectRenderer.fillRounded(g, x + 2.5f, y + 4.0f, 2.0f, Math.max(2.0f, h - 8.0f), 1.0f, accent);
    }

    private static final ItemStack HEADER_ICON = new ItemStack(Items.NETHER_STAR);

    public static void drawShell(GuiGraphicsExtractor g, Font font, int screenW, int screenH,
                                 int x, int y, int w, int h,
                                 String title, String subtitle, String rightText, int accentColor) {
        drawModalBackdrop(g, screenW, screenH);
        float sr = shellRadius();
        RoundedRectRenderer.shadowRounded(g, x, y + 3, w, h, sr, 12.0f, 0x90000000);
        RoundedRectRenderer.card(g, x, y, w, h, sr, shellBg(), border());

        int badgeX = x + 12;
        int badgeY = y + 9;
        RoundedRectRenderer.card(g, badgeX, badgeY, 22, 22, btnRadius(),
                mixColor(cardBg(), accentColor, 0.14f), mixColor(border(), accentColor, 0.50f));
        g.fakeItem(HEADER_ICON, badgeX + 3, badgeY + 3);

        drawBold(g, font, title, badgeX + 29, y + 11, textPrimary());
        if (subtitle != null && !subtitle.isEmpty()) {
            drawMono(g, font, subtitle, badgeX + 29, y + 21, textMuted());
        }

        if (rightText != null && !rightText.isEmpty()) {
            int rw = widthMono(font, rightText);
            int pillW = rw + 12;
            int pillX = x + w - 34 - pillW;
            int pillY = y + 11;
            RoundedRectRenderer.card(g, pillX, pillY, pillW, 17, btnRadius(), cardBg(), border());
            drawMono(g, font, rightText, pillX + 6, pillY + 4, primary());
        }

        drawHairlineH(g, x + 1, y + 38, w - 2);
    }

    public static void drawSubShell(GuiGraphicsExtractor g, Font font, int screenW, int screenH,
                                    int x, int y, int w, int h,
                                    String title, String subtitle, String rightText, int accentColor) {
        drawModalBackdrop(g, screenW, screenH);
        float sr = shellRadius();
        RoundedRectRenderer.shadowRounded(g, x, y + 3, w, h, sr, 12.0f, 0x90000000);
        RoundedRectRenderer.card(g, x, y, w, h, sr, shellBg(), border());

        RoundedRectRenderer.fillRoundedCorners(g, x + 1, y + 1, w - 2, 35, sr - 1.0f, sr - 1.0f, 0.0f, 0.0f, sidebarBg());
        drawHairlineH(g, x + 1, y + 36, w - 2);

        drawBold(g, font, title, x + 34, y + 14, textPrimary());
        if (subtitle != null && !subtitle.isEmpty()) {
            int tw = widthBold(font, title);
            drawText(g, font, subtitle, x + 44 + tw, y + 14, textMuted());
        }

        if (rightText != null && !rightText.isEmpty()) {
            int rw = widthMono(font, rightText);
            int pillW = rw + 12;
            int pillX = x + w - 34 - pillW;
            int pillY = y + 10;
            RoundedRectRenderer.card(g, pillX, pillY, pillW, 17, btnRadius(), cardBg(), border());
            drawMono(g, font, rightText, pillX + 6, pillY + 4, accentColor);
        }
    }

    public static ModernButton button(int x, int y, int w, int h, String label, Style style, Runnable onClick) {
        return new ModernButton(x, y, w, h, Component.literal(label), style, null, onClick);
    }

    public static ModernButton button(int x, int y, int w, int h, String label, Style style, Consumer<ModernButton> onClick) {
        return new ModernButton(x, y, w, h, Component.literal(label), style, null, onClick);
    }

    public static UnderlineTabButton underlineTab(int x, int y, int w, int h, String label, boolean selected, int accent, Runnable onClick) {
        return new UnderlineTabButton(x, y, w, h, label, selected, accent, onClick);
    }

    public static ToggleCardButton toggleCard(int x, int y, int w, int h, String title, String subtitle, boolean state, Consumer<ToggleCardButton> onToggle) {
        return new ToggleCardButton(x, y, w, h, title, subtitle, state, false, onToggle);
    }

    public static ToggleCardButton toggleRow(int x, int y, int w, int h, String title, String subtitle, boolean state, Consumer<ToggleCardButton> onToggle) {
        return new ToggleCardButton(x, y, w, h, title, subtitle, state, true, onToggle);
    }

    public static ModernEditBox editBox(Font font, int x, int y, int w, int h, String hint, boolean searchIcon) {
        return new ModernEditBox(font, x, y, w, h, hint, searchIcon);
    }

    private static boolean isDarkColor(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        double lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return lum < 145.0;
    }

    public static class ModernButton extends AbstractButton {
        private Style style;
        private String keycap;
        private final Consumer<ModernButton> action;

        public ModernButton(int x, int y, int w, int h, Component message, Style style, Runnable onClick) {
            this(x, y, w, h, message, style, null, btn -> onClick.run());
        }

        public ModernButton(int x, int y, int w, int h, Component message, Style style, String keycap, Runnable onClick) {
            this(x, y, w, h, message, style, keycap, btn -> onClick.run());
        }

        public ModernButton(int x, int y, int w, int h, Component message, Style style, Consumer<ModernButton> action) {
            this(x, y, w, h, message, style, null, action);
        }

        public ModernButton(int x, int y, int w, int h, Component message, Style style, String keycap, Consumer<ModernButton> action) {
            super(x, y, w, h, message);
            this.style = style;
            this.keycap = keycap;
            this.action = action;
        }

        public void setStyle(Style style) { this.style = style; }
        public void setLabel(String text) { this.setMessage(Component.literal(text)); }

        @Override
        public void onPress(InputWithModifiers input) {
            if (this.active && this.action != null) this.action.accept(this);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            boolean hovered = this.isHoveredOrFocused() && this.active;
            int x = this.getX(), y = this.getY(), w = this.getWidth(), h = this.getHeight();
            int fill, brd, txt;
            int bg = cardBg(), b = border(), pri = primary(), suc = success(), dng = danger();

            if (!this.active && style != Style.TAB_ACTIVE && style != Style.SIDEBAR_ACTIVE) {
                fill = withAlpha(bg, 140);
                brd = withAlpha(b, 150);
                txt = withAlpha(textMuted(), 145);
            } else {
                switch (style) {
                    case ACCENT_SOLID -> {
                        fill = hovered ? mixColor(pri, 0xFFFFFFFF, 0.10f) : pri;
                        brd = mixColor(pri, 0xFFFFFFFF, hovered ? 0.22f : 0.08f);
                        txt = isDarkColor(fill) ? 0xFFFFFFFF : 0xFF0E1014;
                    }
                    case PRIMARY -> {
                        fill = mixColor(bg, pri, hovered ? 0.22f : 0.13f);
                        brd = mixColor(b, pri, hovered ? 0.85f : 0.58f);
                        txt = hovered ? 0xFFFFFFFF : mixColor(textPrimary(), pri, 0.38f);
                    }
                    case SUCCESS -> {
                        fill = mixColor(bg, suc, hovered ? 0.22f : 0.12f);
                        brd = mixColor(b, suc, hovered ? 0.85f : 0.58f);
                        txt = hovered ? 0xFFFFFFFF : mixColor(suc, textPrimary(), 0.22f);
                    }
                    case DANGER -> {
                        fill = mixColor(bg, dng, hovered ? 0.24f : 0.12f);
                        brd = mixColor(b, dng, hovered ? 0.85f : 0.55f);
                        txt = hovered ? 0xFFFFFFFF : mixColor(dng, textPrimary(), 0.22f);
                    }
                    case TAB_ACTIVE, SIDEBAR_ACTIVE -> {
                        fill = raisedBg();
                        brd = mixColor(b, pri, 0.55f);
                        txt = textPrimary();
                    }
                    case TAB_INACTIVE, SIDEBAR_INACTIVE -> {
                        fill = hovered ? mixColor(bg, 0xFFFFFFFF, 0.04f) : 0x00000000;
                        brd = hovered ? b : 0x00000000;
                        txt = hovered ? textPrimary() : textMuted();
                    }
                    case GHOST -> {
                        fill = hovered ? raisedBg() : 0x00000000;
                        brd = hovered ? b : 0x00000000;
                        txt = hovered ? textPrimary() : textMuted();
                    }
                    default -> {
                        fill = hovered ? raisedBg() : bg;
                        brd = hovered ? mixColor(b, 0xFFFFFFFF, 0.14f) : b;
                        txt = hovered ? 0xFFFFFFFF : textPrimary();
                    }
                }
            }

            if ((fill >>> 24) > 0 || (brd >>> 24) > 0) {
                RoundedRectRenderer.card(g, x, y, w, h, btnRadius(), fill, brd);
            }

            Font font = Minecraft.getInstance().font;
            String label = this.getMessage().getString();
            boolean hasCap = (keycap != null && !keycap.isEmpty() && w >= 68);
            int capW = hasCap ? Math.max(14, widthMono(font, keycap) + 8) : 0;

            if (hasCap) {
                int maxTextW = Math.max(8, w - capW - 18);
                label = truncateSans(font, label, maxTextW);
                int tx = x + 9;
                int ty = y + (h - 8) / 2;
                drawBold(g, font, label, tx, ty, txt);

                int capH = Math.max(12, h - 8);
                int capX = x + w - capW - 5;
                int capY = y + (h - capH) / 2;
                int capFill = (style == Style.ACCENT_SOLID) ? 0x2E000000 : sidebarBg();
                int capBrd = (style == Style.ACCENT_SOLID) ? 0x35FFFFFF : border();
                RoundedRectRenderer.card(g, capX, capY, capW, capH, Math.max(2.0f, btnRadius() - 1.0f), capFill, capBrd);
                int cw = widthMono(font, keycap);
                drawMono(g, font, keycap, capX + (capW - cw) / 2, capY + (capH - 7) / 2, txt);
            } else {
                int maxTextW = Math.max(8, w - 12);
                label = truncateSans(font, label, maxTextW);
                int lw = widthSans(font, label);
                int tx = (style == Style.SIDEBAR_ACTIVE || style == Style.SIDEBAR_INACTIVE)
                        ? (x + 10)
                        : (x + (w - lw) / 2);
                int ty = y + (h - 8) / 2;
                drawText(g, font, label, tx, ty, txt);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /**
     * Underline sub-tab with smooth typography and crisp bottom indicator.
     */
    public static class UnderlineTabButton extends AbstractButton {
        private final boolean selected;
        private final int accent;
        private final Runnable onClick;

        public UnderlineTabButton(int x, int y, int w, int h, String label, boolean selected, int accent, Runnable onClick) {
            super(x, y, w, h, Component.literal(label));
            this.selected = selected;
            this.accent = accent;
            this.onClick = onClick;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            if (onClick != null) onClick.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            boolean hovered = this.isHoveredOrFocused();
            int x = this.getX(), y = this.getY(), w = this.getWidth(), h = this.getHeight();
            Font font = Minecraft.getInstance().font;
            String label = truncateSans(font, this.getMessage().getString(), Math.max(10, w - 6));
            int color = selected ? textPrimary() : (hovered ? textPrimary() : textMuted());
            if (selected) {
                int lw = widthBold(font, label);
                drawBold(g, font, label, x + (w - lw) / 2, y + (h - 8) / 2 - 1, color);
                RoundedRectRenderer.fillRounded(g, x + 4, y + h - 2, w - 8, 2, 1.0f, accent);
            } else {
                drawCenteredSans(g, font, label, x + w / 2, y + (h - 8) / 2 - 1, color);
                if (hovered) {
                    RoundedRectRenderer.fillRounded(g, x + 8, y + h - 2, w - 16, 1.5f, 0.75f, border());
                }
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /**
     * Smooth animated pill toggle row (works both standalone as card or flat row inside a group card).
     */
    public static class ToggleCardButton extends AbstractButton {
        private final String title;
        private final String subtitle;
        private final boolean flatRow;
        private boolean state;
        private float animProgress;
        private long lastNano;
        private final Consumer<ToggleCardButton> onToggle;

        public ToggleCardButton(int x, int y, int w, int h, String title, String subtitle, boolean state, Consumer<ToggleCardButton> onToggle) {
            this(x, y, w, h, title, subtitle, state, false, onToggle);
        }

        public ToggleCardButton(int x, int y, int w, int h, String title, String subtitle, boolean state, boolean flatRow, Consumer<ToggleCardButton> onToggle) {
            super(x, y, w, h, Component.literal(title));
            this.title = title;
            this.subtitle = subtitle;
            this.state = state;
            this.flatRow = flatRow;
            this.animProgress = state ? 1.0f : 0.0f;
            this.lastNano = System.nanoTime();
            this.onToggle = onToggle;
        }

        public boolean getState() { return state; }
        public void setState(boolean state) { this.state = state; }

        @Override
        public void onPress(InputWithModifiers input) {
            this.state = !this.state;
            if (onToggle != null) onToggle.accept(this);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            long now = System.nanoTime();
            float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNano) / 1_000_000_000.0f));
            lastNano = now;
            float target = state ? 1.0f : 0.0f;
            float alpha = 1.0f - (float) Math.exp(-16.0f * dt);
            animProgress += (target - animProgress) * alpha;
            if (Math.abs(target - animProgress) < 0.005f) animProgress = target;

            boolean hovered = this.isHoveredOrFocused();
            int x = this.getX(), y = this.getY(), w = this.getWidth(), h = this.getHeight();

            if (flatRow) {
                if (hovered) {
                    RoundedRectRenderer.fillRounded(g, x + 2, y + 1, w - 4, h - 2, btnRadius(), withAlpha(raisedBg(), 180));
                }
            } else {
                int fill = hovered ? raisedBg() : cardBg();
                int brd = hovered ? mixColor(border(), primary(), 0.45f) : border();
                RoundedRectRenderer.card(g, x, y, w, h, btnRadius(), fill, brd);
            }

            Font font = Minecraft.getInstance().font;
            int tx = x + 10;
            int maxW = Math.max(20, w - 48);
            boolean hasSub = (subtitle != null && !subtitle.isEmpty() && h >= 24);
            int titleY = hasSub ? (y + h / 2 - 9) : (y + (h - 8) / 2);
            drawText(g, font, truncateSans(font, title, maxW), tx, titleY, hovered ? 0xFFFFFFFF : textPrimary());
            if (hasSub) {
                drawText(g, font, truncateSans(font, subtitle, maxW), tx, titleY + 10, textMuted());
            }

            // Compact, crisp toggle switch (22x12)
            int pw = 22, ph = 12;
            int px = x + w - pw - 9;
            int py = y + (h - ph) / 2;
            int offTrack = mixColor(shellBg(), border(), 0.90f);
            int trackFill = mixColor(offTrack, primary(), animProgress);
            RoundedRectRenderer.fillRounded(g, px, py, pw, ph, ph * 0.5f, trackFill);

            int knobSize = 8;
            float kx = px + 2 + animProgress * (pw - knobSize - 4);
            float ky = py + 2;
            RoundedRectRenderer.fillRounded(g, kx, ky, knobSize, knobSize, knobSize * 0.5f, 0xFFFFFFFF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }

    /**
     * Concept A track slider:
     * When message contains ": " and width >= 170, renders:
     *   [Label]        [=====(o)-------]     [value]
     * Otherwise renders a sleek compact track slider so narrow modals still look great.
     */
    public abstract static class ModernSlider extends AbstractSliderButton {
        private boolean draggingSlider = false;

        public ModernSlider(int x, int y, int width, int height, Component message, double initialValue) {
            super(x, y, width, height, message, initialValue);
        }

        private boolean isTrackRowLayout() {
            String msg = this.getMessage().getString();
            return this.getWidth() >= 170 && msg.contains(": ");
        }

        private int trackStartX() {
            int x = this.getX();
            int w = this.getWidth();
            return x + Math.max(92, (int) (w * 0.43f));
        }

        private int trackWidth() {
            int w = this.getWidth();
            int pillW = 42;
            return Math.max(44, (this.getX() + w - pillW - 14) - trackStartX());
        }

        private void setFromTrackMouse(double mouseX) {
            int tx = trackStartX();
            int tw = trackWidth();
            double frac = (mouseX - tx) / (double) Math.max(1, tw);
            this.setValue(Math.max(0.0, Math.min(1.0, frac)));
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean isDoubleClick) {
            if (!this.active) return;
            if (isTrackRowLayout()) {
                if (event.x() >= trackStartX() - 8) {
                    this.draggingSlider = true;
                    setFromTrackMouse(event.x());
                }
            } else {
                super.onClick(event, isDoubleClick);
            }
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dx, double dy) {
            if (!this.active) return;
            if (isTrackRowLayout()) {
                if (this.draggingSlider) {
                    setFromTrackMouse(event.x());
                }
            } else {
                super.onDrag(event, dx, dy);
            }
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            this.draggingSlider = false;
            super.onRelease(event);
        }

        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            boolean hovered = this.isHoveredOrFocused();
            int x = this.getX(), y = this.getY(), w = this.getWidth(), h = this.getHeight();
            Font font = Minecraft.getInstance().font;
            String raw = this.getMessage().getString();

            if (isTrackRowLayout()) {
                if (hovered || draggingSlider) {
                    RoundedRectRenderer.fillRounded(g, x + 2, y + 1, w - 4, h - 2, 6.0f, withAlpha(raisedBg(), 140));
                }
                int sep = raw.indexOf(": ");
                String label = raw.substring(0, sep);
                String valStr = raw.substring(sep + 2);

                int tx = trackStartX();
                int tw = trackWidth();
                int maxLabelW = Math.max(24, tx - (x + 16));
                drawText(g, font, truncateSans(font, label, maxLabelW), x + 11, y + (h - 8) / 2,
                        hovered ? 0xFFFFFFFF : textPrimary());

                // Sleek 3.5px rounded track + primary fill + crisp circular knob
                float trackH = 3.5f;
                float trackY = y + (h - trackH) * 0.5f;
                int trackBg = mixColor(shellBg(), border(), 0.90f);
                RoundedRectRenderer.fillRounded(g, tx, trackY, tw, trackH, trackH * 0.5f, trackBg);

                float fillW = (float) (tw * this.value);
                if (fillW > 2.0f) {
                    RoundedRectRenderer.fillRounded(g, tx, trackY, fillW, trackH, trackH * 0.5f, primary());
                }

                float knobSize = (hovered || draggingSlider) ? 9.5f : 8.5f;
                float kx = Math.max(tx - knobSize * 0.25f, Math.min(tx + tw - knobSize * 0.75f, tx + fillW - knobSize * 0.5f));
                float ky = y + (h - knobSize) * 0.5f;
                RoundedRectRenderer.shadowRounded(g, kx, ky + 0.5f, knobSize, knobSize, knobSize * 0.5f, 2.0f, 0x66000000);
                RoundedRectRenderer.fillRounded(g, kx, ky, knobSize, knobSize, knobSize * 0.5f, 0xFFFFFFFF);

                // Recessed right-side mono value pill
                int pillW = Math.max(36, Math.min(54, widthMono(font, valStr) + 12));
                int pillH = 15;
                int pillX = x + w - pillW - 8;
                int pillY = y + (h - pillH) / 2;
                RoundedRectRenderer.card(g, pillX, pillY, pillW, pillH, 4.5f, inputBg(),
                        hovered ? mixColor(border(), primary(), 0.45f) : border());
                int vw = widthMono(font, valStr);
                drawMono(g, font, truncateMono(font, valStr, pillW - 6), pillX + Math.max(3, (pillW - vw) / 2), pillY + 4, textPrimary());
                return;
            }

            // Compact fallback (for narrow modal editors)
            RoundedRectRenderer.card(g, x, y, w, h, 6.0f, hovered ? raisedBg() : cardBg(),
                    hovered ? primary() : border());

            int innerW = Math.max(0, w - 4);
            int fillW = (int) Math.round(innerW * this.value);
            if (fillW > 2) {
                RoundedRectRenderer.fillRounded(g, x + 2, y + 2, fillW, h - 4, 4.0f, withAlpha(primary(), 95));
            }

            int thumbX = x + 2 + Math.max(0, Math.min(innerW - 4, fillW - 2));
            RoundedRectRenderer.fillRounded(g, thumbX, y + 3, 4, h - 6, 2.0f, 0xFFFFFFFF);

            String label = truncateSans(font, raw, Math.max(10, w - 12));
            drawCenteredSans(g, font, label, x + w / 2, y + (h - 8) / 2, textPrimary());
        }
    }

    /**
     * Borderless, Matte Graphite recessed EditBox with smooth TTF rendering, rounded focus ring,
     * optional left magnifying glass icon, and synced outer bounds.
     */
    public static class ModernEditBox extends EditBox {
        private int boxX, boxY;
        private final int boxW, boxH;
        private final int padLeft;
        private final boolean searchIcon;

        public ModernEditBox(Font font, int x, int y, int w, int h, String hintText, boolean searchIcon) {
            super(font, x + (searchIcon ? 22 : 8), y + Math.max(2, (h - 8) / 2),
                    Math.max(20, w - (searchIcon ? 28 : 14)), 10, Component.literal(hintText != null ? hintText : ""));
            this.boxX = x;
            this.boxY = y;
            this.boxW = w;
            this.boxH = h;
            this.padLeft = searchIcon ? 22 : 8;
            this.searchIcon = searchIcon;

            this.setBordered(false);
            this.setTextColor(textPrimary());
            this.setTextColorUneditable(textMuted());
            this.addFormatter((text, offset) -> FormattedCharSequence.forward(
                    text, theme().useSmoothFont ? STYLE_SANS : net.minecraft.network.chat.Style.EMPTY));
            if (hintText != null && !hintText.isEmpty()) {
                net.minecraft.network.chat.Style hs = theme().useSmoothFont
                        ? STYLE_SANS.withColor(textMuted())
                        : net.minecraft.network.chat.Style.EMPTY.withColor(textMuted());
                this.setHint(Component.literal(hintText).withStyle(hs));
            }
        }

        @Override
        public void setX(int x) {
            this.boxX = x;
            super.setX(x + padLeft);
        }

        @Override
        public void setY(int y) {
            this.boxY = y;
            super.setY(y + Math.max(2, (boxH - 8) / 2));
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return this.visible && mouseX >= boxX && mouseY >= boxY && mouseX < boxX + boxW && mouseY < boxY + boxH;
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
            if (!this.visible || !this.active) return false;
            if (isMouseOver(event.x(), event.y())) {
                if (super.isMouseOver(event.x(), event.y())) {
                    return super.mouseClicked(event, isDoubleClick);
                }
                this.setFocused(true);
                this.moveCursorToEnd(false);
                return true;
            }
            return super.mouseClicked(event, isDoubleClick);
        }

        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            if (!this.visible) return;
            boolean focused = this.isFocused();
            boolean hovered = isMouseOver(mouseX, mouseY);
            int brd = focused ? primary() : (hovered ? mixColor(border(), 0xFFFFFFFF, 0.14f) : border());
            RoundedRectRenderer.card(g, boxX, boxY, boxW, boxH, btnRadius(), inputBg(), brd);

            if (searchIcon) {
                int iconCol = focused ? primary() : textMuted();
                int ix = boxX + 8;
                int iy = boxY + (boxH - 8) / 2;
                RoundedRectRenderer.strokeRounded(g, ix, iy, 6.5f, 6.5f, 3.25f, 1.1f, iconCol);
                RoundedRectRenderer.fillRounded(g, ix + 5.2f, iy + 5.2f, 2.8f, 1.3f, 0.6f, iconCol);
            }

            super.extractWidgetRenderState(g, mouseX, mouseY, delta);
        }
    }
}
