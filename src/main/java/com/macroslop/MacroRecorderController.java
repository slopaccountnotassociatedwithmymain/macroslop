package com.macroslop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Full Macro Recorder & Smooth-Interpolated Player!
 * - Arms on Record and starts capturing on your FIRST action (key press, mouse move, or slot switch).
 * - Saves your exact starting position (startX, startY, startZ) on Frame 0.
 * - When looping, if you aren't already back on the starting block (> 1.2m away), automatically walks
 *   you back to the starting block using Mini-A* PathWalker before seamlessly starting the next loop!
 */
public class MacroRecorderController {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Path RECORDINGS_PATH = FabricLoader.getInstance()
            .getConfigDir().resolve("macroslop_recordings.json");
    private static final int MAX_RECORD_TICKS = 20 * 60 * 10; // up to 10 minutes per recording

    private static final int K_UP     = 1 << 0;
    private static final int K_DOWN   = 1 << 1;
    private static final int K_LEFT   = 1 << 2;
    private static final int K_RIGHT  = 1 << 3;
    private static final int K_JUMP   = 1 << 4;
    private static final int K_SNEAK  = 1 << 5;
    private static final int K_SPRINT = 1 << 6;
    private static final int K_ATTACK = 1 << 7;
    private static final int K_USE    = 1 << 8;

    public static class RecordedFrame {
        public float y;   // yaw
        public float p;   // pitch
        public int k;     // key bitmask
        public byte s;    // hotbar slot 0..8

        public RecordedFrame() {}

        public RecordedFrame(float yaw, float pitch, int keys, int slot) {
            this.y = yaw;
            this.p = pitch;
            this.k = keys;
            this.s = (byte) slot;
        }
    }

    public static class Recording {
        public String name = "Recording 1";
        public boolean loop = true;
        public boolean hasStartPos = false;
        public double startX = 0.0;
        public double startY = 0.0;
        public double startZ = 0.0;
        public float playbackSpeed = 1.0f;
        public boolean humanize = true;
        public int endMacroIndex = -1;
        public List<RecordedFrame> frames = new ArrayList<>();

        public Recording() {}
        public Recording(String name, boolean loop) {
            this.name = name;
            this.loop = loop;
        }

        public double durationSec() {
            return frames != null ? (frames.size() / 20.0) : 0.0;
        }
    }

    private final PathWalker returnWalker = new PathWalker();

    private List<Recording> recordings = new ArrayList<>();
    private int selectedIndex = 0;

    // Recording state (armed -> capturing on first action)
    private boolean armed = false;
    private boolean recording = false;
    private Recording activeRecording = null;
    private float armedYaw = 0.0f;
    private float armedPitch = 0.0f;
    private int armedSlot = 0;

    // Playback state
    private boolean playing = false;
    private boolean returningToStart = false;
    private boolean aligningToStart = false;
    private boolean waitingForEndMacro = false;
    private Recording playbackTarget = null;
    private int playIndex = 0;
    private double frameAccumulator = 0.0;
    private double humanizePhase = 0.0;
    private int humanizeSeed = 1;
    private final float[] gcdCarry = new float[2];
    private int lastPlaybackMask = 0;
    private long lastTickNanos = 0L;
    private float prevYaw, prevPitch, nextYaw, nextPitch;
    private boolean hasInterpAngles = false;

    // Teleport / world-change failsafe
    private Object lastLevelRef = null;
    private double lastX = Double.NaN, lastY = Double.NaN, lastZ = Double.NaN;

    public MacroRecorderController() {
        load();
    }

    public List<Recording> getRecordings() { return recordings; }
    public int getSelectedIndex() { return selectedIndex; }
    public boolean isRecording() { return recording || armed; }
    public boolean isArmed() { return armed && !recording; }
    public boolean isPlaying() { return playing; }

    public Recording getSelected() {
        if (recordings.isEmpty()) return null;
        if (selectedIndex < 0 || selectedIndex >= recordings.size()) selectedIndex = 0;
        return recordings.get(selectedIndex);
    }

