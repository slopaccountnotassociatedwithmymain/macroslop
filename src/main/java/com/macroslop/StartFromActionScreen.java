package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;

public class StartFromActionScreen extends Screen {
    private final Screen parent;
    private final MacroslopConfig config;
    private final com.macroslop.config.StartFromAction action;
    private final String titleText;
    private final String subtitleText;

    private int shellX, shellY, shellW, shellH;
    private int left, panelWidth;

    public StartFromActionScreen(Screen parent, com.macroslop.config.Macro macro) {
        super(Component.literal("Default On Start"));
        this.parent = parent;
        this.config = MacroslopClient.getConfig();
        if (macro.startFromAction == null) macro.startFromAction = new com.macroslop.config.StartFromAction();
        this.action = macro.startFromAction;
        this.titleText = "Default On Start";
        this.subtitleText = "Fallback setup when a step has no custom On Start";
    }

    public StartFromActionScreen(Screen parent, com.macroslop.config.MacroStep step, int stepNumber) {
        super(Component.literal("On Start: Step " + stepNumber));
        this.parent = parent;
        this.config = MacroslopClient.getConfig();
        if (step.onStartAction == null) step.onStartAction = new com.macroslop.config.StartFromAction();
        this.action = step.onStartAction;
        this.titleText = "On Start: Step #" + stepNumber;
        this.subtitleText = step.formatSummary();
    }

    private String slotLabel() {
        return action.hotbarSlot < 0 ? "Hotbar Slot: Keep" : ("Hotbar Slot: " + (action.hotbarSlot + 1));
    }

    private String formLabel() {
        return switch (action.presetForm) {
            case 1 -> "Preset Form: Primary";
            case 2 -> "Preset Form: Alt";
            default -> "Preset Form: Keep";
        };
    }

    @Override
    protected void init() {
        action.normalize();

        panelWidth = config.uiSize.panelWidth(this.width);
        shellW = panelWidth + 24;
        shellH = 224;
        shellX = (this.width - shellW) / 2;
        shellY = (this.height - shellH) / 2;
        left = shellX + 12;

        this.addRenderableWidget(ModernUi.button(
                shellX + shellW - 28, shellY + 11, 18, 18, "×", ModernUi.Style.GHOST, this::onClose));

        // Row 1: Master Enable toggle
        int y = shellY + 46;
        this.addRenderableWidget(ModernUi.button(
                left, y, panelWidth, 20,
                "Run Setup When Starting From Step (▶): " + (action.enabled ? "ON" : "OFF"),
                action.enabled ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT,
                () -> {
                    action.enabled = !action.enabled;
                    config.save();
                    this.rebuildWidgets();
                }));

        // Row 2: Rotate toggle + Pitch + Yaw + Use Current View
        y += 30;
        int rotW = 104;
        int boxW = 68;
        int gap = 5;
        this.addRenderableWidget(ModernUi.button(
                left, y, rotW, 20,
                "Rotate: " + (action.doRotate ? "ON" : "OFF"),
                action.doRotate ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                () -> {
                    action.doRotate = !action.doRotate;
                    config.save();
                    this.rebuildWidgets();
                }));

        EditBox pitchBox = ModernUi.editBox(this.font, left + rotW + gap, y, boxW, 20, "Pitch", false);
        pitchBox.setMaxLength(10);
        pitchBox.setValue(String.format(Locale.ROOT, "%.1f", action.pitch));
        pitchBox.setResponder(v -> {
            Float p = parseFloatSafe(v);
            if (p != null) action.pitch = Mth.clamp(p, -90.0f, 90.0f);
        });
        this.addRenderableWidget(pitchBox);

        EditBox yawBox = ModernUi.editBox(this.font, left + rotW + gap * 2 + boxW, y, boxW, 20, "Yaw", false);
        yawBox.setMaxLength(10);
        yawBox.setValue(String.format(Locale.ROOT, "%.1f", action.yaw));
        yawBox.setResponder(v -> {
            Float p = parseFloatSafe(v);
            if (p != null) action.yaw = p;
        });
        this.addRenderableWidget(yawBox);

        int useX = left + rotW + gap * 3 + boxW * 2;
        this.addRenderableWidget(ModernUi.button(
                useX, y, (left + panelWidth) - useX, 20, "Use Current View", ModernUi.Style.PRIMARY,
                () -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null) {
                        action.pitch = Mth.clamp(mc.player.getXRot(), -90.0f, 90.0f);
                        action.yaw = Mth.wrapDegrees(mc.player.getYRot());
                        action.doRotate = true;
                        pitchBox.setValue(String.format(Locale.ROOT, "%.1f", action.pitch));
                        yawBox.setValue(String.format(Locale.ROOT, "%.1f", action.yaw));
                        config.save();
                        this.rebuildWidgets();
                    }
                }));

        // Row 3: Hotbar Slot + Preset Form
        y += 28;
        int halfW = (panelWidth - 6) / 2;
        this.addRenderableWidget(ModernUi.button(
                left, y, halfW, 20, slotLabel(),
                action.hotbarSlot >= 0 ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                btn -> {
                    action.hotbarSlot = (action.hotbarSlot >= 8) ? -1 : (action.hotbarSlot + 1);
                    btn.setLabel(slotLabel());
                    btn.setStyle(action.hotbarSlot >= 0 ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                    config.save();
                }));

        this.addRenderableWidget(ModernUi.button(
                left + halfW + 6, y, panelWidth - halfW - 6, 20, formLabel(),
                action.presetForm > 0 ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                btn -> {
                    action.presetForm = (action.presetForm + 1) % 3;
                    btn.setLabel(formLabel());
                    btn.setStyle(action.presetForm > 0 ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                    config.save();
                }));

        // Row 4: Optional Command
        y += 34;
        EditBox cmdBox = ModernUi.editBox(this.font, left, y, panelWidth, 20, "Optional /command or chat", false);
        cmdBox.setMaxLength(256);
        cmdBox.setValue(action.command);
        cmdBox.setResponder(v -> action.command = v);
        this.addRenderableWidget(cmdBox);

        int bottomY = shellY + shellH - 28;
        this.addRenderableWidget(ModernUi.button(
                this.width / 2 - 70, bottomY, 140, 20, "Save & Back", ModernUi.Style.PRIMARY, this::onClose));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        String sub = subtitleText;
        int maxSubW = Math.max(80, shellW - 150);
        if (this.font.width(sub) > maxSubW) {
            sub = this.font.plainSubstrByWidth(sub, maxSubW - 6) + "…";
        }
        ModernUi.drawShell(graphics, this.font, this.width, this.height,
                shellX, shellY, shellW, shellH,
                titleText, sub,
                action.enabled ? "ENABLED" : "OFF", ModernUi.secondary());

        super.extractRenderState(graphics, mouseX, mouseY, delta);

        ModernUi.drawText(graphics, this.font, "Pitch", left + 109, shellY + 67, ModernUi.textMuted());
        ModernUi.drawText(graphics, this.font, "Yaw", left + 182, shellY + 67, ModernUi.textMuted());
        graphics.text(this.font, Component.literal("Optional command / chat to send (leave blank to skip):"),
                left, shellY + 128, ModernUi.textMuted(), false);
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    private static Float parseFloatSafe(String s) {
        try {
            if (s == null || s.isBlank() || s.equals("-") || s.equals(".")) return null;
            return Float.parseFloat(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
