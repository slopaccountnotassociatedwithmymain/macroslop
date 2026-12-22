package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;

public class MacroStepEditorScreen extends Screen {
    private final Screen parent;
    private final MacroslopConfig config;
    private final com.macroslop.config.MacroStep step;
    private final int stepNumber;

    private int shellX, shellY, shellW, shellH;
    private int left, panelWidth;

    public MacroStepEditorScreen(Screen parent, com.macroslop.config.MacroStep step) {
        this(parent, step, 0);
    }

    public MacroStepEditorScreen(Screen parent, com.macroslop.config.MacroStep step, int stepNumber) {
        super(Component.literal("Edit Macro Step"));
        this.parent = parent;
        this.config = MacroslopClient.getConfig();
        this.step = step;
        this.stepNumber = stepNumber;
    }

    private boolean usesDuration() {
        return step.type == com.macroslop.config.StepType.HOLD_KEYS
                || step.type == com.macroslop.config.StepType.WAIT
                || step.type == com.macroslop.config.StepType.ROTATE;
    }

    private boolean usesTimeout() {
        return step.type == com.macroslop.config.StepType.HOLD_UNTIL_WALL
                || step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS
                || step.type == com.macroslop.config.StepType.WAIT_UNTIL_POS
                || step.type == com.macroslop.config.StepType.HOLD_UNTIL_DELTA
                || step.type == com.macroslop.config.StepType.WAIT_EVENT;
    }

