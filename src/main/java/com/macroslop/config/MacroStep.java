package com.macroslop.config;

import com.macroslop.KeyHolderController;
import com.macroslop.MacroslopConfig;
import java.util.*;

public class MacroStep {
    public StepType type = StepType.HOLD_KEYS;
    public int durationMs = 1000;
    public float yaw = 0.0f;
    public float pitch = 0.0f;
    public RotationMode mode = RotationMode.BOTH;
    public List<String> heldKeys = new ArrayList<>();
    public String command = "";

    // Coordinate & wall trigger settings
    public double targetX = 0.0;
    public double targetY = 64.0;
    public double targetZ = 0.0;
    public float targetRadius = 1.5f;
    public double deltaBlocks = 10.0;
    public boolean checkX = true;
    public boolean checkY = false;
    public boolean checkZ = true;
    public boolean stopOnWall = true;
    public WallDir wallDir = WallDir.ANY;

    // Loop / Event / Preset action settings
    public LoopCondition loopCondition = LoopCondition.ABOVE_Y;
    public double condY = 64.0;
    public int repeatCount = 3;
    public PresetAction presetAction = PresetAction.SWAP_FORM;
    public EventType eventType = EventType.REACH_Y;
    public String eventText = "";

    // Per-step optional timing variance range (ms)
    public boolean stepJitterEnabled = false;
    public int stepJitterMinMs = 0;
    public int stepJitterMaxMs = 150;

    // Hotbar / Alert / Timeout settings
    public int hotbarSlot = 0; // 0..8
    public String alertMessage = "Macro Alert!";
    public boolean alertSound = true;
    public int timeoutSec = 0; // 0 = disabled

    // Optional per-step setup action when starting the macro at this specific step (▶)
    public StartFromAction onStartAction = new StartFromAction();

    public MacroStep copy() {
        return MacroslopConfig.GSON.fromJson(MacroslopConfig.GSON.toJson(this), MacroStep.class);
    }

    public MacroStep() {
    }

    public static MacroStep waitMs(int ms) {
        MacroStep s = new MacroStep();
        s.type = StepType.WAIT;
        s.durationMs = ms;
        return s;
    }

    public static MacroStep holdKeys(int ms, KeyHolderController.HoldableKey... keys) {
        MacroStep s = new MacroStep();
        s.type = StepType.HOLD_KEYS;
        s.durationMs = ms;
        for (KeyHolderController.HoldableKey k : keys) {
            s.heldKeys.add(k.name());
        }
        return s;
    }

    public static MacroStep rotate(float yaw, float pitch, RotationMode mode, int ms) {
        MacroStep s = new MacroStep();
        s.type = StepType.ROTATE;
        s.yaw = yaw;
        s.pitch = pitch;
        s.mode = mode;
        s.durationMs = ms;
        return s;
    }

    public static MacroStep command(String cmd) {
        MacroStep s = new MacroStep();
        s.type = StepType.COMMAND;
        s.command = cmd;
        s.durationMs = 100;
        return s;
    }

    public void normalize() {
        if (type == null) type = StepType.WAIT;
        durationMs = Math.max(20, Math.min(600_000, durationMs));
        if (mode == null) mode = RotationMode.BOTH;
        pitch = Math.max(-90.0f, Math.min(90.0f, pitch));
        if (heldKeys == null) heldKeys = new ArrayList<>();
        if (command == null) command = "";
        if (targetRadius <= 0.0f) targetRadius = 1.5f;
        targetRadius = Math.max(0.25f, Math.min(32.0f, targetRadius));
        if (deltaBlocks <= 0.0) deltaBlocks = 10.0;
        deltaBlocks = Math.max(0.25, Math.min(100_000.0, deltaBlocks));
        if (wallDir == null) wallDir = WallDir.ANY;
        if (loopCondition == null) loopCondition = LoopCondition.ABOVE_Y;
        repeatCount = Math.max(1, Math.min(999, repeatCount));
        if (presetAction == null) presetAction = PresetAction.SWAP_FORM;
        if (eventType == null) eventType = EventType.REACH_Y;
        if (eventText == null) eventText = "";
        stepJitterMinMs = Math.max(0, Math.min(10_000, stepJitterMinMs));
        stepJitterMaxMs = Math.max(stepJitterMinMs, Math.min(10_000, stepJitterMaxMs));
        hotbarSlot = Math.max(0, Math.min(8, hotbarSlot));
        if (alertMessage == null) alertMessage = "Macro Alert!";
        timeoutSec = Math.max(0, Math.min(3600, timeoutSec));
        if (onStartAction == null) onStartAction = new StartFromAction();
        onStartAction.normalize();
        if (!checkX && !checkY && !checkZ) {
            checkX = true;
            checkZ = true;
        }
    }

    public boolean hasKey(KeyHolderController.HoldableKey key) {
        return heldKeys != null && heldKeys.contains(key.name());
    }

