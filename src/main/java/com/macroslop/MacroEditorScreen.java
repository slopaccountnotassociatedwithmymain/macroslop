package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Collections;

public class MacroEditorScreen extends Screen {
    private static final int ROW_H = 24;
    private static final int SCROLLBAR_W = 6;

    private final Screen parent;
    private final MacroslopConfig config;
    private final com.macroslop.config.Macro macro;
    private int scrollOffset = 0;
    private boolean draggingScrollbar = false;

    private int shellX, shellY, shellW, shellH;
    private int panelWidth, left;
    private int listTop, visibleRows;
    private int trackX, trackY, trackH;

    public MacroEditorScreen(Screen parent, com.macroslop.config.Macro macro) {
        super(Component.literal("Edit Macro"));
        this.parent = parent;
        this.config = MacroslopClient.getConfig();
        this.macro = macro;
    }

    private int maxScroll() {
        return Math.max(0, macro.steps.size() - visibleRows);
    }

    private boolean hasScrollbar() {
        return macro.steps.size() > visibleRows;
    }

    private String linkedPresetLabel() {
        if (macro.linkedPresetIndex < 0 || macro.linkedPresetIndex >= config.presets.size()) {
            return "Preset: None";
        }
        String name = config.presets.get(macro.linkedPresetIndex).name;
        if (name.length() > 14) name = name.substring(0, 14) + "…";
        return "Preset: " + name;
    }

    @Override
    protected void init() {
        macro.normalize(1);
        if (macro.linkedPresetIndex >= config.presets.size()) {
            macro.linkedPresetIndex = -1;
        }

        panelWidth = config.uiSize.panelWidth(this.width);
        shellW = panelWidth + 24;
        shellH = Math.max(250, config.uiSize.panelHeight(this.height) + 18);
        shellH = Math.min(shellH, this.height - 16);
        shellX = (this.width - shellW) / 2;
        shellY = (this.height - shellH) / 2;
        left = shellX + 12;

        // Top-right × close button
        this.addRenderableWidget(ModernUi.button(
                shellX + shellW - 28, shellY + 11, 18, 18, "×", ModernUi.Style.GHOST, this::onClose));

        // Row 1: Name box + Loop + AutoLock + Copy JSON
        int y = shellY + 46;
        int loopW = 70;
        int lockW = 88;
        int copyW = 68;
        int nameW = Math.max(84, panelWidth - loopW - lockW - copyW - 15);

        EditBox nameBox = ModernUi.editBox(this.font, left, y, nameW, 20, "Macro Name", false);
        nameBox.setMaxLength(28);
        nameBox.setValue(macro.name);
        nameBox.setResponder(v -> macro.name = v);
        this.addRenderableWidget(nameBox);

        int loopX = left + nameW + 5;
        this.addRenderableWidget(ModernUi.button(
                loopX, y, loopW, 20,
                "Loop: " + (macro.loop ? "ON" : "OFF"),
                macro.loop ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT,
                btn -> {
                    macro.loop = !macro.loop;
                    btn.setLabel("Loop: " + (macro.loop ? "ON" : "OFF"));
                    btn.setStyle(macro.loop ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT);
                    config.save();
                }));

        int lockX = loopX + loopW + 5;
        this.addRenderableWidget(ModernUi.button(
                lockX, y, lockW, 20,
                "AutoLock: " + (macro.autoLockMouse ? "ON" : "OFF"),
                macro.autoLockMouse ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                btn -> {
                    macro.autoLockMouse = !macro.autoLockMouse;
                    btn.setLabel("AutoLock: " + (macro.autoLockMouse ? "ON" : "OFF"));
                    btn.setStyle(macro.autoLockMouse ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                    config.save();
                }));

        int copyX = lockX + lockW + 5;
        this.addRenderableWidget(ModernUi.button(
                copyX, y, (left + panelWidth) - copyX, 20, "Copy JSON", ModernUi.Style.DEFAULT,
                btn -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.keyboardHandler.setClipboard(macro.toJson());
                        btn.setLabel("Copied!");
                    }
                }));