    @Override
    protected void init() {
        step.normalize();

        panelWidth = config.uiSize.panelWidth(this.width);
        shellW = panelWidth + 24;
        shellH = Math.min(276, this.height - 16);
        shellX = (this.width - shellW) / 2;
        shellY = (this.height - shellH) / 2;
        left = shellX + 12;

        this.addRenderableWidget(ModernUi.button(
                shellX + shellW - 28, shellY + 11, 18, 18, "×", ModernUi.Style.GHOST, this::onClose));

        // Row 1: Step Type + optional Duration (ms) or Timeout (s)
        int y = shellY + 48;
        boolean hasSideBox = usesDuration() || usesTimeout();
        int typeW = hasSideBox ? (panelWidth - 130) : panelWidth;
        this.addRenderableWidget(ModernUi.button(
                left, y, typeW, 20, "Action: " + step.type.displayName, ModernUi.Style.PRIMARY,
                () -> {
                    step.type = step.type.next();
                    config.save();
                    this.rebuildWidgets();
                }));

        if (usesDuration()) {
            EditBox durBox = ModernUi.editBox(this.font, left + typeW + 8, y, 122, 20, "Duration ms", false);
            durBox.setMaxLength(7);
            durBox.setValue(String.valueOf(step.durationMs));
            durBox.setResponder(v -> {
                Integer parsed = parseIntSafe(v);
                if (parsed != null) step.durationMs = Math.max(20, Math.min(600_000, parsed));
            });
            this.addRenderableWidget(durBox);
        } else if (usesTimeout()) {
            EditBox toBox = ModernUi.editBox(this.font, left + typeW + 8, y, 122, 20, "Timeout (s, 0=off)", false);
            toBox.setMaxLength(5);
            toBox.setValue(String.valueOf(step.timeoutSec));
            toBox.setResponder(v -> {
                Integer parsed = parseIntSafe(v);
                if (parsed != null) step.timeoutSec = Math.max(0, Math.min(3600, parsed));
            });
            this.addRenderableWidget(toBox);
        }

        // Type-specific controls
        y += 34;
        switch (step.type) {
            case HOLD_KEYS -> {
                addStepJitterRow(left, y, panelWidth);
                addKeyGrid(left, y + 34, panelWidth);
            }
            case HOLD_UNTIL_WALL -> {
                int dirW = panelWidth - 146;
                ModernUi.ModernButton dirBtn = ModernUi.button(
                        left, y, dirW, 20, "Wall Direction: " + step.wallDir.displayName, ModernUi.Style.DEFAULT,
                        btn -> {
                            step.wallDir = step.wallDir.next();
                            btn.setLabel("Wall Direction: " + step.wallDir.displayName);
                            config.save();
                        });
                this.addRenderableWidget(dirBtn);

                this.addRenderableWidget(ModernUi.button(
                        left + dirW + 6, y, 140, 20, "Use Facing Dir", ModernUi.Style.PRIMARY,
                        () -> {
                            Minecraft mc = Minecraft.getInstance();
                            if (mc.player != null) {
                                step.wallDir = facingToWallDir(mc.player.getYRot(), mc.player.getXRot());
                                dirBtn.setLabel("Wall Direction: " + step.wallDir.displayName);
                                config.save();
                            }
                        }));

                addKeyGrid(left, y + 34, panelWidth);
            }
            case HOLD_UNTIL_POS, WAIT_UNTIL_POS -> {
                int coordW = 68;
                int radW = 48;
                int gap = 5;

                EditBox xBox = ModernUi.editBox(this.font, left, y, coordW, 20, "X", false);
                xBox.setMaxLength(12);
                xBox.setValue(formatCoord(step.targetX));
                xBox.setResponder(val -> {
                    Double p = parseDoubleSafe(val);
                    if (p != null) step.targetX = p;
                });
                this.addRenderableWidget(xBox);

                EditBox yBox = ModernUi.editBox(this.font, left + (coordW + gap), y, coordW, 20, "Y", false);
                yBox.setMaxLength(12);
                yBox.setValue(formatCoord(step.targetY));
                yBox.setResponder(val -> {
                    Double p = parseDoubleSafe(val);
                    if (p != null) step.targetY = p;
                });
                this.addRenderableWidget(yBox);

                EditBox zBox = ModernUi.editBox(this.font, left + (coordW + gap) * 2, y, coordW, 20, "Z", false);
                zBox.setMaxLength(12);
                zBox.setValue(formatCoord(step.targetZ));
                zBox.setResponder(val -> {
                    Double p = parseDoubleSafe(val);
                    if (p != null) step.targetZ = p;
                });
                this.addRenderableWidget(zBox);

                int radX = left + (coordW + gap) * 3;
                EditBox radBox = ModernUi.editBox(this.font, radX, y, radW, 20, "Radius", false);
                radBox.setMaxLength(6);
                radBox.setValue(formatCoord(step.targetRadius));
                radBox.setResponder(val -> {
                    Float p = parseFloatSafe(val);
                    if (p != null) step.targetRadius = Mth.clamp(p, 0.25f, 32.0f);
                });
                this.addRenderableWidget(radBox);

                int usePosX = radX + radW + gap;
                this.addRenderableWidget(ModernUi.button(
                        usePosX, y, (left + panelWidth) - usePosX, 20, "Use Current Pos", ModernUi.Style.PRIMARY,
                        () -> {
                            Minecraft mc = Minecraft.getInstance();
                            if (mc.player != null) {
                                step.targetX = Math.round(mc.player.getX() * 10.0) / 10.0;
                                step.targetY = Math.round(mc.player.getY() * 10.0) / 10.0;
                                step.targetZ = Math.round(mc.player.getZ() * 10.0) / 10.0;
                                xBox.setValue(formatCoord(step.targetX));
                                yBox.setValue(formatCoord(step.targetY));
                                zBox.setValue(formatCoord(step.targetZ));
                                config.save();
                            }
                        }));

                int axisY = y + 25;
                int axisGap = 5;
                boolean showWall = step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS;
                int cols = showWall ? 4 : 3;
                int axisW = (panelWidth - axisGap * (cols - 1)) / cols;

                this.addRenderableWidget(ModernUi.button(
                        left, axisY, axisW, 20, "X: " + (step.checkX ? "ON" : "OFF"),
                        step.checkX ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                        btn -> {
                            if (!step.checkX || step.checkY || step.checkZ) {
                                step.checkX = !step.checkX;
                                btn.setLabel("X: " + (step.checkX ? "ON" : "OFF"));
                                btn.setStyle(step.checkX ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                                config.save();
                            }
                        }));

                this.addRenderableWidget(ModernUi.button(
                        left + axisW + axisGap, axisY, axisW, 20, "Y: " + (step.checkY ? "ON" : "OFF"),
                        step.checkY ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                        btn -> {
                            if (!step.checkY || step.checkX || step.checkZ) {
                                step.checkY = !step.checkY;
                                btn.setLabel("Y: " + (step.checkY ? "ON" : "OFF"));
                                btn.setStyle(step.checkY ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                                config.save();
                            }
                        }));

                int zW = showWall ? axisW : (panelWidth - (axisW + axisGap) * 2);
                this.addRenderableWidget(ModernUi.button(
                        left + (axisW + axisGap) * 2, axisY, zW, 20, "Z: " + (step.checkZ ? "ON" : "OFF"),
                        step.checkZ ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                        btn -> {
                            if (!step.checkZ || step.checkX || step.checkY) {
                                step.checkZ = !step.checkZ;
                                btn.setLabel("Z: " + (step.checkZ ? "ON" : "OFF"));
                                btn.setStyle(step.checkZ ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                                config.save();
                            }
                        }));

                if (showWall) {
                    int wallX = left + (axisW + axisGap) * 3;
                    this.addRenderableWidget(ModernUi.button(
                            wallX, axisY, (left + panelWidth) - wallX, 20, "Wall: " + (step.stopOnWall ? "ON" : "OFF"),
                            step.stopOnWall ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT,
                            btn -> {
                                step.stopOnWall = !step.stopOnWall;
                                btn.setLabel("Wall: " + (step.stopOnWall ? "ON" : "OFF"));
                                btn.setStyle(step.stopOnWall ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT);
                                config.save();
                            }));
                    addKeyGrid(left, axisY + 32, panelWidth);
                }
            }
            case HOLD_UNTIL_DELTA -> {
                int deltaW = 86;
                int gap = 5;
                EditBox deltaBox = ModernUi.editBox(this.font, left, y, deltaW, 20, "Change By (blocks)", false);
                deltaBox.setMaxLength(10);
                deltaBox.setValue(formatCoord(step.deltaBlocks));
                deltaBox.setResponder(val -> {
                    Double p = parseDoubleSafe(val);
                    if (p != null) step.deltaBlocks = Math.max(0.25, Math.min(100_000.0, Math.abs(p)));
                });
                this.addRenderableWidget(deltaBox);

                int remW = panelWidth - deltaW - gap;
                int btnW = (remW - gap * 3) / 4;
                int x1 = left + deltaW + gap;
                int x2 = x1 + btnW + gap;
                int x3 = x2 + btnW + gap;
                int x4 = x3 + btnW + gap;

                this.addRenderableWidget(ModernUi.button(
                        x1, y, btnW, 20, "X: " + (step.checkX ? "ON" : "OFF"),
                        step.checkX ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                        btn -> {
                            if (!step.checkX || step.checkY || step.checkZ) {
                                step.checkX = !step.checkX;
                                btn.setLabel("X: " + (step.checkX ? "ON" : "OFF"));
                                btn.setStyle(step.checkX ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                                config.save();
                            }
                        }));

                this.addRenderableWidget(ModernUi.button(
                        x2, y, btnW, 20, "Y: " + (step.checkY ? "ON" : "OFF"),
                        step.checkY ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                        btn -> {
                            if (!step.checkY || step.checkX || step.checkZ) {
                                step.checkY = !step.checkY;
                                btn.setLabel("Y: " + (step.checkY ? "ON" : "OFF"));
                                btn.setStyle(step.checkY ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                                config.save();
                            }
                        }));

                this.addRenderableWidget(ModernUi.button(
                        x3, y, btnW, 20, "Z: " + (step.checkZ ? "ON" : "OFF"),
                        step.checkZ ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                        btn -> {
                            if (!step.checkZ || step.checkX || step.checkY) {
                                step.checkZ = !step.checkZ;
                                btn.setLabel("Z: " + (step.checkZ ? "ON" : "OFF"));
                                btn.setStyle(step.checkZ ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT);
                                config.save();
                            }
                        }));

                this.addRenderableWidget(ModernUi.button(
                        x4, y, (left + panelWidth) - x4, 20, "Wall: " + (step.stopOnWall ? "ON" : "OFF"),
                        step.stopOnWall ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT,
                        btn -> {
                            step.stopOnWall = !step.stopOnWall;
                            btn.setLabel("Wall: " + (step.stopOnWall ? "ON" : "OFF"));
                            btn.setStyle(step.stopOnWall ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT);
                            config.save();
                        }));

                addKeyGrid(left, y + 34, panelWidth);
            }
            case WHILE_START -> {
                this.addRenderableWidget(ModernUi.button(
                        left, y, panelWidth, 20, "Condition: " + step.loopCondition.displayName, ModernUi.Style.DEFAULT,
                        () -> {
                            step.loopCondition = step.loopCondition.next();
                            config.save();
                            this.rebuildWidgets();
                        }));

                int py = y + 30;
                switch (step.loopCondition) {
                    case ABOVE_Y, BELOW_Y, NOT_AT_Y -> {
                        EditBox yBox = ModernUi.editBox(this.font, left, py, 140, 20, "Target Y", false);
                        yBox.setMaxLength(10);
                        yBox.setValue(formatCoord(step.condY));
                        yBox.setResponder(v -> {
                            Double p = parseDoubleSafe(v);
                            if (p != null) step.condY = p;
                        });
                        this.addRenderableWidget(yBox);

                        this.addRenderableWidget(ModernUi.button(
                                left + 148, py, 140, 20, "Use Current Y", ModernUi.Style.PRIMARY,
                                () -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (mc.player != null) {
                                        step.condY = Math.round(mc.player.getY() * 10.0) / 10.0;
                                        yBox.setValue(formatCoord(step.condY));
                                        config.save();
                                    }
                                }));
                    }
                    case NOT_AT_WALL -> {
                        int dirW = panelWidth - 146;
                        ModernUi.ModernButton dirBtn = ModernUi.button(
                                left, py, dirW, 20, "Wall Direction: " + step.wallDir.displayName, ModernUi.Style.DEFAULT,
                                btn -> {
                                    step.wallDir = step.wallDir.next();
                                    btn.setLabel("Wall Direction: " + step.wallDir.displayName);
                                    config.save();
                                });
                        this.addRenderableWidget(dirBtn);

                        this.addRenderableWidget(ModernUi.button(
                                left + dirW + 6, py, 140, 20, "Use Facing Dir", ModernUi.Style.PRIMARY,
                                () -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (mc.player != null) {
                                        step.wallDir = facingToWallDir(mc.player.getYRot(), mc.player.getXRot());
                                        dirBtn.setLabel("Wall Direction: " + step.wallDir.displayName);
                                        config.save();
                                    }
                                }));
                    }
                    case REPEAT_N -> {
                        EditBox repBox = ModernUi.editBox(this.font, left, py, 120, 20, "Repeat Count", false);
                        repBox.setMaxLength(4);
                        repBox.setValue(String.valueOf(step.repeatCount));
                        repBox.setResponder(v -> {
                            Integer p = parseIntSafe(v);
                            if (p != null) step.repeatCount = Math.max(1, Math.min(999, p));
                        });
                        this.addRenderableWidget(repBox);
                    }
                    case NOT_ON_GROUND -> {}
                }
            }
            case WAIT_EVENT -> {
                this.addRenderableWidget(ModernUi.button(
                        left, y, panelWidth, 20, "Event: " + step.eventType.displayName, ModernUi.Style.DEFAULT,
                        () -> {
                            step.eventType = step.eventType.next();
                            config.save();
                            this.rebuildWidgets();
                        }));

                int py = y + 30;
                switch (step.eventType) {
                    case REACH_Y -> {
                        EditBox yBox = ModernUi.editBox(this.font, left, py, 140, 20, "Target Y", false);
                        yBox.setMaxLength(10);
                        yBox.setValue(formatCoord(step.condY));
                        yBox.setResponder(v -> {
                            Double p = parseDoubleSafe(v);
                            if (p != null) step.condY = p;
                        });
                        this.addRenderableWidget(yBox);

                        this.addRenderableWidget(ModernUi.button(
                                left + 148, py, 140, 20, "Use Current Y", ModernUi.Style.PRIMARY,
                                () -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (mc.player != null) {
                                        step.condY = Math.round(mc.player.getY() * 10.0) / 10.0;
                                        yBox.setValue(formatCoord(step.condY));
                                        config.save();
                                    }
                                }));
                    }
                    case HIT_WALL -> {
                        int dirW = panelWidth - 146;
                        ModernUi.ModernButton dirBtn = ModernUi.button(
                                left, py, dirW, 20, "Wall Direction: " + step.wallDir.displayName, ModernUi.Style.DEFAULT,
                                btn -> {
                                    step.wallDir = step.wallDir.next();
                                    btn.setLabel("Wall Direction: " + step.wallDir.displayName);
                                    config.save();
                                });
                        this.addRenderableWidget(dirBtn);

                        this.addRenderableWidget(ModernUi.button(
                                left + dirW + 6, py, 140, 20, "Use Facing Dir", ModernUi.Style.PRIMARY,
                                () -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (mc.player != null) {
                                        step.wallDir = facingToWallDir(mc.player.getYRot(), mc.player.getXRot());
                                        dirBtn.setLabel("Wall Direction: " + step.wallDir.displayName);
                                        config.save();
                                    }
                                }));
                    }
                    case CHAT_CONTAINS -> {
                        EditBox textBox = ModernUi.editBox(this.font, left, py, panelWidth, 20, "Chat text to match", false);
                        textBox.setMaxLength(128);
                        textBox.setValue(step.eventText);
                        textBox.setResponder(v -> step.eventText = v);
                        this.addRenderableWidget(textBox);
                    }
                    case LAND_ON_GROUND, LEAVE_GROUND -> {}
                }
            }
            case ROTATE -> {
                EditBox pitchBox = ModernUi.editBox(this.font, left, y, 76, 20, "Pitch", false);
                pitchBox.setMaxLength(10);
                pitchBox.setValue(formatAngle(step.pitch));
                pitchBox.setResponder(val -> {
                    Float p = parseFloatSafe(val);
                    if (p != null) step.pitch = Mth.clamp(p, -90.0f, 90.0f);
                });
                this.addRenderableWidget(pitchBox);

                EditBox yawBox = ModernUi.editBox(this.font, left + 82, y, 76, 20, "Yaw", false);
                yawBox.setMaxLength(10);
                yawBox.setValue(formatAngle(step.yaw));
                yawBox.setResponder(val -> {
                    Float p = parseFloatSafe(val);
                    if (p != null) step.yaw = p;
                });
                this.addRenderableWidget(yawBox);

                this.addRenderableWidget(ModernUi.button(
                        left + 164, y, 114, 20, "Mode: " + step.mode.displayName, ModernUi.Style.DEFAULT,
                        btn -> {
                            step.mode = step.mode.next();
                            btn.setLabel("Mode: " + step.mode.displayName);
                            config.save();
                        }));

                this.addRenderableWidget(ModernUi.button(
                        left + 284, y, panelWidth - 284, 20, "Use Current View", ModernUi.Style.PRIMARY,
                        () -> {
                            Minecraft mc = Minecraft.getInstance();
                            if (mc.player != null) {
                                step.yaw = Mth.wrapDegrees(mc.player.getYRot());
                                step.pitch = Mth.clamp(mc.player.getXRot(), -90.0f, 90.0f);
                                pitchBox.setValue(formatAngle(step.pitch));
                                yawBox.setValue(formatAngle(step.yaw));
                                config.save();
                            }
                        }));

                addStepJitterRow(left, y + 32, panelWidth);
            }
            case HOTBAR_SLOT -> {
                int gap = 4;
                int btnW = (panelWidth - gap * 8) / 9;
                for (int s = 0; s < 9; s++) {
                    final int slotIdx = s;
                    boolean selected = (step.hotbarSlot == slotIdx);
                    ModernUi.ModernButton b = ModernUi.button(
                            left + s * (btnW + gap), y, btnW, 20,
                            String.valueOf(s + 1),
                            selected ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                            () -> {
                                step.hotbarSlot = slotIdx;
                                config.save();
                                this.rebuildWidgets();
                            });
                    b.active = !selected;
                    this.addRenderableWidget(b);
                }
            }
            case ALERT -> {
                int soundW = 132;
                EditBox msgBox = ModernUi.editBox(this.font, left, y, panelWidth - soundW - 6, 20, "Alert Message", false);
                msgBox.setMaxLength(128);
                msgBox.setValue(step.alertMessage);
                msgBox.setResponder(v -> step.alertMessage = v);
                this.addRenderableWidget(msgBox);

                this.addRenderableWidget(ModernUi.button(
                        left + panelWidth - soundW, y, soundW, 20,
                        "Sound: " + (step.alertSound ? "ON" : "OFF"),
                        step.alertSound ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT,
                        btn -> {
                            step.alertSound = !step.alertSound;
                            btn.setLabel("Sound: " + (step.alertSound ? "ON" : "OFF"));
                            btn.setStyle(step.alertSound ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT);
                            config.save();
                        }));
            }
            case COMMAND -> {
                EditBox cmdBox = ModernUi.editBox(this.font, left, y, panelWidth, 20, "Command or Chat", false);
                cmdBox.setMaxLength(256);
                cmdBox.setValue(step.command);
                cmdBox.setResponder(v -> step.command = v);
                this.addRenderableWidget(cmdBox);
            }
            case SWAP_FORM -> {
                this.addRenderableWidget(ModernUi.button(
                        left, y, panelWidth, 20, "Preset Action: " + step.presetAction.displayName, ModernUi.Style.DEFAULT,
                        btn -> {
                            step.presetAction = step.presetAction.next();
                            btn.setLabel("Preset Action: " + step.presetAction.displayName);
                            config.save();
                        }));
            }
            case WAIT -> addStepJitterRow(left, y, panelWidth);
            case WHILE_END -> {}
        }

        int bottomY = shellY + shellH - 28;
        boolean stepOnStart = step.onStartAction != null && step.onStartAction.enabled;
        this.addRenderableWidget(ModernUi.button(
                left, bottomY, 152, 20,
                "On Start (▶): " + (stepOnStart ? "ON" : "OFF"),
                stepOnStart ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                () -> Minecraft.getInstance().gui.setScreen(new StartFromActionScreen(this, step, Math.max(1, stepNumber)))));

        this.addRenderableWidget(ModernUi.button(
                left + panelWidth - 130, bottomY, 130, 20, "Save & Back", ModernUi.Style.PRIMARY, this::onClose));
    }

    private void addStepJitterRow(int left, int y, int panelWidth) {
        int btnW = step.stepJitterEnabled ? 176 : panelWidth;
        this.addRenderableWidget(ModernUi.button(
                left, y, btnW, 20,
                "Step Timing Jitter: " + (step.stepJitterEnabled ? "ON" : "OFF (Use Macro)"),
                step.stepJitterEnabled ? ModernUi.Style.PRIMARY : ModernUi.Style.DEFAULT,
                () -> {
                    step.stepJitterEnabled = !step.stepJitterEnabled;
                    config.save();
                    this.rebuildWidgets();
                }));

        if (step.stepJitterEnabled) {
            int remW = panelWidth - btnW - 12;
            int boxW = Math.max(60, remW / 2);
            int minX = left + btnW + 6;
            int maxX = minX + boxW + 6;

            EditBox minBox = ModernUi.editBox(this.font, minX, y, boxW, 20, "Min ms", false);
            minBox.setMaxLength(5);
            minBox.setValue(String.valueOf(step.stepJitterMinMs));
            minBox.setResponder(v -> {
                Integer p = parseIntSafe(v);
                if (p != null) {
                    step.stepJitterMinMs = Math.max(0, Math.min(10_000, p));
                    if (step.stepJitterMaxMs < step.stepJitterMinMs) step.stepJitterMaxMs = step.stepJitterMinMs;
                }
            });
            this.addRenderableWidget(minBox);

            EditBox maxBox = ModernUi.editBox(this.font, maxX, y, (left + panelWidth) - maxX, 20, "Max ms", false);
            maxBox.setMaxLength(5);
            maxBox.setValue(String.valueOf(step.stepJitterMaxMs));
            maxBox.setResponder(v -> {
                Integer p = parseIntSafe(v);
                if (p != null) step.stepJitterMaxMs = Math.max(step.stepJitterMinMs, Math.min(10_000, p));
            });
            this.addRenderableWidget(maxBox);
        }
    }

    private void addKeyGrid(int left, int startY, int panelWidth) {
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
            int by = startY + row * 24;

            boolean enabled = step.hasKey(hk);
            this.addRenderableWidget(ModernUi.button(
                    bx, by, colW, 20,
                    hk.label + " (" + hk.shortLabel + "): " + (enabled ? "ON" : "OFF"),
                    enabled ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT,
                    btn -> {
                        boolean next = !step.hasKey(hk);
                        step.setKey(hk, next);
                        btn.setLabel(hk.label + " (" + hk.shortLabel + "): " + (next ? "ON" : "OFF"));
                        btn.setStyle(next ? ModernUi.Style.SUCCESS : ModernUi.Style.DEFAULT);
                        config.save();
                    }));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        String posText = mc.player != null
                ? String.format(Locale.ROOT, "%.1f, %.1f, %.1f", mc.player.getX(), mc.player.getY(), mc.player.getZ())
                : "";

        ModernUi.drawShell(graphics, this.font, this.width, this.height,
                shellX, shellY, shellW, shellH,
                "Step Editor", step.type.displayName, posText, ModernUi.secondary());

        super.extractRenderState(graphics, mouseX, mouseY, delta);

        if (usesDuration()) {
            int typeW = panelWidth - 130;
            graphics.text(this.font, Component.literal("Duration (ms)"), left + typeW + 8, shellY + 39, ModernUi.textMuted(), false);
        } else if (usesTimeout()) {
            int typeW = panelWidth - 130;
            graphics.text(this.font, Component.literal("Timeout (s, 0=off)"), left + typeW + 8, shellY + 39, ModernUi.AMBER, false);
        }

        int labelY = shellY + 72;
        switch (step.type) {
            case HOLD_KEYS -> {
                if (step.stepJitterEnabled) {
                    graphics.text(this.font, Component.literal("Extra random timing range (Min / Max ms):"), left, labelY, 0xFFFDE68A, false);
                }
                ModernUi.drawText(graphics, this.font, "Keys to hold during this step:", left, shellY + 106, ModernUi.textMuted());
            }
            case HOLD_UNTIL_WALL -> {
                String compass = "Target wall direction (water-lane & lagback safe):";
                if (mc.player != null) {
                    float y = mc.player.getYRot();
                    com.macroslop.config.WallDir fwd = facingToWallDir(y, 0.0f);
                    com.macroslop.config.WallDir leftDir = facingToWallDir(y - 90.0f, 0.0f);
                    com.macroslop.config.WallDir rightDir = facingToWallDir(y + 90.0f, 0.0f);
                    compass = "Front: " + fwd.displayName + "  •  Left: " + leftDir.displayName + "  •  Right: " + rightDir.displayName;
                }
                ModernUi.drawText(graphics, this.font, compass, left, labelY, ModernUi.primary());
                ModernUi.drawText(graphics, this.font, "Keys to hold until touching that wall:", left, shellY + 106, ModernUi.textMuted());
            }
            case HOLD_UNTIL_POS, WAIT_UNTIL_POS -> {
                int coordW = 68;
                int gap = 5;
                ModernUi.drawText(graphics, this.font, "X", left, labelY, ModernUi.textMuted());
                ModernUi.drawText(graphics, this.font, "Y", left + (coordW + gap), labelY, ModernUi.textMuted());
                ModernUi.drawText(graphics, this.font, "Z", left + (coordW + gap) * 2, labelY, ModernUi.textMuted());
                ModernUi.drawText(graphics, this.font, "Radius", left + (coordW + gap) * 3, labelY, ModernUi.textMuted());

                if (step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS) {
                    ModernUi.drawText(graphics, this.font, "Keys to hold until target coords are reached:", left, shellY + 129, ModernUi.textMuted());
                } else {
                    ModernUi.drawText(graphics, this.font, "Waits until you reach these coords, then runs the next step.", left, shellY + 136, ModernUi.textMuted());
                }
            }
            case HOLD_UNTIL_DELTA -> {
                graphics.text(this.font, Component.literal("Change By (blocks)"), left, labelY, ModernUi.textMuted(), false);
                graphics.text(this.font, Component.literal("Keys to hold until coords change by target (leave empty to wait):"),
                        left, shellY + 106, ModernUi.textMuted(), false);
            }
            case WHILE_START -> {
                ModernUi.drawText(graphics, this.font, "Repeats steps until matching 'While Loop End' while condition is true:", left, labelY, ModernUi.primary());
                if (step.loopCondition == com.macroslop.config.LoopCondition.REPEAT_N) {
                    ModernUi.drawText(graphics, this.font, "Repeat count:", left, shellY + 102, ModernUi.textMuted());
                }
            }
            case WHILE_END -> ModernUi.drawText(graphics, this.font, "Marks the end of the matching While Loop Start block.", left, labelY + 12, ModernUi.primary());
            case WAIT_EVENT -> ModernUi.drawText(graphics, this.font, "Waits until this event fires, then executes the next step:", left, labelY, ModernUi.PURPLE);
            case ROTATE -> {
                ModernUi.drawText(graphics, this.font, "Pitch", left, labelY, ModernUi.textMuted());
                ModernUi.drawText(graphics, this.font, "Yaw", left + 82, labelY, ModernUi.textMuted());
            }
            case HOTBAR_SLOT -> graphics.text(this.font, Component.literal("Select hotbar slot (1-9) to switch to:"), left, labelY, ModernUi.textMuted(), false);
            case ALERT -> ModernUi.drawText(graphics, this.font, "Actionbar alert message + optional chime sound:", left, labelY, 0xFFFDE68A);
            case COMMAND -> graphics.text(this.font, Component.literal("Chat message or /command to send (e.g. /warp home):"), left, labelY, ModernUi.textMuted(), false);
            case WAIT -> graphics.text(this.font, Component.literal("Optional random delay range (Min / Max ms added to Duration):"), left, labelY, ModernUi.textMuted(), false);
            case SWAP_FORM -> ModernUi.drawText(graphics, this.font, "Controls the linked or currently selected Preset:", left, labelY, ModernUi.textMuted());
        }
    }

    @Override
    public void onClose() {
        config.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    private static com.macroslop.config.WallDir facingToWallDir(float yaw, float pitch) {
        if (pitch <= -60.0f) return com.macroslop.config.WallDir.UP;
        if (pitch >= 60.0f) return com.macroslop.config.WallDir.DOWN;
        float w = Mth.wrapDegrees(yaw);
        if (w >= -45.0f && w < 45.0f) return com.macroslop.config.WallDir.SOUTH;
        if (w >= 45.0f && w < 135.0f) return com.macroslop.config.WallDir.WEST;
        if (w >= -135.0f && w < -45.0f) return com.macroslop.config.WallDir.EAST;
        return com.macroslop.config.WallDir.NORTH;
    }

    private static String formatAngle(float angle) {
        return String.format(Locale.ROOT, "%.1f", angle);
    }

    private static String formatCoord(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static Float parseFloatSafe(String s) {
        try {
            if (s == null || s.isBlank() || s.equals("-") || s.equals(".")) return null;
            return Float.parseFloat(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double parseDoubleSafe(String s) {
        try {
            if (s == null || s.isBlank() || s.equals("-") || s.equals(".")) return null;
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return null;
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