    public void setKey(KeyHolderController.HoldableKey key, boolean enabled) {
        if (heldKeys == null) heldKeys = new ArrayList<>();
        if (enabled) {
            if (!heldKeys.contains(key.name())) heldKeys.add(key.name());
        } else {
            heldKeys.remove(key.name());
        }
    }

    public Set<KeyHolderController.HoldableKey> getHeldKeySet() {
        Set<KeyHolderController.HoldableKey> set = EnumSet.noneOf(KeyHolderController.HoldableKey.class);
        if (heldKeys != null) {
            for (String name : heldKeys) {
                try {
                    set.add(KeyHolderController.HoldableKey.valueOf(name));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return set;
    }

    public String formatKeysShort() {
        Set<KeyHolderController.HoldableKey> set = getHeldKeySet();
        if (set.isEmpty()) return "No keys";
        List<String> parts = new ArrayList<>();
        for (KeyHolderController.HoldableKey k : set) {
            parts.add(k.shortLabel);
        }
        return String.join("+", parts);
    }

    public String formatCoordsShort() {
        List<String> parts = new ArrayList<>();
        if (checkX) parts.add(String.format(java.util.Locale.ROOT, "X:%.1f", targetX));
        if (checkY) parts.add(String.format(java.util.Locale.ROOT, "Y:%.1f", targetY));
        if (checkZ) parts.add(String.format(java.util.Locale.ROOT, "Z:%.1f", targetZ));
        return String.join(" ", parts) + String.format(java.util.Locale.ROOT, " (r%.1f)", targetRadius);
    }

    public String formatAxesShort() {
        List<String> axes = new ArrayList<>();
        if (checkX) axes.add("X");
        if (checkY) axes.add("Y");
        if (checkZ) axes.add("Z");
        return String.join("/", axes);
    }

    public String formatSummary() {
        String jit = stepJitterEnabled ? String.format(java.util.Locale.ROOT, " [+%d..%dms]", stepJitterMinMs, stepJitterMaxMs) : "";
        String to = timeoutSec > 0 ? " [" + timeoutSec + "s max]" : "";
        return switch (type) {
            case WAIT -> "Wait " + formatDuration(durationMs) + jit;
            case HOLD_KEYS -> "Hold " + formatKeysShort() + " (" + formatDuration(durationMs) + ")" + jit;
            case HOLD_UNTIL_WALL -> "Hold " + formatKeysShort() + " -> " + (wallDir != null ? wallDir.displayName : "Any Wall") + to;
            case HOLD_UNTIL_POS -> "Hold " + formatKeysShort() + " -> " + formatCoordsShort() + (stopOnWall ? " [Wall]" : "") + to;
            case HOLD_UNTIL_DELTA -> String.format(java.util.Locale.ROOT, "Hold %s -> Δ%.1fm (%s)%s%s",
                    formatKeysShort(), deltaBlocks, formatAxesShort(), stopOnWall ? " [Wall]" : "", to);
            case WAIT_UNTIL_POS -> "Reach " + formatCoordsShort() + to;
            case WAIT_EVENT -> (switch (eventType) {
                case REACH_Y -> String.format(java.util.Locale.ROOT, "On Reach Y=%.1f", condY);
                case HIT_WALL -> "On Hit " + wallDir.displayName;
                case CHAT_CONTAINS -> "On Chat \"" + (eventText.isBlank() ? "..." : eventText) + "\"";
                default -> "On " + eventType.displayName;
            }) + to;
            case WHILE_START -> switch (loopCondition) {
                case ABOVE_Y -> String.format(java.util.Locale.ROOT, "While Y > %.1f {", condY);
                case BELOW_Y -> String.format(java.util.Locale.ROOT, "While Y < %.1f {", condY);
                case NOT_AT_Y -> String.format(java.util.Locale.ROOT, "While Y != %.1f {", condY);
                case NOT_AT_WALL -> "While Not At " + wallDir.displayName + " {";
                case REPEAT_N -> "Repeat " + repeatCount + "x {";
                case NOT_ON_GROUND -> "While Not On Ground {";
            };
            case WHILE_END -> "} End While";
            case ROTATE -> String.format(java.util.Locale.ROOT, "Rotate %.0f°/%.0f° (%s, %s)%s",
                    yaw, pitch, mode.displayName, formatDuration(durationMs), jit);
            case HOTBAR_SLOT -> "Hotbar Slot " + (hotbarSlot + 1);
            case ALERT -> "Alert: \"" + (alertMessage.isBlank() ? "Ping" : alertMessage) + "\"" + (alertSound ? " ♪" : "");
            case COMMAND -> "Cmd: " + (command.isBlank() ? "(empty)" : command);
            case SWAP_FORM -> "Preset: " + (presetAction != null ? presetAction.displayName : "Swap Form");
        };
    }

    private static String formatDuration(int ms) {
        if (ms >= 1000 && ms % 1000 == 0) return (ms / 1000) + "s";
        if (ms >= 1000) return String.format(java.util.Locale.ROOT, "%.2fs", ms / 1000.0f);
        return ms + "ms";
    }
}