        // Row 2: Linked Preset + Whole-Macro Timing Jitter
        y += 25;
        int presetW = 148;
        this.addRenderableWidget(ModernUi.button(
                left, y, presetW, 20, linkedPresetLabel(),
                macro.linkedPresetIndex >= 0 ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                btn -> {
                    macro.linkedPresetIndex++;
                    if (macro.linkedPresetIndex >= config.presets.size()) {
                        macro.linkedPresetIndex = -1;
                    }
                    btn.setLabel(linkedPresetLabel());
                    btn.setStyle(macro.linkedPresetIndex >= 0 ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                    config.save();
                }));

        int jitX = left + presetW + 6;
        int jitBtnW = macro.jitterEnabled ? 132 : (panelWidth - presetW - 6);
        this.addRenderableWidget(ModernUi.button(
                jitX, y, jitBtnW, 20,
                "Macro Jitter: " + (macro.jitterEnabled ? "ON" : "OFF"),
                macro.jitterEnabled ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                () -> {
                    macro.jitterEnabled = !macro.jitterEnabled;
                    config.save();
                    this.rebuildWidgets();
                }));

        if (macro.jitterEnabled) {
            int remW = panelWidth - presetW - 6 - jitBtnW - 12;
            int boxW = Math.max(44, remW / 2);
            int minX = jitX + jitBtnW + 6;
            int maxX = minX + boxW + 6;

            EditBox minBox = ModernUi.editBox(this.font, minX, y, boxW, 20, "Min ms", false);
            minBox.setMaxLength(5);
            minBox.setValue(String.valueOf(macro.jitterMinMs));
            minBox.setResponder(v -> {
                Integer p = parseIntSafe(v);
                if (p != null) {
                    macro.jitterMinMs = Math.max(0, Math.min(10_000, p));
                    if (macro.jitterMaxMs < macro.jitterMinMs) macro.jitterMaxMs = macro.jitterMinMs;
                }
            });
            this.addRenderableWidget(minBox);

            EditBox maxBox = ModernUi.editBox(this.font, maxX, y, (left + panelWidth) - maxX, 20, "Max ms", false);
            maxBox.setMaxLength(5);
            maxBox.setValue(String.valueOf(macro.jitterMaxMs));
            maxBox.setResponder(v -> {
                Integer p = parseIntSafe(v);
                if (p != null) {
                    macro.jitterMaxMs = Math.max(macro.jitterMinMs, Math.min(10_000, p));
                }
            });
            this.addRenderableWidget(maxBox);
        }

        // Scrollable step viewport
        listTop = y + 27;
        int bottomY = shellY + shellH - 28;
        int availH = Math.max(ROW_H * 4, bottomY - listTop - 6);
        visibleRows = Math.max(4, availH / ROW_H);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll());

        boolean showBar = hasScrollbar();
        trackX = left + panelWidth - SCROLLBAR_W;
        trackY = listTop;
        trackH = visibleRows * ROW_H - 4;
        int rightEdge = showBar ? (trackX - 5) : (left + panelWidth);

        int startIdx = scrollOffset;
        int endIdx = Math.min(macro.steps.size(), startIdx + visibleRows);

        int runW = 18;
        int onStartW = 28;
        int dupW = 24;
        int editW = 30;
        int moveW = 16;
        int delW = 16;
        int gap = 2;

