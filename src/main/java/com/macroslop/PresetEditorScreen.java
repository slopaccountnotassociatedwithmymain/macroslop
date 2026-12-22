package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;

public class PresetEditorScreen extends Screen {
    private final Screen parent;
    private final MacroslopConfig config;
    private final com.macroslop.config.Preset preset;
    private boolean editingAlt = false;

    private int shellX, shellY, shellW, shellH;
    private int left, panelWidth;

    public PresetEditorScreen(Screen parent, com.macroslop.config.Preset preset) {
        super(Component.literal("Edit Preset"));
        this.parent = parent;
        this.config = MacroslopClient.getConfig();
        this.preset = preset;
    }

    @Override
    protected void init() {
        panelWidth = config.uiSize.panelWidth(this.width);
        shellW = panelWidth + 24;
        shellH = Math.min(274, this.height - 18);
        shellX = (this.width - shellW) / 2;
        shellY = (this.height - shellH) / 2;
        left = shellX + 12;

        // Top-right × close button
        this.addRenderableWidget(ModernUi.button(
                shellX + shellW - 28, shellY + 11, 18, 18, "×", ModernUi.Style.GHOST, this::onClose));

        // Row 1: Name box + Alt Form Enable toggle
        int y = shellY + 46;
        int nameW = panelWidth - 146;
        EditBox nameBox = ModernUi.editBox(this.font, left, y, nameW, 20, "Preset Name", false);
        nameBox.setMaxLength(28);
        nameBox.setValue(preset.name);
        nameBox.setResponder(v -> preset.name = v);
        this.addRenderableWidget(nameBox);

        this.addRenderableWidget(ModernUi.button(
                left + nameW + 6, y, 140, 20,
                "Alt Form: " + (preset.hasAltForm ? "ON" : "OFF"),
                preset.hasAltForm ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                () -> {
                    preset.hasAltForm = !preset.hasAltForm;
                    if (!preset.hasAltForm) editingAlt = false;
                    config.save();
                    this.rebuildWidgets();
                }));

        // Row 2: Primary / Alt Form tabs
        y += 26;
        int tabW = (panelWidth - 6) / 2;
        this.addRenderableWidget(ModernUi.button(
                left, y, tabW, 20, "Primary Form",
                !editingAlt ? ModernUi.Style.TAB_ACTIVE : ModernUi.Style.TAB_INACTIVE,
                () -> {
                    editingAlt = false;
                    this.rebuildWidgets();
                }));

        ModernUi.ModernButton altTab = ModernUi.button(
                left + tabW + 6, y, panelWidth - tabW - 6, 20,
                preset.hasAltForm ? "Alternative Form" : "Alternative Form (Off)",
                editingAlt ? ModernUi.Style.TAB_ACTIVE : ModernUi.Style.TAB_INACTIVE,
                () -> {
                    if (preset.hasAltForm) {
                        editingAlt = true;
                        this.rebuildWidgets();
                    }
                });
        altTab.active = preset.hasAltForm;
        this.addRenderableWidget(altTab);

        // Row 3: Angle & Mode controls
        y += 32;
        float curYaw = editingAlt ? preset.alt.yaw : preset.yaw;
        float curPitch = editingAlt ? preset.alt.pitch : preset.pitch;
        com.macroslop.config.RotationMode curMode = editingAlt ? preset.alt.mode : preset.mode;

        EditBox pitchBox = ModernUi.editBox(this.font, left, y, 74, 20, "Pitch", false);
        pitchBox.setMaxLength(10);
        pitchBox.setValue(formatAngle(curPitch));
        pitchBox.setResponder(val -> {
            Float p = parseFloatSafe(val);
            if (p != null) {
                float clamped = Mth.clamp(p, -90.0f, 90.0f);
                if (editingAlt) preset.alt.pitch = clamped;
                else preset.pitch = clamped;
            }
        });
        this.addRenderableWidget(pitchBox);

        EditBox yawBox = ModernUi.editBox(this.font, left + 80, y, 74, 20, "Yaw", false);
        yawBox.setMaxLength(10);
        yawBox.setValue(formatAngle(curYaw));
        yawBox.setResponder(val -> {
            Float p = parseFloatSafe(val);
            if (p != null) {
                if (editingAlt) preset.alt.yaw = p;
                else preset.yaw = p;
            }
        });
        this.addRenderableWidget(yawBox);

        this.addRenderableWidget(ModernUi.button(
                left + 160, y, 114, 20, "Mode: " + curMode.displayName, ModernUi.Style.DEFAULT,
                btn -> {
                    com.macroslop.config.RotationMode next = (editingAlt ? preset.alt.mode : preset.mode).next();
                    if (editingAlt) preset.alt.mode = next;
                    else preset.mode = next;
                    btn.setLabel("Mode: " + next.displayName);
                    config.save();
                }));

        this.addRenderableWidget(ModernUi.button(
                left + 280, y, panelWidth - 280, 20, "Use Current View", ModernUi.Style.PRIMARY,
                () -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null) {
                        float py = Mth.wrapDegrees(mc.player.getYRot());
                        float pp = Mth.clamp(mc.player.getXRot(), -90.0f, 90.0f);
                        if (editingAlt) {
                            preset.alt.yaw = py;
                            preset.alt.pitch = pp;
                        } else {
                            preset.yaw = py;
                            preset.pitch = pp;
                        }
                        pitchBox.setValue(formatAngle(pp));
                        yawBox.setValue(formatAngle(py));
                        config.save();
                    }
                }));

        // 3x3 Held Keys grid
        y += 34;
        int colW = (panelWidth - 12) / 3;
        int gap = 6;
        KeyHolderController.HoldableKey[] keys = {
                KeyHolderController.HoldableKey.FORWARD, KeyHolderController.HoldableKey.BACK, KeyHolderController.HoldableKey.JUMP,
                KeyHolderController.HoldableKey.LEFT, KeyHolderController.HoldableKey.RIGHT, KeyHolderController.HoldableKey.SNEAK,
                KeyHolderController.HoldableKey.ATTACK, KeyHolderController.HoldableKey.USE, KeyHolderController.HoldableKey.SPRINT
        };

        for (int i = 0; i < keys.length; i++) {
            final KeyHolderController.HoldableKey hk = keys[i];
            int col = i % 3;
            int row = i / 3;
            int bx = left + col * (colW + gap);
            int by = y + row * 24;

            boolean enabled = hasKey(hk);
            this.addRenderableWidget(ModernUi.button(
                    bx, by, colW, 20,
                    hk.label + " (" + hk.shortLabel + "): " + (enabled ? "ON" : "OFF"),
                    enabled ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT,
                    btn -> {
                        boolean next = !hasKey(hk);
                        setKey(hk, next);
                        btn.setLabel(hk.label + " (" + hk.shortLabel + "): " + (next ? "ON" : "OFF"));
                        btn.setStyle(next ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT);
                        config.save();
                    }));
        }

        int bottomY = shellY + shellH - 28;
        this.addRenderableWidget(ModernUi.button(
                this.width / 2 - 70, bottomY, 140, 20, "Save & Back", ModernUi.Style.PRIMARY, this::onClose));
    }

    private boolean hasKey(KeyHolderController.HoldableKey hk) {
        if (editingAlt) return preset.alt.hasKey(hk);
        return preset.heldKeys != null && preset.heldKeys.contains(hk.name());
    }

    private void setKey(KeyHolderController.HoldableKey hk, boolean enabled) {
        if (editingAlt) {
            preset.alt.setKey(hk, enabled);
        } else {
            if (preset.heldKeys == null) preset.heldKeys = new java.util.ArrayList<>();
            if (enabled) {
                if (!preset.heldKeys.contains(hk.name())) preset.heldKeys.add(hk.name());
            } else {
                preset.heldKeys.remove(hk.name());
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int accent = editingAlt ? ModernUi.AMBER : ModernUi.primary();
        ModernUi.drawShell(graphics, this.font, this.width, this.height,
                shellX, shellY, shellW, shellH,
                "Preset Editor", editingAlt ? "Editing Alternative Form" : "Editing Primary Form",
                editingAlt ? "ALT" : "MAIN", accent);

        super.extractRenderState(graphics, mouseX, mouseY, delta);

        int angleLabelY = shellY + 94;
        ModernUi.drawText(graphics, this.font, "Pitch", left, angleLabelY, ModernUi.textMuted());
        ModernUi.drawText(graphics, this.font, "Yaw", left + 80, angleLabelY, ModernUi.textMuted());

        int keysLabelY = shellY + 128;
        graphics.text(this.font, Component.literal("Held Keys for " + (editingAlt ? "Alternative Form:" : "Primary Form:")),
                left, keysLabelY, ModernUi.textMuted(), false);
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    private static String formatAngle(float angle) {
        return String.format(Locale.ROOT, "%.1f", angle);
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
