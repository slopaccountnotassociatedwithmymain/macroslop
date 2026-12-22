package com.macroslop;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public class MacroController {
    private final Random random = new Random();

    private int selectedMacroIndex = 0;
    private boolean running = false;
    private boolean paused = false;
    private boolean pausedByGui = false;
    private long guiClosedAtMs = 0L;
    private boolean singleCycleMode = false;
    private long pausedRemainingMs = -1L;
    private boolean mouseLocked = false;

    // Optional anti-stuck stall tracking
    private double lastStuckCheckX = 0.0, lastStuckCheckY = 0.0, lastStuckCheckZ = 0.0;
    private long lastStuckProgressMs = 0L;
    private int antiStuckTries = 0;
    private long nudgeUntilMs = 0L;

    // Saved perspective for "Return to Perspective" & "Return View on Unpause"
    private boolean hasSavedPerspective = false;
    private float savedYaw = 0.0f;
    private float savedPitch = 0.0f;
    private boolean hasPausedView = false;
    private float pausedYaw = 0.0f;
    private float pausedPitch = 0.0f;

    private int currentStepIndex = 0;
    private long stepStartMs = 0L;
    private int activeStepDurationMs = 0;
    private boolean stepStarted = false;
    private double stepStartX = 0.0;
    private double stepStartY = 0.0;
    private double stepStartZ = 0.0;

    // Wall & lagback tracking
    private double lastTickX = 0.0;
    private double lastTickY = 0.0;
    private double lastTickZ = 0.0;
    private int wallStuckTicks = 0;
    private boolean startedTouchingWall = false;
    private long lagbackGraceUntilMs = 0L;

    // Loop repeat counters, chat event & teleport/dimension failsafe
    private final Map<Integer, Integer> repeatCounters = new HashMap<>();
    private volatile boolean chatEventMatched = false;
    private boolean startedLinkedPreset = false;
    private ClientLevel activeLevel = null;
    private boolean hasGlobalPos = false;
    private double lastGlobalX = 0.0;
    private double lastGlobalY = 0.0;
    private double lastGlobalZ = 0.0;

    private final Set<KeyHolderController.HoldableKey> macroHeldKeys =
            EnumSet.noneOf(KeyHolderController.HoldableKey.class);

    public int getSelectedMacroIndex() {
        return selectedMacroIndex;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isPaused() {
        return running && paused;
    }

    public boolean isMouseLocked() {
        return running && !paused && mouseLocked;
    }

    public boolean isMouseLockFlagSet() {
        return mouseLocked;
    }

    public boolean hasSavedPerspective() {
        return hasSavedPerspective;
    }

    public void toggleMouseLock() {
        if (!running) {
            mouseLocked = false;
            return;
        }
        mouseLocked = !mouseLocked;
        if (mouseLocked) {
            captureCurrentPerspective();
        }
    }

    public void captureCurrentPerspective() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            savedYaw = mc.player.getYRot();
            savedPitch = mc.player.getXRot();
            hasSavedPerspective = true;
        }
    }

    public void setSavedPerspective(float yaw, float pitch) {
        this.savedYaw = yaw;
        this.savedPitch = pitch;
        this.hasSavedPerspective = true;
    }

    public void returnToPerspective(MacroslopConfig config) {
        if (!hasSavedPerspective || config == null) return;
        MacroslopClient.getController().startTo(savedYaw, savedPitch, true, true, config.durationSeconds);
    }

    public void togglePause(MacroslopConfig config) {
        if (!running) return;
        if (!paused) {
            paused = true;
            long elapsed = System.currentTimeMillis() - stepStartMs;
            pausedRemainingMs = Math.max(20L, activeStepDurationMs - elapsed);
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null) {
                pausedYaw = mc.player.getYRot();
                pausedPitch = mc.player.getXRot();
                hasPausedView = true;
            }
            releaseMacroKeys();
            if (startedLinkedPreset && config != null) {
                MacroslopClient.getKeyHolder().setPresetActive(false, config);
            }
        } else {
            paused = false;
            if (startedLinkedPreset && config != null) {
                MacroslopClient.getKeyHolder().setPresetActive(true, config);
            }
            if (config != null && config.returnViewOnResume && hasPausedView) {
                MacroslopClient.getController().startTo(pausedYaw, pausedPitch, true, true, config.durationSeconds);
            }
            hasPausedView = false;
            if (stepStarted) {
                // Re-apply held keys and restore remaining timer for the current step
                com.macroslop.config.Macro macro = getSelectedMacro(config);
                if (macro != null && currentStepIndex >= 0 && currentStepIndex < macro.steps.size()) {
                    com.macroslop.config.MacroStep step = macro.steps.get(currentStepIndex);
                    stepStartMs = System.currentTimeMillis();
                    if (pausedRemainingMs > 0) {
                        activeStepDurationMs = (int) pausedRemainingMs;
                    }
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.player != null) {
                        lastTickX = mc.player.getX();
                        lastTickY = mc.player.getY();
                        lastTickZ = mc.player.getZ();
                        wallStuckTicks = 0;
                        if (step.type == com.macroslop.config.StepType.HOLD_KEYS
                                || step.type == com.macroslop.config.StepType.HOLD_UNTIL_WALL
                                || step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS
                                || step.type == com.macroslop.config.StepType.HOLD_UNTIL_DELTA) {
                            for (KeyHolderController.HoldableKey k : step.getHeldKeySet()) {
                                k.resolve(mc.options).setDown(true);
                                macroHeldKeys.add(k);
                            }
                        }
                    }
                }
            }
            pausedRemainingMs = -1L;
        }
    }

    public void runSingleCycle(int macroIndex, MacroslopConfig config) {
        if (config == null || config.macros == null || macroIndex < 0 || macroIndex >= config.macros.size()) return;
        com.macroslop.config.Macro macro = config.macros.get(macroIndex);
        if (macro == null || macro.steps == null || macro.steps.isEmpty()) return;
        stop();
        selectedMacroIndex = macroIndex;
        singleCycleMode = true;
        startSelectedAt(config, 0, false, false);
    }

    public void startAtStep(int macroIndex, int stepIndex, MacroslopConfig config) {
        if (config == null || config.macros == null || macroIndex < 0 || macroIndex >= config.macros.size()) return;
        com.macroslop.config.Macro macro = config.macros.get(macroIndex);
        if (macro == null || macro.steps == null || macro.steps.isEmpty()) return;
        stop();
        selectedMacroIndex = macroIndex;
        singleCycleMode = false;
        startSelectedAt(config, Math.max(0, Math.min(macro.steps.size() - 1, stepIndex)), true, true);
    }

    public com.macroslop.config.Macro getSelectedMacro(MacroslopConfig config) {
        if (config == null || config.macros == null || config.macros.isEmpty()) return null;
        if (selectedMacroIndex < 0 || selectedMacroIndex >= config.macros.size()) {
            selectedMacroIndex = 0;
        }
        return config.macros.get(selectedMacroIndex);
    }

    public void selectMacro(int index, MacroslopConfig config) {
        if (config == null || config.macros == null || index < 0 || index >= config.macros.size()) return;
        if (running && selectedMacroIndex != index) {
            stop();
        }
        selectedMacroIndex = index;
    }

    public void toggleSelected(MacroslopConfig config) {
        com.macroslop.config.Macro macro = getSelectedMacro(config);
        if (macro == null) return;
        if (running) {
            stop();
        } else {
            startSelected(config);
        }
    }

    public void toggleMacro(int index, MacroslopConfig config) {
        if (config == null || config.macros == null || index < 0 || index >= config.macros.size()) return;
        if (running && selectedMacroIndex == index) {
            stop();
        } else {
            stop();
            selectedMacroIndex = index;
            startSelected(config);
        }
    }

    private void startSelected(MacroslopConfig config) {
        singleCycleMode = false;
        startSelectedAt(config, 0, false, true);
    }

    private void startSelectedAt(MacroslopConfig config, int startStepIndex, boolean fromSpecificStep, boolean stopOthers) {
        com.macroslop.config.Macro macro = getSelectedMacro(config);
        if (macro == null || macro.steps == null || macro.steps.isEmpty()) return;
        if (stopOthers) MacroslopClient.stopOtherAutomation("macro");
        releaseMacroKeys();
        repeatCounters.clear();
        chatEventMatched = false;
        startedLinkedPreset = false;
        paused = false;
        pausedByGui = false;
        guiClosedAtMs = 0L;
        pausedRemainingMs = -1L;
        antiStuckTries = 0;
        nudgeUntilMs = 0L;

        captureCurrentPerspective();

        if (macro.linkedPresetIndex >= 0 && macro.linkedPresetIndex < config.presets.size()) {
            KeyHolderController kh = MacroslopClient.getKeyHolder();
            kh.selectPreset(macro.linkedPresetIndex, config);
            kh.setPresetActive(true, config);
            startedLinkedPreset = true;
            com.macroslop.config.PresetForm f = config.presets.get(macro.linkedPresetIndex).primaryView();
            setSavedPerspective(f.yaw, f.pitch);
        }

        Minecraft mc = Minecraft.getInstance();
        int clampedStart = Math.max(0, Math.min(macro.steps.size() - 1, startStepIndex));
        com.macroslop.config.MacroStep startingStep = macro.steps.get(clampedStart);
        com.macroslop.config.StartFromAction sfa = null;
        if (startingStep != null && startingStep.onStartAction != null && startingStep.onStartAction.enabled) {
            sfa = startingStep.onStartAction;
        } else if (fromSpecificStep && macro.startFromAction != null && macro.startFromAction.enabled) {
            sfa = macro.startFromAction;
        }
        if (sfa != null && mc != null && mc.player != null) {
            if (sfa.hotbarSlot >= 0 && sfa.hotbarSlot <= 8) {
                mc.player.getInventory().setSelectedSlot(sfa.hotbarSlot);
            }
            if (sfa.presetForm == 1) {
                MacroslopClient.getKeyHolder().setForm(false, config);
            } else if (sfa.presetForm == 2) {
                MacroslopClient.getKeyHolder().setForm(true, config);
            }
            if (sfa.doRotate) {
                MacroslopClient.getController().startTo(sfa.yaw, sfa.pitch, true, true, config.durationSeconds);
                setSavedPerspective(sfa.yaw, sfa.pitch);
            }
            String cmd = sfa.command != null ? sfa.command.trim() : "";
            if (!cmd.isEmpty() && mc.player.connection != null) {
                if (cmd.startsWith("/")) {
                    String raw = cmd.substring(1).trim();
                    if (!raw.isEmpty()) mc.player.connection.sendCommand(raw);
                } else {
                    mc.player.connection.sendChat(cmd);
                }
            }
        }

        running = true;
        mouseLocked = macro.autoLockMouse;
        activeLevel = mc != null ? mc.level : null;
        hasGlobalPos = false;
        currentStepIndex = Math.max(0, Math.min(macro.steps.size() - 1, startStepIndex));
        stepStarted = false;
        stepStartMs = System.currentTimeMillis();
    }

    public void stop() {
        running = false;
        paused = false;
        pausedByGui = false;
        guiClosedAtMs = 0L;
        singleCycleMode = false;
        pausedRemainingMs = -1L;
        hasPausedView = false;
        mouseLocked = false;
        activeLevel = null;
        hasGlobalPos = false;
        stepStarted = false;
        currentStepIndex = 0;
        repeatCounters.clear();
        chatEventMatched = false;
        releaseMacroKeys();
        if (startedLinkedPreset) {
            startedLinkedPreset = false;
            MacroslopConfig cfg = MacroslopClient.getConfig();
            if (cfg != null) {
                MacroslopClient.getKeyHolder().setPresetActive(false, cfg);
            }
        }
    }

    public void onChatMessage(String text) {
        if (!running || text == null) return;
        MacroslopConfig cfg = MacroslopClient.getConfig();
        com.macroslop.config.Macro macro = getSelectedMacro(cfg);
        if (macro == null || currentStepIndex < 0 || currentStepIndex >= macro.steps.size()) return;
        com.macroslop.config.MacroStep step = macro.steps.get(currentStepIndex);
        if (step.type == com.macroslop.config.StepType.WAIT_EVENT
                && step.eventType == com.macroslop.config.EventType.CHAT_CONTAINS) {
            String needle = step.eventText != null ? step.eventText.trim() : "";
            if (needle.isEmpty() || text.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT))) {
                chatEventMatched = true;
            }
        }
    }

    private void releaseMacroKeys() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            for (KeyHolderController.HoldableKey k : macroHeldKeys) {
                k.resolve(mc.options).setDown(false);
            }
        }
        macroHeldKeys.clear();
    }

    public void reapplyIfHeld(InputConstants.Key key) {
        if (!running || macroHeldKeys.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.gui.screen() != null) return;
        Options opt = mc.options;
        for (KeyHolderController.HoldableKey hk : macroHeldKeys) {
            if (hk.resolve(opt).matches(key)) {
                hk.resolve(opt).setDown(true);
                return;
            }
        }
    }

    private int computeEffectiveDuration(com.macroslop.config.Macro macro, com.macroslop.config.MacroStep step) {
        int base = step.durationMs;
        int extra = 0;
        if (step.stepJitterEnabled) {
            int min = Math.max(0, step.stepJitterMinMs);
            int max = Math.max(min, step.stepJitterMaxMs);
            extra = (max > min) ? (min + random.nextInt(max - min + 1)) : min;
        } else if (macro.jitterEnabled) {
            int min = Math.max(0, macro.jitterMinMs);
            int max = Math.max(min, macro.jitterMaxMs);
            extra = (max > min) ? (min + random.nextInt(max - min + 1)) : min;
        }
        return Math.max(20, base + extra);
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (!running) return;

        if (mc.player == null || mc.level == null) {
            stop();
            return;
        }

        if (paused) {
            if (pausedByGui && mc.gui.screen() == null) {
                if (config.autoResumeAfterGui) {
                    long now = System.currentTimeMillis();
                    if (guiClosedAtMs == 0L) guiClosedAtMs = now;
                    if (now - guiClosedAtMs >= config.autoResumeDelayMs) {
                        pausedByGui = false;
                        guiClosedAtMs = 0L;
                        togglePause(config);
                    }
                } else {
                    pausedByGui = false;
                    guiClosedAtMs = 0L;
                }
            } else if (mc.gui.screen() != null) {
                guiClosedAtMs = 0L;
            }
            return;
        }

        // Auto-stop failsafe on dimension/world change or large teleport (>15 blocks in 1 tick)
        if (config.macroStopOnTeleport) {
            if (activeLevel != null && mc.level != activeLevel) {
                stop();
                mc.player.sendSystemMessage(Component.literal("§e[Macroslop] §fMacro stopped (world / dimension changed)."));
                return;
            }
            activeLevel = mc.level;
            double gx = mc.player.getX();
            double gy = mc.player.getY();
            double gz = mc.player.getZ();
            if (hasGlobalPos) {
                double jump = Math.sqrt(
                        (gx - lastGlobalX) * (gx - lastGlobalX)
                                + (gy - lastGlobalY) * (gy - lastGlobalY)
                                + (gz - lastGlobalZ) * (gz - lastGlobalZ));
                if (jump >= 15.0) {
                    stop();
                    mc.player.sendSystemMessage(Component.literal("§e[Macroslop] §fMacro stopped (teleport detected)."));
                    return;
                }
            }
            lastGlobalX = gx;
            lastGlobalY = gy;
            lastGlobalZ = gz;
            hasGlobalPos = true;
        }

        if (config.keyHolderReleaseOnGui && mc.gui.screen() != null) {
            if (!paused) {
                pausedByGui = true;
                guiClosedAtMs = 0L;
                togglePause(config);
            }
            return;
        }

        com.macroslop.config.Macro macro = getSelectedMacro(config);
        if (macro == null || macro.steps == null || macro.steps.isEmpty()) {
            stop();
            return;
        }

        // Process up to 16 instant control-flow / action steps in a single tick
        for (int hops = 0; hops < 16 && running; hops++) {
            if (currentStepIndex >= macro.steps.size()) {
                if (macro.loop) {
                    currentStepIndex = 0;
                    stepStarted = false;
                    repeatCounters.clear();
                } else {
                    stop();
                    return;
                }
            }

            com.macroslop.config.MacroStep step = macro.steps.get(currentStepIndex);
            long now = System.currentTimeMillis();

            if (!stepStarted) {
                stepStarted = true;
                stepStartMs = now;
                stepStartX = mc.player.getX();
                stepStartY = mc.player.getY();
                stepStartZ = mc.player.getZ();
                lastTickX = stepStartX;
                lastTickY = stepStartY;
                lastTickZ = stepStartZ;
                wallStuckTicks = 0;
                lagbackGraceUntilMs = 0L;
                com.macroslop.config.WallDir initDir = (step.type == com.macroslop.config.StepType.HOLD_UNTIL_WALL
                        || step.type == com.macroslop.config.StepType.WAIT_EVENT)
                        ? (step.wallDir != null ? step.wallDir : com.macroslop.config.WallDir.ANY)
                        : com.macroslop.config.WallDir.ANY;
                startedTouchingWall = hasWallInDir(mc, initDir);
                chatEventMatched = false;
                activeStepDurationMs = computeEffectiveDuration(macro, step);
                releaseMacroKeys();

                switch (step.type) {
                    case WHILE_START -> {
                        if (evaluateLoopCondition(mc, step, currentStepIndex)) {
                            if (step.loopCondition == com.macroslop.config.LoopCondition.REPEAT_N) {
                                repeatCounters.put(currentStepIndex, repeatCounters.getOrDefault(currentStepIndex, 0) + 1);
                            }
                            advanceStep(macro);
                        } else {
                            repeatCounters.remove(currentStepIndex);
                            int endIdx = findMatchingEnd(macro, currentStepIndex);
                            if (endIdx >= 0) {
                                currentStepIndex = endIdx + 1;
                                stepStarted = false;
                            } else {
                                advanceStep(macro);
                            }
                        }
                        continue;
                    }
                    case WHILE_END -> {
                        int startIdx = findMatchingStart(macro, currentStepIndex);
                        if (startIdx >= 0) {
                            currentStepIndex = startIdx;
                            stepStarted = false;
                        } else {
                            advanceStep(macro);
                        }
                        continue;
                    }
                    case WAIT, WAIT_UNTIL_POS, WAIT_EVENT -> {
                        // Nothing to press; wait for timer, coords, or event
                    }
                    case HOLD_KEYS, HOLD_UNTIL_WALL, HOLD_UNTIL_POS, HOLD_UNTIL_DELTA -> {
                        Set<KeyHolderController.HoldableKey> keys = step.getHeldKeySet();
                        for (KeyHolderController.HoldableKey k : keys) {
                            k.resolve(mc.options).setDown(true);
                            macroHeldKeys.add(k);
                        }
                    }
                    case ROTATE -> {
                        boolean doYaw = step.mode != com.macroslop.config.RotationMode.PITCH_ONLY;
                        boolean doPitch = step.mode != com.macroslop.config.RotationMode.YAW_ONLY;
                        float durSec = Math.max(0.05f, Math.min(2.0f, activeStepDurationMs / 1000.0f));
                        MacroslopClient.getController().startTo(step.yaw, step.pitch, doYaw, doPitch, durSec);
                        float targetY = doYaw ? step.yaw : mc.player.getYRot();
                        float targetP = doPitch ? step.pitch : mc.player.getXRot();
                        setSavedPerspective(targetY, targetP);
                    }
                    case HOTBAR_SLOT -> {
                        int slot = Math.max(0, Math.min(8, step.hotbarSlot));
                        mc.player.getInventory().setSelectedSlot(slot);
                        advanceStep(macro);
                        continue;
                    }
                    case ALERT -> {
                        if (step.alertSound) {
                            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 0.85f));
                        }
                        if (step.alertMessage != null && !step.alertMessage.isBlank()) {
                            mc.player.sendOverlayMessage(Component.literal("§e[Macroslop] §f" + step.alertMessage));
                        }
                        advanceStep(macro);
                        continue;
                    }
                    case COMMAND -> {
                        String cmd = step.command != null ? step.command.trim() : "";
                        if (!cmd.isEmpty() && mc.player.connection != null) {
                            if (cmd.startsWith("/")) {
                                String raw = cmd.substring(1).trim();
                                if (!raw.isEmpty()) {
                                    mc.player.connection.sendCommand(raw);
                                }
                            } else {
                                mc.player.connection.sendChat(cmd);
                            }
                        }
                        advanceStep(macro);
                        continue;
                    }
                    case SWAP_FORM -> {
                        KeyHolderController kh = MacroslopClient.getKeyHolder();
                        com.macroslop.config.PresetAction action = step.presetAction != null
                                ? step.presetAction
                                : com.macroslop.config.PresetAction.SWAP_FORM;
                        switch (action) {
                            case SWAP_FORM -> kh.swapForm(config);
                            case SET_PRIMARY -> kh.setForm(false, config);
                            case SET_ALT -> kh.setForm(true, config);
                            case START_PRESET -> kh.setPresetActive(true, config);
                            case STOP_PRESET -> kh.setPresetActive(false, config);
                        }
                        advanceStep(macro);
                        continue;
                    }
                }
            }

            // Keep keys pressed on every tick for hold steps
            if (step.type == com.macroslop.config.StepType.HOLD_KEYS
                    || step.type == com.macroslop.config.StepType.HOLD_UNTIL_WALL
                    || step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS
                    || step.type == com.macroslop.config.StepType.HOLD_UNTIL_DELTA) {
                for (KeyHolderController.HoldableKey k : macroHeldKeys) {
                    k.resolve(mc.options).setDown(true);
                }
            }

            // Update lagback & directional wall-hit detector (water-lane safe)
            com.macroslop.config.WallDir checkDir = (step.type == com.macroslop.config.StepType.HOLD_UNTIL_WALL
                    || step.type == com.macroslop.config.StepType.WAIT_EVENT)
                    ? (step.wallDir != null ? step.wallDir : com.macroslop.config.WallDir.ANY)
                    : com.macroslop.config.WallDir.ANY;
            boolean hitWall = updateWallAndLagback(mc, now, checkDir);

            boolean timedOut = step.timeoutSec > 0 && (now - stepStartMs) >= (step.timeoutSec * 1000L);

            if (step.type == com.macroslop.config.StepType.HOLD_UNTIL_WALL) {
                if (hitWall || timedOut) {
                    releaseMacroKeys();
                    advanceStep(macro);
                    continue;
                }
                return;
            }

            if (step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS
                    || step.type == com.macroslop.config.StepType.WAIT_UNTIL_POS) {
                if (timedOut || distanceToTarget(mc, step) <= step.targetRadius
                        || (step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS && step.stopOnWall && hitWall)) {
                    antiStuckTries = 0;
                    nudgeUntilMs = 0L;
                    releaseMacroKeys();
                    advanceStep(macro);
                    continue;
                }
                if (config.antiStuckNudge && step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS && !hitWall) {
                    updateAntiStuck(mc, now, config);
                }
                return;
            }

            if (step.type == com.macroslop.config.StepType.HOLD_UNTIL_DELTA) {
                if (timedOut || movedFromStart(mc, step) >= step.deltaBlocks || (step.stopOnWall && hitWall)) {
                    antiStuckTries = 0;
                    nudgeUntilMs = 0L;
                    releaseMacroKeys();
                    advanceStep(macro);
                    continue;
                }
                if (config.antiStuckNudge && !hitWall) {
                    updateAntiStuck(mc, now, config);
                }
                return;
            }

            if (step.type == com.macroslop.config.StepType.WAIT_EVENT) {
                boolean triggered = timedOut || switch (step.eventType) {
                    case REACH_Y -> Math.abs(mc.player.getY() - step.condY) <= 0.6;
                    case LAND_ON_GROUND -> mc.player.onGround();
                    case LEAVE_GROUND -> !mc.player.onGround();
                    case HIT_WALL -> hitWall;
                    case CHAT_CONTAINS -> chatEventMatched;
                };
                if (triggered) {
                    chatEventMatched = false;
                    advanceStep(macro);
                    continue;
                }
                return;
            }

            if ((now - stepStartMs) >= activeStepDurationMs) {
                releaseMacroKeys();
                advanceStep(macro);
            }
            return;
        }
    }

    private boolean evaluateLoopCondition(Minecraft mc, com.macroslop.config.MacroStep step, int stepIndex) {
        if (mc.player == null) return false;
        return switch (step.loopCondition) {
            case ABOVE_Y -> mc.player.getY() > (step.condY + 0.35);
            case BELOW_Y -> mc.player.getY() < (step.condY - 0.35);
            case NOT_AT_Y -> Math.abs(mc.player.getY() - step.condY) > 0.5;
            case NOT_ON_GROUND -> !mc.player.onGround();
            case NOT_AT_WALL -> !hasWallInDir(mc, step.wallDir != null ? step.wallDir : com.macroslop.config.WallDir.ANY);
            case REPEAT_N -> repeatCounters.getOrDefault(stepIndex, 0) < step.repeatCount;
        };
    }

    private int findMatchingEnd(com.macroslop.config.Macro macro, int startIdx) {
        int depth = 0;
        for (int i = startIdx + 1; i < macro.steps.size(); i++) {
            com.macroslop.config.StepType t = macro.steps.get(i).type;
            if (t == com.macroslop.config.StepType.WHILE_START) depth++;
            else if (t == com.macroslop.config.StepType.WHILE_END) {
                if (depth == 0) return i;
                depth--;
            }
        }
        return -1;
    }

    private int findMatchingStart(com.macroslop.config.Macro macro, int endIdx) {
        int depth = 0;
        for (int i = endIdx - 1; i >= 0; i--) {
            com.macroslop.config.StepType t = macro.steps.get(i).type;
            if (t == com.macroslop.config.StepType.WHILE_END) depth++;
            else if (t == com.macroslop.config.StepType.WHILE_START) {
                if (depth == 0) return i;
                depth--;
            }
        }
        return -1;
    }

    /**
     * Fast, lagback-safe & water-lane-safe directional wall detector.
     * - Zero start grace if you didn't start pressed against the target wall.
     * - Triggers in 2 consecutive ticks (~50-100ms) once flush against the wall and stopped on that axis.
     * - Ignores sudden server lagbacks (>= 1.2 blocks in 1 tick) for 300ms.
     */
    private boolean updateWallAndLagback(Minecraft mc, long now, com.macroslop.config.WallDir dir) {
        double cx = mc.player.getX();
        double cy = mc.player.getY();
        double cz = mc.player.getZ();

        double tickDx = cx - lastTickX;
        double tickDy = cy - lastTickY;
        double tickDz = cz - lastTickZ;
        double tickDist3d = Math.sqrt(tickDx * tickDx + tickDy * tickDy + tickDz * tickDz);

        lastTickX = cx;
        lastTickY = cy;
        lastTickZ = cz;

        // Detect server lagback / teleport pullback
        if (tickDist3d >= 1.2) {
            wallStuckTicks = 0;
            lagbackGraceUntilMs = now + 300L;
            return false;
        }

        if (now < lagbackGraceUntilMs) {
            wallStuckTicks = 0;
            return false;
        }

        boolean touchingDir = hasWallInDir(mc, dir);

        // If the step began while already touching the target wall, wait until we move off it or 200ms passes
        if (startedTouchingWall) {
            if (!touchingDir || (now - stepStartMs) >= 200L) {
                startedTouchingWall = false;
            } else {
                wallStuckTicks = 0;
                return false;
            }
        }

        boolean stoppedOnAxis;
        if (dir == com.macroslop.config.WallDir.ANY) {
            boolean hitZ = (hasWallInDir(mc, com.macroslop.config.WallDir.NORTH) || hasWallInDir(mc, com.macroslop.config.WallDir.SOUTH))
                    && Math.abs(tickDz) < 0.015;
            boolean hitX = (hasWallInDir(mc, com.macroslop.config.WallDir.EAST) || hasWallInDir(mc, com.macroslop.config.WallDir.WEST))
                    && Math.abs(tickDx) < 0.015;
            stoppedOnAxis = hitZ || hitX;
        } else {
            double axisMove = switch (dir) {
                case NORTH, SOUTH -> Math.abs(tickDz);
                case EAST, WEST -> Math.abs(tickDx);
                case UP, DOWN -> Math.abs(tickDy);
                default -> 1.0;
            };
            stoppedOnAxis = touchingDir && axisMove < 0.015;
        }

        if (stoppedOnAxis) {
            wallStuckTicks++;
            // 2 ticks (~50-100ms) confirms solid contact without false positives
            return wallStuckTicks >= 2;
        } else {
            wallStuckTicks = 0;
            return false;
        }
    }

    private boolean hasWallInDir(Minecraft mc, com.macroslop.config.WallDir dir) {
        if (mc.player == null || mc.level == null) return false;
        AABB box = mc.player.getBoundingBox();
        return switch (dir) {
            case NORTH -> !mc.level.noCollision(mc.player, box.deflate(0.06, 0.15, 0.0).move(0.0, 0.0, -0.08));
            case SOUTH -> !mc.level.noCollision(mc.player, box.deflate(0.06, 0.15, 0.0).move(0.0, 0.0, 0.08));
            case EAST -> !mc.level.noCollision(mc.player, box.deflate(0.0, 0.15, 0.06).move(0.08, 0.0, 0.0));
            case WEST -> !mc.level.noCollision(mc.player, box.deflate(0.0, 0.15, 0.06).move(-0.08, 0.0, 0.0));
            case UP -> (mc.player.verticalCollision && !mc.player.onGround())
                    || !mc.level.noCollision(mc.player, box.deflate(0.06, 0.0, 0.06).move(0.0, 0.08, 0.0));
            case DOWN -> mc.player.onGround()
                    || !mc.level.noCollision(mc.player, box.deflate(0.06, 0.0, 0.06).move(0.0, -0.08, 0.0));
            case ANY -> mc.player.horizontalCollision
                    || !mc.level.noCollision(mc.player, box.deflate(0.06, 0.15, 0.0).move(0.0, 0.0, -0.08))
                    || !mc.level.noCollision(mc.player, box.deflate(0.06, 0.15, 0.0).move(0.0, 0.0, 0.08))
                    || !mc.level.noCollision(mc.player, box.deflate(0.0, 0.15, 0.06).move(0.08, 0.0, 0.0))
                    || !mc.level.noCollision(mc.player, box.deflate(0.0, 0.15, 0.06).move(-0.08, 0.0, 0.0));
        };
    }

    private String formatTouchedWalls(Minecraft mc) {
        StringBuilder sb = new StringBuilder();
        if (hasWallInDir(mc, com.macroslop.config.WallDir.NORTH)) sb.append("N");
        if (hasWallInDir(mc, com.macroslop.config.WallDir.SOUTH)) sb.append("S");
        if (hasWallInDir(mc, com.macroslop.config.WallDir.EAST)) sb.append("E");
        if (hasWallInDir(mc, com.macroslop.config.WallDir.WEST)) sb.append("W");
        if (hasWallInDir(mc, com.macroslop.config.WallDir.UP)) sb.append("U");
        if (hasWallInDir(mc, com.macroslop.config.WallDir.DOWN)) sb.append("D");
        return sb.isEmpty() ? "none" : sb.toString();
    }

    private double distanceToTarget(Minecraft mc, com.macroslop.config.MacroStep step) {
        if (mc.player == null) return Double.MAX_VALUE;
        double dx = step.checkX ? (mc.player.getX() - step.targetX) : 0.0;
        double dy = step.checkY ? (mc.player.getY() - step.targetY) : 0.0;
        double dz = step.checkZ ? (mc.player.getZ() - step.targetZ) : 0.0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private double movedFromStart(Minecraft mc, com.macroslop.config.MacroStep step) {
        if (mc.player == null) return 0.0;
        double dx = step.checkX ? (mc.player.getX() - stepStartX) : 0.0;
        double dy = step.checkY ? (mc.player.getY() - stepStartY) : 0.0;
        double dz = step.checkZ ? (mc.player.getZ() - stepStartZ) : 0.0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void updateAntiStuck(Minecraft mc, long now, MacroslopConfig config) {
        if (mc.player == null || mc.options == null) return;
        double moved = Math.hypot(
                Math.hypot(mc.player.getX() - lastStuckCheckX, mc.player.getZ() - lastStuckCheckZ),
                mc.player.getY() - lastStuckCheckY);
        if (lastStuckProgressMs == 0L || moved >= 0.12) {
            lastStuckCheckX = mc.player.getX();
            lastStuckCheckY = mc.player.getY();
            lastStuckCheckZ = mc.player.getZ();
            lastStuckProgressMs = now;
            antiStuckTries = 0;
        } else if (nudgeUntilMs > now) {
            mc.options.keyJump.setDown(true);
        } else {
            if (nudgeUntilMs > 0L) {
                mc.options.keyJump.setDown(false);
                nudgeUntilMs = 0L;
            }
            if ((now - lastStuckProgressMs) >= 1800L) {
                lastStuckProgressMs = now;
                antiStuckTries++;
                if (antiStuckTries <= 2) {
                    nudgeUntilMs = now + 180L;
                    mc.options.keyJump.setDown(true);
                } else {
                    MacroslopClient.getFailsafes().triggerAlert(
                            "MACRO STUCK", "No movement progress for >5s", true, config);
                }
            }
        }
    }

    private void advanceStep(com.macroslop.config.Macro macro) {
        antiStuckTries = 0;
        nudgeUntilMs = 0L;
        currentStepIndex++;
        stepStarted = false;
        if (currentStepIndex >= macro.steps.size()) {
            if (macro.loop && !singleCycleMode) {
                currentStepIndex = 0;
                repeatCounters.clear();
            } else {
                stop();
            }
        }
    }

    public boolean isHudVisible(MacroslopConfig config) {
        if (!config.keyHolderShowHud) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return false;
        com.macroslop.config.Macro macro = getSelectedMacro(config);
        return macro != null && !macro.steps.isEmpty();
    }

    public void renderHud(GuiGraphicsExtractor graphics, MacroslopConfig config) {
        if (!running || !config.keyHolderShowHud) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;

        com.macroslop.config.Macro macro = getSelectedMacro(config);
        if (macro == null || macro.steps.isEmpty()) return;

        int stepNum = Math.min(currentStepIndex + 1, macro.steps.size());
        com.macroslop.config.MacroStep step = macro.steps.get(Math.min(currentStepIndex, macro.steps.size() - 1));
        String loopTag = macro.loop ? " ↻" : "";
        String lockTag = mouseLocked ? " [LOCKED]" : "";
        String extra = "";
        if (paused) {
            extra = "  (PAUSED)";
        } else if (step.type == com.macroslop.config.StepType.HOLD_UNTIL_POS
                || step.type == com.macroslop.config.StepType.WAIT_UNTIL_POS) {
            extra = String.format(Locale.ROOT, "  (%.1fm)", distanceToTarget(mc, step));
        } else if (step.type == com.macroslop.config.StepType.HOLD_UNTIL_DELTA) {
            extra = String.format(Locale.ROOT, "  (%.1f/%.1fm)", movedFromStart(mc, step), step.deltaBlocks);
        } else if (step.type == com.macroslop.config.StepType.HOLD_UNTIL_WALL) {
            extra = "  [Hit: " + formatTouchedWalls(mc) + "]";
        }
        String prefix = paused ? "⏸ " : "⚡ ";
        String text = prefix + macro.name + loopTag + lockTag + "  [" + stepNum + "/" + macro.steps.size() + "]  " + step.formatSummary() + extra;

        int accent = paused ? ModernUi.AMBER : (mouseLocked ? ModernUi.primary() : ModernUi.secondary());
        ModernUi.drawStatusBadge(graphics, mc.font, config, text, accent, ModernUi.nextStatusSlot());
    }
}