        for (int i = startIdx; i < endIdx; i++) {
            final int idx = i;
            com.macroslop.config.MacroStep step = macro.steps.get(i);
            int rowY = listTop + (i - startIdx) * ROW_H;

            int delX = rightEdge - delW;
            int downX = delX - gap - moveW;
            int upX = downX - gap - moveW;
            int editX = upX - gap - editW;
            int dupX = editX - gap - dupW;
            int onStartX = dupX - gap - onStartW;
            int runX = onStartX - gap - runW;

            this.addRenderableWidget(ModernUi.button(runX, rowY, runW, 20, "▶", ModernUi.Style.SUCCESS, () -> {
                int macroIdx = config.macros.indexOf(macro);
                if (macroIdx >= 0) {
                    config.save();
                    if (this.minecraft != null) this.minecraft.gui.setScreen(null);
                    MacroslopClient.getMacroController().startAtStep(macroIdx, idx, config);
                }
            }));

            boolean stepOnStart = step.onStartAction != null && step.onStartAction.enabled;
            this.addRenderableWidget(ModernUi.button(
                    onStartX, rowY, onStartW, 20,
                    stepOnStart ? "On▶*" : "On▶",
                    stepOnStart ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                    () -> Minecraft.getInstance().gui.setScreen(new StartFromActionScreen(this, step, idx + 1))));

            this.addRenderableWidget(ModernUi.button(dupX, rowY, dupW, 20, "Dup", ModernUi.Style.DEFAULT, () -> {
                com.macroslop.config.MacroStep clone = step.copy();
                if (clone != null) {
                    macro.steps.add(idx + 1, clone);
                    config.save();
                    this.rebuildWidgets();
                }
            }));

            this.addRenderableWidget(ModernUi.button(editX, rowY, editW, 20, "Edit", ModernUi.Style.PRIMARY, () ->
                    Minecraft.getInstance().gui.setScreen(new MacroStepEditorScreen(this, step, idx + 1))));

            ModernUi.ModernButton upBtn = ModernUi.button(upX, rowY, moveW, 20, "↑", ModernUi.Style.DEFAULT, () -> {
                if (idx > 0) {
                    Collections.swap(macro.steps, idx, idx - 1);
                    if (idx - 1 < scrollOffset) scrollOffset = idx - 1;
                    config.save();
                    this.rebuildWidgets();
                }
            });
            upBtn.active = idx > 0;
            this.addRenderableWidget(upBtn);

            ModernUi.ModernButton downBtn = ModernUi.button(downX, rowY, moveW, 20, "↓", ModernUi.Style.DEFAULT, () -> {
                if (idx < macro.steps.size() - 1) {
                    Collections.swap(macro.steps, idx, idx + 1);
                    if (idx + 1 >= scrollOffset + visibleRows) scrollOffset = idx + 2 - visibleRows;
                    config.save();
                    this.rebuildWidgets();
                }
            });
            downBtn.active = idx < macro.steps.size() - 1;
            this.addRenderableWidget(downBtn);

            this.addRenderableWidget(ModernUi.button(delX, rowY, delW, 20, "×", ModernUi.Style.DANGER, () -> {
                macro.steps.remove(idx);
                config.save();
                this.rebuildWidgets();
            }));
        }

        // Bottom bar
        this.addRenderableWidget(ModernUi.button(left, bottomY, 62, 20, "+ Step", ModernUi.Style.SUCCESS, () -> {
            com.macroslop.config.MacroStep ns = com.macroslop.config.MacroStep.holdKeys(1000);
            macro.steps.add(ns);
            config.save();
            scrollOffset = Math.max(0, macro.steps.size() - visibleRows);
            Minecraft.getInstance().gui.setScreen(new MacroStepEditorScreen(this, ns));
        }));