    public void select(int index) {
        if (index >= 0 && index < recordings.size()) {
            selectedIndex = index;
        }
    }

    public void delete(int index) {
        if (index < 0 || index >= recordings.size()) return;
        Recording target = recordings.get(index);
        if (playing && playbackTarget == target) stopPlayback();
        recordings.remove(index);
        if (selectedIndex >= recordings.size()) selectedIndex = Math.max(0, recordings.size() - 1);
        save();
    }

    public void toggleRecording() {
        if (recording || armed) {
            stopRecording();
        } else {
            startRecording();
        }
    }

    public void startRecording() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;
        if (playing) stopPlayback();

        String name = "Recording " + (recordings.size() + 1);
        activeRecording = new Recording(name, true);
        armed = true;
        recording = false;
        armedYaw = mc.player.getYRot();
        armedPitch = mc.player.getXRot();
        armedSlot = mc.player.getInventory().getSelectedSlot();
        mc.player.sendOverlayMessage(Component.literal("§e● [Macroslop] §fRecorder ARMED — move, look, or click to begin!"));
    }

    public void stopRecording() {
        if (!recording && !armed) return;
        boolean wasCapturing = recording;
        armed = false;
        recording = false;
        Minecraft mc = Minecraft.getInstance();
        if (wasCapturing && activeRecording != null && activeRecording.frames.size() >= 2) {
            recordings.add(activeRecording);
            selectedIndex = recordings.size() - 1;
            save();
            if (mc != null && mc.player != null) {
                mc.player.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                        "§a✔ [Macroslop] §fSaved '%s' (%.1fs, %d frames)",
                        activeRecording.name, activeRecording.durationSec(), activeRecording.frames.size())));
            }
        } else if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("§e[Macroslop] §fRecording cancelled."));
        }
        activeRecording = null;
    }

    public void togglePlayback(MacroslopConfig config) {
        if (playing) {
            stopPlayback();
        } else {
            startPlayback(getSelected(), config);
        }
    }

    public void trimEndSeconds(Recording rec, double seconds) {
        if (rec == null || rec.frames == null || rec.frames.isEmpty()) return;
        int remove = Math.max(1, (int) Math.round(seconds * 20.0));
        int targetSize = Math.max(5, rec.frames.size() - remove);
        while (rec.frames.size() > targetSize) {
            rec.frames.remove(rec.frames.size() - 1);
        }
        save();
    }

    public void startPlayback(Recording rec, MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;
        if (rec == null || rec.frames == null || rec.frames.isEmpty()) {
            mc.player.sendOverlayMessage(Component.literal("§c[Macroslop] §fNo recording selected to play!"));
            return;
        }
        if (recording || armed) stopRecording();
        MacroslopClient.stopOtherAutomation("recorder");

        playbackTarget = rec;
        playIndex = 0;
        frameAccumulator = 0.0;
        humanizePhase = Math.random() * 100.0;
        humanizeSeed = java.util.concurrent.ThreadLocalRandom.current().nextInt();
        gcdCarry[0] = 0.0f;
        gcdCarry[1] = 0.0f;
        waitingForEndMacro = false;
        lastPlaybackMask = 0;
        playing = true;
        returningToStart = false;
        aligningToStart = false;
        returnWalker.stop(mc);
        hasInterpAngles = false;
        lastTickNanos = System.nanoTime();
        lastLevelRef = mc.level;
        lastX = mc.player.getX();
        lastY = mc.player.getY();
        lastZ = mc.player.getZ();

        RecordedFrame first = rec.frames.get(0);
        prevYaw = mc.player.getYRot();
        prevPitch = mc.player.getXRot();
        nextYaw = first.y;
        nextPitch = first.p;

        if (rec.hasStartPos) {
            double dx = mc.player.getX() - rec.startX;
            double dy = mc.player.getY() - rec.startY;
            double dz = mc.player.getZ() - rec.startZ;
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) > 1.35) {
                BlockPos startBlock = BlockPos.containing(rec.startX, rec.startY, rec.startZ);
                if (returnWalker.startTo(mc, startBlock, 1)) {
                    returningToStart = true;
                    mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aWalking to start & playing: §f" + rec.name));
                    return;
                }
            }
        }

        beginStartAngleGlide(mc, first, config);
        mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aPlaying Recording: §f" + rec.name));
    }

    private void beginStartAngleGlide(Minecraft mc, RecordedFrame first, MacroslopConfig config) {
        if (mc == null || mc.player == null || first == null) return;
        float dYaw = Math.abs(Mth.wrapDegrees(first.y - mc.player.getYRot()));
        float dPitch = Math.abs(first.p - mc.player.getXRot());
        if (dYaw > 1.5f || dPitch > 1.5f) {
            float glideSec = Math.min(0.45f, config != null ? config.durationSeconds : 0.35f);
            MacroslopClient.getController().startNaturalTo(first.y, first.p, Math.max(0.12f, glideSec), false);
            aligningToStart = true;
            hasInterpAngles = false;
        } else {
            aligningToStart = false;
            hasInterpAngles = true;
            lastTickNanos = System.nanoTime();
        }
    }

    public void stopPlayback() {
        if (!playing) return;
        playing = false;
        returningToStart = false;
        aligningToStart = false;
        waitingForEndMacro = false;
        lastPlaybackMask = 0;
        playbackTarget = null;
        hasInterpAngles = false;
        MacroslopClient.getController().cancel();
        Minecraft mc = Minecraft.getInstance();
        returnWalker.stop(mc);
        releaseAllKeys(mc);
        if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §cRecording Playback Stopped"));
        }
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (mc == null || mc.player == null || mc.level == null) {
            if (recording || armed) stopRecording();
            if (playing) stopPlayback();
            return;
        }

        // 1. ARMED: wait until the player performs their first real action (move/look/click/slot)
        if (armed && !recording && activeRecording != null) {
            if (mc.gui.screen() != null) {
                armedYaw = mc.player.getYRot();
                armedPitch = mc.player.getXRot();
                armedSlot = mc.player.getInventory().getSelectedSlot();
                return;
            }
            int mask = readKeyMask(mc);
            float dYaw = Math.abs(Mth.wrapDegrees(mc.player.getYRot() - armedYaw));
            float dPitch = Math.abs(mc.player.getXRot() - armedPitch);
            boolean slotChanged = mc.player.getInventory().getSelectedSlot() != armedSlot;

            if (mask != 0 || dYaw > 0.35f || dPitch > 0.35f || slotChanged) {
                // First action detected! Save exact starting block & begin capturing immediately!
                activeRecording.hasStartPos = true;
                activeRecording.startX = mc.player.getX();
                activeRecording.startY = mc.player.getY();
                activeRecording.startZ = mc.player.getZ();
                armed = false;
                recording = true;
                mc.player.sendOverlayMessage(Component.literal("§c● [Macroslop] §fRecording LIVE!"));
                captureFrame(mc, mask);
            }
            return;
        }

        // 2. RECORDING: capture 20Hz input & camera frames
        if (recording && activeRecording != null) {
            if (mc.gui.screen() != null) return;
            captureFrame(mc, readKeyMask(mc));
            if (activeRecording.frames.size() >= MAX_RECORD_TICKS) {
                stopRecording();
            }
            return;
        }

        // 3. PLAYBACK (including Mini-A* return-to-start between loops!)
        if (playing && playbackTarget != null) {
            if (config != null && config.macroStopOnTeleport) {
                if (lastLevelRef != null && lastLevelRef != mc.level) {
                    stopPlayback();
                    return;
                }
                if (!Double.isNaN(lastX)) {
                    double dx = mc.player.getX() - lastX;
                    double dy = mc.player.getY() - lastY;
                    double dz = mc.player.getZ() - lastZ;
                    if (dx * dx + dy * dy + dz * dz > 16.0 * 16.0) {
                        stopPlayback();
                        return;
                    }
                }
            }
            lastLevelRef = mc.level;
            lastX = mc.player.getX();
            lastY = mc.player.getY();
            lastZ = mc.player.getZ();

            if (config != null && config.keyHolderReleaseOnGui && mc.gui.screen() != null) {
                releaseAllKeys(mc);
                if (returningToStart) returnWalker.stop(mc);
                return;
            }

            // Waiting for chained end-of-loop step macro to complete cleanly
            if (waitingForEndMacro) {
                if (MacroslopClient.getMacroController().isRunning()) {
                    return;
                }
                waitingForEndMacro = false;
                playIndex = 0;
                frameAccumulator = 0.0;
                if (playbackTarget.hasStartPos) {
                    double dx = mc.player.getX() - playbackTarget.startX;
                    double dy = mc.player.getY() - playbackTarget.startY;
                    double dz = mc.player.getZ() - playbackTarget.startZ;
                    if (Math.sqrt(dx * dx + dy * dy + dz * dz) > 1.35) {
                        BlockPos startBlock = BlockPos.containing(
                                playbackTarget.startX, playbackTarget.startY, playbackTarget.startZ);
                        if (returnWalker.startTo(mc, startBlock, 1)) {
                            returningToStart = true;
                            return;
                        }
                    }
                }
                beginStartAngleGlide(mc, playbackTarget.frames.get(0), config);
                return;
            }

            // Returning to starting block via Mini-A* PathWalker before next loop
            if (returningToStart) {
                PathWalker.Status ws = returnWalker.tick(mc);
                if (ws == PathWalker.Status.ARRIVED || ws == PathWalker.Status.FAILED || ws == PathWalker.Status.IDLE) {
                    returnWalker.stop(mc);
                    returningToStart = false;
                    playIndex = 0;
                    frameAccumulator = 0.0;
                    // Smoothly glide into Frame 0's starting angle
                    RecordedFrame first = playbackTarget.frames.get(0);
                    prevYaw = mc.player.getYRot();
                    prevPitch = mc.player.getXRot();
                    nextYaw = first.y;
                    nextPitch = first.p;
                    beginStartAngleGlide(mc, first, config);
                }
                return;
            }

            if (aligningToStart) {
                if (MacroslopClient.getController().isActive()) {
                    return;
                }
                aligningToStart = false;
                hasInterpAngles = true;
                lastTickNanos = System.nanoTime();
            }

            if (playIndex >= playbackTarget.frames.size()) {
                if (playbackTarget.loop) {
                    // Optional end-of-loop macro chain (e.g., sell/compact/re-buff between loops)
                    if (playbackTarget.endMacroIndex >= 0 && config != null && config.macros != null
                            && playbackTarget.endMacroIndex < config.macros.size()) {
                        releaseAllKeys(mc);
                        lastPlaybackMask = 0;
                        hasInterpAngles = false;
                        waitingForEndMacro = true;
                        MacroslopClient.getMacroController().runSingleCycle(playbackTarget.endMacroIndex, config);
                        return;
                    }
                    // Check if we need to walk back to the starting block before looping!
                    if (playbackTarget.hasStartPos) {
                        double dx = mc.player.getX() - playbackTarget.startX;
                        double dy = mc.player.getY() - playbackTarget.startY;
                        double dz = mc.player.getZ() - playbackTarget.startZ;
                        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (dist > 1.35) {
                            releaseAllKeys(mc);
                            lastPlaybackMask = 0;
                            hasInterpAngles = false;
                            BlockPos startBlock = BlockPos.containing(
                                    playbackTarget.startX, playbackTarget.startY, playbackTarget.startZ);
                            if (returnWalker.startTo(mc, startBlock, 1)) {
                                returningToStart = true;
                                return;
                            }
                        }
                    }
                    playIndex = 0;
                    frameAccumulator = 0.0;
                    beginStartAngleGlide(mc, playbackTarget.frames.get(0), config);
                    if (aligningToStart) return;
                } else {
                    stopPlayback();
                    return;
                }
            }

            RecordedFrame f = playbackTarget.frames.get(playIndex);
            prevYaw = mc.player.getYRot();
            prevPitch = mc.player.getXRot();
            float yawTarget = f.y;
            float pitchTarget = f.p;
            if (playbackTarget.humanize) {
                float jStr = config != null ? Math.max(0.15f, config.humanJitterStrength) : 0.45f;
                humanizePhase += 0.13;
                yawTarget += HumanMotion.fbm1D(humanizePhase, humanizeSeed) * 0.72f * jStr;
                pitchTarget = Mth.clamp(pitchTarget
                        + HumanMotion.fbm1D(humanizePhase * 0.82 + 29.1, humanizeSeed + 61) * 0.52f * jStr,
                        -90.0f, 90.0f);
            }
            nextYaw = yawTarget;
            nextPitch = pitchTarget;
            hasInterpAngles = true;
            lastTickNanos = System.nanoTime();
            lastPlaybackMask = f.k;

            if (f.s >= 0 && f.s <= 8 && mc.player.getInventory().getSelectedSlot() != f.s) {
                mc.player.getInventory().setSelectedSlot(f.s);
            }
            applyKeyMask(mc, f.k);

            double speed = Math.max(0.85, Math.min(1.15, playbackTarget.playbackSpeed > 0 ? playbackTarget.playbackSpeed : 1.0));
            if (playbackTarget.humanize) {
                speed *= (1.0 + 0.03 * HumanMotion.fbm1D(humanizePhase * 0.4, humanizeSeed + 19));
            }
            frameAccumulator += speed;
            int advance = (int) Math.floor(frameAccumulator);
            frameAccumulator -= advance;
            playIndex += Math.max(1, advance);
        }
    }

    private static void applyKeyMask(Minecraft mc, int mask) {
        mc.options.keyUp.setDown((mask & K_UP) != 0);
        mc.options.keyDown.setDown((mask & K_DOWN) != 0);
        mc.options.keyLeft.setDown((mask & K_LEFT) != 0);
        mc.options.keyRight.setDown((mask & K_RIGHT) != 0);
        mc.options.keyJump.setDown((mask & K_JUMP) != 0);
        mc.options.keyShift.setDown((mask & K_SNEAK) != 0);
        mc.options.keySprint.setDown((mask & K_SPRINT) != 0);
        mc.options.keyAttack.setDown((mask & K_ATTACK) != 0);
        mc.options.keyUse.setDown((mask & K_USE) != 0);
    }

    public void reapplyIfHeld(InputConstants.Key key) {
        if (!playing || aligningToStart || returningToStart || key == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.gui.screen() != null) return;
        if ((lastPlaybackMask & K_UP) != 0 && mc.options.keyUp.matches(key)) mc.options.keyUp.setDown(true);
        if ((lastPlaybackMask & K_DOWN) != 0 && mc.options.keyDown.matches(key)) mc.options.keyDown.setDown(true);
        if ((lastPlaybackMask & K_LEFT) != 0 && mc.options.keyLeft.matches(key)) mc.options.keyLeft.setDown(true);
        if ((lastPlaybackMask & K_RIGHT) != 0 && mc.options.keyRight.matches(key)) mc.options.keyRight.setDown(true);
        if ((lastPlaybackMask & K_JUMP) != 0 && mc.options.keyJump.matches(key)) mc.options.keyJump.setDown(true);
        if ((lastPlaybackMask & K_SNEAK) != 0 && mc.options.keyShift.matches(key)) mc.options.keyShift.setDown(true);
        if ((lastPlaybackMask & K_SPRINT) != 0 && mc.options.keySprint.matches(key)) mc.options.keySprint.setDown(true);
        if ((lastPlaybackMask & K_ATTACK) != 0 && mc.options.keyAttack.matches(key)) mc.options.keyAttack.setDown(true);
        if ((lastPlaybackMask & K_USE) != 0 && mc.options.keyUse.matches(key)) mc.options.keyUse.setDown(true);
    }

    private void captureFrame(Minecraft mc, int mask) {
        activeRecording.frames.add(new RecordedFrame(
                mc.player.getYRot(),
                mc.player.getXRot(),
                mask,
                mc.player.getInventory().getSelectedSlot()));
    }

    private static int readKeyMask(Minecraft mc) {
        int mask = 0;
        if (mc.options.keyUp.isDown()) mask |= K_UP;
        if (mc.options.keyDown.isDown()) mask |= K_DOWN;
        if (mc.options.keyLeft.isDown()) mask |= K_LEFT;
        if (mc.options.keyRight.isDown()) mask |= K_RIGHT;
        if (mc.options.keyJump.isDown()) mask |= K_JUMP;
        if (mc.options.keyShift.isDown()) mask |= K_SNEAK;
        if (mc.options.keySprint.isDown()) mask |= K_SPRINT;
        if (mc.options.keyAttack.isDown()) mask |= K_ATTACK;
        if (mc.options.keyUse.isDown()) mask |= K_USE;
        return mask;
    }

    public void onRenderFrame() {
        if (!playing) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;

        if (returningToStart) {
            returnWalker.onRenderFrame(mc);
            return;
        }
        if (aligningToStart || waitingForEndMacro || !hasInterpAngles) return;

        float t = (float) Math.min(1.0, Math.max(0.0, (System.nanoTime() - lastTickNanos) / 50_000_000.0));
        float dYaw = Mth.wrapDegrees(nextYaw - prevYaw);
        float yaw = prevYaw + dYaw * t;
        float pitch = Mth.clamp(prevPitch + (nextPitch - prevPitch) * t, -90.0f, 90.0f);
        HumanMotion.applyHumanRotation(mc.player, yaw, pitch, gcdCarry);
    }

    private static void releaseAllKeys(Minecraft mc) {
        com.macroslop.input.InputController.releaseAllKeys(mc);
    }

    public void renderHud(GuiGraphicsExtractor g, MacroslopConfig config) {
        if ((!armed && !recording && !playing) || config == null || !config.keyHolderShowHud) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;

        String text;
        int accent;
        if (armed && !recording) {
            text = "● ARMED  •  Waiting for first action...";
            accent = ModernUi.AMBER;
        } else if (recording && activeRecording != null) {
            text = String.format(Locale.ROOT, "● REC  %.1fs  (%d frames)",
                    activeRecording.durationSec(), activeRecording.frames.size());
            accent = ModernUi.danger();
        } else if (playing && returningToStart && playbackTarget != null) {
            text = "↩ Returning to Start  •  " + playbackTarget.name;
            accent = ModernUi.primary();
        } else if (playing && playbackTarget != null) {
            text = String.format(Locale.ROOT, "▶ PLAY: %s%s  [%d/%d]",
                    playbackTarget.name, playbackTarget.loop ? " ↻" : "",
                    Math.min(playIndex, playbackTarget.frames.size()), playbackTarget.frames.size());
            accent = ModernUi.success();
        } else {
            return;
        }

        ModernUi.drawStatusBadge(g, mc.font, config, text, accent, ModernUi.nextStatusSlot());
    }

    public void load() {
        Path source = RECORDINGS_PATH;
        try {
            if (Files.exists(source)) {
                try (Reader r = Files.newBufferedReader(source)) {
                    Type listType = new TypeToken<List<Recording>>() {}.getType();
                    List<Recording> loaded = GSON.fromJson(r, listType);
                    if (loaded != null) {
                        recordings = loaded;
                    }
                }
            }
        } catch (Exception ignored) {
            recordings = new ArrayList<>();
        }
    }

    public void save() {
        try {
            Files.createDirectories(RECORDINGS_PATH.getParent());
            Path tmp = RECORDINGS_PATH.resolveSibling("recordings.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp)) {
                GSON.toJson(recordings, w);
            }
            try {
                Files.move(tmp, RECORDINGS_PATH, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception atomicUnsupported) {
                Files.move(tmp, RECORDINGS_PATH, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ignored) {
        }
    }
}