        this.addRenderableWidget(ModernUi.button(left + 66, bottomY, 62, 20, "+ Loop", ModernUi.Style.PRIMARY, () -> {
            com.macroslop.config.MacroStep start = new com.macroslop.config.MacroStep();
            start.type = com.macroslop.config.StepType.WHILE_START;
            start.loopCondition = com.macroslop.config.LoopCondition.ABOVE_Y;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                start.condY = Math.floor(mc.player.getY());
            }
            com.macroslop.config.MacroStep end = new com.macroslop.config.MacroStep();
            end.type = com.macroslop.config.StepType.WHILE_END;
            macro.steps.add(start);
            macro.steps.add(end);
            config.save();
            scrollOffset = Math.max(0, macro.steps.size() - visibleRows);
            Minecraft.getInstance().gui.setScreen(new MacroStepEditorScreen(this, start));
        }));

        boolean onStartEnabled = macro.startFromAction != null && macro.startFromAction.enabled;
        this.addRenderableWidget(ModernUi.button(
                left + 132, bottomY, 92, 20,
                "On Start: " + (onStartEnabled ? "ON" : "OFF"),
                onStartEnabled ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                () -> Minecraft.getInstance().gui.setScreen(new StartFromActionScreen(this, macro))));

        this.addRenderableWidget(ModernUi.button(
                left + 228, bottomY, 88, 20,
                "Size: " + config.uiSize.displayName,
                ModernUi.Style.DEFAULT,
                () -> {
                    config.uiSize = config.uiSize.next();
                    config.save();
                    this.rebuildWidgets();
                }));

        this.addRenderableWidget(ModernUi.button(
                left + panelWidth - 96, bottomY, 96, 20, "Save & Back", ModernUi.Style.DEFAULT, this::onClose));
    }

    private int computeIndentDepth(int index) {
        int depth = 0;
        for (int i = 0; i < index; i++) {
            com.macroslop.config.StepType t = macro.steps.get(i).type;
            if (t == com.macroslop.config.StepType.WHILE_START) depth++;
            else if (t == com.macroslop.config.StepType.WHILE_END) depth = Math.max(0, depth - 1);
        }
        if (index < macro.steps.size() && macro.steps.get(index).type == com.macroslop.config.StepType.WHILE_END) {
            depth = Math.max(0, depth - 1);
        }
        return depth;
    }

    private int getThumbHeight() {
        if (!hasScrollbar()) return trackH;
        return Math.max(18, (int) Math.round((double) trackH * visibleRows / macro.steps.size()));
    }

    private int getThumbY() {
        int maxS = maxScroll();
        if (maxS <= 0) return trackY;
        int thumbH = getThumbHeight();
        return trackY + (int) Math.round((trackH - thumbH) * ((double) scrollOffset / maxS));
    }

    private void updateScrollFromMouseY(double mouseY) {
        int maxS = maxScroll();
        if (maxS <= 0) return;
        int thumbH = getThumbHeight();
        double usable = Math.max(1.0, trackH - thumbH);
        double ratio = Mth.clamp((mouseY - trackY - thumbH / 2.0) / usable, 0.0, 1.0);
        int next = (int) Math.round(ratio * maxS);
        if (next != scrollOffset) {
            scrollOffset = next;
            this.rebuildWidgets();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (hasScrollbar() && mouseX >= left && mouseX <= left + panelWidth
                && mouseY >= listTop && mouseY <= listTop + visibleRows * ROW_H) {
            int delta = scrollY > 0 ? -1 : 1;
            int next = Mth.clamp(scrollOffset + delta, 0, maxScroll());
            if (next != scrollOffset) {
                scrollOffset = next;
                this.rebuildWidgets();
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == 0 && hasScrollbar()
                && event.x() >= trackX - 3 && event.x() <= trackX + SCROLLBAR_W + 3
                && event.y() >= trackY && event.y() <= trackY + trackH) {
            draggingScrollbar = true;
            updateScrollFromMouseY(event.y());
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (draggingScrollbar) {
            updateScrollFromMouseY(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int startNum = macro.steps.isEmpty() ? 0 : (scrollOffset + 1);
        int endNum = Math.min(macro.steps.size(), scrollOffset + visibleRows);
        String rangeText = macro.steps.isEmpty() ? "0 Steps" : ("Steps " + startNum + "-" + endNum + " of " + macro.steps.size());
        String rightPill = macro.jitterEnabled
                ? ("+" + macro.jitterMinMs + ".." + macro.jitterMaxMs + "ms")
                : (macro.loop ? "LOOP" : "ONE-SHOT");

        ModernUi.drawShell(graphics, this.font, this.width, this.height,
                shellX, shellY, shellW, shellH, "Macro Editor", rangeText, rightPill, ModernUi.secondary());

        super.extractRenderState(graphics, mouseX, mouseY, delta);

        boolean showBar = hasScrollbar();
        int rightEdge = showBar ? (trackX - 5) : (left + panelWidth);
        int infoW = Math.max(80, rightEdge - left - 166);

        int startIdx = scrollOffset;
        int endIdx = Math.min(macro.steps.size(), startIdx + visibleRows);

        if (macro.steps.isEmpty()) {
            ModernUi.drawText(graphics, this.font, "No steps yet. Click '+ Step' or '+ Loop' below.", left + 4, listTop + 6, ModernUi.textMuted());
        } else {
            for (int i = startIdx; i < endIdx; i++) {
                com.macroslop.config.MacroStep s = macro.steps.get(i);
                int rowY = listTop + (i - startIdx) * ROW_H;
                int depth = computeIndentDepth(i);
                boolean isLoopBlock = (s.type == com.macroslop.config.StepType.WHILE_START || s.type == com.macroslop.config.StepType.WHILE_END);
                boolean isEvent = (s.type == com.macroslop.config.StepType.WAIT_EVENT);

                if (isLoopBlock) {
                    ModernUi.drawAccentCard(graphics, left, rowY, infoW, 20,
                            ModernUi.mixColor(ModernUi.cardBg(), ModernUi.primary(), 0.14f),
                            ModernUi.mixColor(ModernUi.border(), ModernUi.primary(), 0.55f),
                            ModernUi.primary());
                } else if (isEvent) {
                    ModernUi.drawAccentCard(graphics, left, rowY, infoW, 20,
                            ModernUi.mixColor(ModernUi.cardBg(), ModernUi.PURPLE, 0.14f),
                            ModernUi.mixColor(ModernUi.border(), ModernUi.PURPLE, 0.55f),
                            ModernUi.PURPLE);
                } else {
                    ModernUi.drawRoundedBox(graphics, left, rowY, infoW, 20, ModernUi.cardBg(), ModernUi.border());
                }

                String indent = depth > 0 ? "  ".repeat(Math.min(3, depth)) + "↳ " : "";
                String line = (i + 1) + ". " + indent + s.formatSummary();
                int maxW = Math.max(40, infoW - 14);
                if (this.font.width(line) > maxW) {
                    line = this.font.plainSubstrByWidth(line, Math.max(10, maxW - 6)) + "…";
                }
                ModernUi.drawText(graphics, this.font, line, left + 7, rowY + 6, isLoopBlock ? ModernUi.primary() : ModernUi.textPrimary());
            }
        }

        if (showBar) {
            int thumbH = getThumbHeight();
            int thumbY = getThumbY();
            boolean hoverBar = mouseX >= trackX - 2 && mouseX <= trackX + SCROLLBAR_W + 2
                    && mouseY >= trackY && mouseY <= trackY + trackH;
            RoundedRectRenderer.card(graphics, trackX, trackY, SCROLLBAR_W, trackH, 3.0f,
                    ModernUi.withAlpha(ModernUi.cardBg(), 190), ModernUi.border());
            int thumbColor = (draggingScrollbar || hoverBar) ? ModernUi.primary() : ModernUi.secondary();
            RoundedRectRenderer.fillRounded(graphics, trackX + 1, thumbY, SCROLLBAR_W - 2, thumbH, 2.0f, thumbColor);
        }
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    private static Integer parseIntSafe(String s) {
        try {
            if (s == null || s.isBlank()) return null;
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
