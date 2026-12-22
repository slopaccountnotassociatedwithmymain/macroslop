package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Critically-damped 2nd-order spring camera controller (SmoothDamp) with momentum preservation,
 * angular velocity limiting, and optional soft Bezier arc guidance.
 *
 * Eliminates sharp start-whips and abrupt stops: velocity starts at 0 (or carries smoothly from the
 * previous motion), glides organically along a soft curve, and settles softly onto the target.
 */
public class RotationController {
    private boolean active = false;

    // Target & mode
    private float targetYaw;
    private float targetPitch;
    private boolean applyYaw = true;
    private boolean applyPitch = true;

    // Spring physics state (degrees/sec) — preserved across consecutive targets for liquid continuity!
    private float yawVel = 0.0f;
    private float pitchVel = 0.0f;
    private float smoothTimeSec = 0.22f;
    private float initialAngDist = 1.0f;
    private long lastFrameNanos = 0L;

    // Asymmetric cubic Bezier C/S-curve offsets, overshoot, fractal noise & mouse GCD carry
    private float c1Yaw = 0.0f, c1Pitch = 0.0f;
    private float c2Yaw = 0.0f, c2Pitch = 0.0f;
    private float overshootYaw = 0.0f, overshootPitch = 0.0f;
    private double noiseTime = 0.0;
    private int noiseSeed = 1;
    private float settleDeadzone = 0.22f;
    private final float[] gcdCarry = new float[2];
    private boolean cancelableByMouse = true;

    // Fallback exact-easing mode (when naturalGlides is OFF)
    private boolean useExactEasing = false;
    private long startNanos = 0L;
    private long durationNanos = 350_000_000L;
    private float startYaw, deltaYaw, startPitch, deltaPitch;

    public boolean isActive() {
        return active;
    }

    public void cancel() {
        active = false;
        cancelableByMouse = true;
        yawVel = 0.0f;
        pitchVel = 0.0f;
    }

    public void startForm(com.macroslop.config.PresetForm form, MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || form == null) return;

        boolean doYaw = form.mode != com.macroslop.config.RotationMode.PITCH_ONLY;
        boolean doPitch = form.mode != com.macroslop.config.RotationMode.YAW_ONLY;
        startTo(form.yaw, form.pitch, doYaw, doPitch, config.durationSeconds);
    }

    public void startNearestCardinal(MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        float currentYaw = Mth.wrapDegrees(player.getYRot());
        float snappedYaw = Math.round(currentYaw / 90.0f) * 90.0f;
        startTo(snappedYaw, 0.0f, true, config.cardinalLevelsPitch, config.durationSeconds);
    }

    public void startTo(float targetYaw, float targetPitch, boolean doYaw, boolean doPitch, float durationSeconds) {
        MacroslopConfig cfg = MacroslopClient.getConfig();
        if (cfg != null && cfg.naturalGlides) {
            startSpringTo(targetYaw, targetPitch, doYaw, doPitch, durationSeconds, cfg.arcStrength);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        this.startYaw = player.getYRot();
        this.deltaYaw = doYaw ? Mth.wrapDegrees(targetYaw - this.startYaw) : 0.0f;
        this.startPitch = player.getXRot();
        float clampedTargetPitch = Mth.clamp(targetPitch, -90.0f, 90.0f);
        this.deltaPitch = doPitch ? (clampedTargetPitch - this.startPitch) : 0.0f;
        this.applyYaw = doYaw;
        this.applyPitch = doPitch;
        this.useExactEasing = true;
        this.cancelableByMouse = true;

        float dur = Math.max(0.05f, Math.min(2.0f, durationSeconds));
        this.durationNanos = (long) (dur * 1_000_000_000.0);
        this.startNanos = System.nanoTime();
        this.active = true;
    }

    public void startNaturalTo(float targetYaw, float targetPitch, float baseSpeedSec) {
        startNaturalTo(targetYaw, targetPitch, baseSpeedSec, false);
    }

    public void startNaturalTo(float targetYaw, float targetPitch, float baseSpeedSec, boolean cancelableByMouse) {
        MacroslopConfig cfg = MacroslopClient.getConfig();
        float arc = cfg != null ? cfg.arcStrength : 0.45f;
        startSpringTo(targetYaw, targetPitch, true, true, baseSpeedSec, arc, cancelableByMouse);
    }

    private void startSpringTo(float tgtYaw, float tgtPitch, boolean doYaw, boolean doPitch,
                               float baseDurationSec, float arcStrength) {
        startSpringTo(tgtYaw, tgtPitch, doYaw, doPitch, baseDurationSec, arcStrength, true);
    }

    private void startSpringTo(float tgtYaw, float tgtPitch, boolean doYaw, boolean doPitch,
                               float baseDurationSec, float arcStrength, boolean cancelableByMouse) {
        this.cancelableByMouse = cancelableByMouse;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;

        float curYaw = player.getYRot();
        float curPitch = player.getXRot();
        float dYaw = doYaw ? Mth.wrapDegrees(tgtYaw - curYaw) : 0.0f;
        float clampedPitch = Mth.clamp(tgtPitch, -90.0f, 90.0f);
        float dPitch = doPitch ? (clampedPitch - curPitch) : 0.0f;

        this.targetYaw = curYaw + dYaw;
        this.targetPitch = clampedPitch;
        this.applyYaw = doYaw;
        this.applyPitch = doPitch;
        this.useExactEasing = false;

        float angDist = (float) Math.hypot(dYaw, dPitch);
        this.initialAngDist = Math.max(1.0f, angDist);

        // If we were idle for >120ms, zero out stale velocity; otherwise preserve momentum smoothly!
        long now = System.nanoTime();
        if (!active || (now - lastFrameNanos) > 120_000_000L) {
            yawVel = 0.0f;
            pitchVel = 0.0f;
        }
        lastFrameNanos = now;

        // Critically-damped spring smoothTime scales gently with turn angle so big turns feel relaxed & effortless
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        float variance = 0.84f + rng.nextFloat() * 0.34f;
        float distScale = 0.72f + (float) Math.pow(Math.max(1.0f, angDist) / 35.0f, 0.35f) * 0.35f;
        this.smoothTimeSec = Mth.clamp(baseDurationSec * 0.58f * distScale * variance, 0.055f, 0.70f);
        this.noiseSeed = rng.nextInt();
        this.settleDeadzone = 0.16f + rng.nextFloat() * 0.14f;
        this.gcdCarry[0] = 0.0f;
        this.gcdCarry[1] = 0.0f;

        // Asymmetric cubic Bezier C-curves & S-curves + slight vertical ups/downs even on flat horizontal turns
        if (arcStrength > 0.01f && angDist > 2.5f && (doYaw || doPitch)) {
            float inv = 1.0f / angDist;
            float perpYaw = -dPitch * inv;
            float perpPitch = dYaw * inv;
            float sign1 = rng.nextBoolean() ? 1.0f : -1.0f;
            float sign2 = (rng.nextFloat() < 0.42f) ? -sign1 : sign1;
            float bow1 = Math.min(16.0f, angDist * (0.14f + rng.nextFloat() * 0.18f)) * arcStrength * sign1;
            float bow2 = Math.min(13.0f, angDist * (0.08f + rng.nextFloat() * 0.15f)) * arcStrength * sign2;

            float vertDir = rng.nextBoolean() ? 1.0f : -1.0f;
            float vertWave = vertDir * Math.min(3.4f, 0.42f + angDist * 0.052f) * arcStrength;

            this.c1Yaw = doYaw ? perpYaw * bow1 : 0.0f;
            this.c2Yaw = doYaw ? perpYaw * bow2 : 0.0f;
            this.c1Pitch = doPitch ? (perpPitch * bow1 * 0.60f + vertWave) : 0.0f;
            this.c2Pitch = doPitch ? (perpPitch * bow2 * 0.60f - vertWave * (0.35f + rng.nextFloat() * 0.45f)) : 0.0f;
        } else {
            this.c1Yaw = 0.0f;
            this.c1Pitch = 0.0f;
            this.c2Yaw = 0.0f;
            this.c2Pitch = 0.0f;
        }

        // Subtle natural overshoot & soft pull-back on larger turns
        MacroslopConfig cfg = MacroslopClient.getConfig();
        float overStr = cfg != null ? cfg.overshootStrength : 0.35f;
        if (angDist > 15.0f && overStr > 0.02f) {
            float inv = 1.0f / angDist;
            float overMag = Math.min(3.2f, angDist * (0.035f + rng.nextFloat() * 0.045f)) * overStr;
            this.overshootYaw = doYaw ? (dYaw * inv) * overMag : 0.0f;
            this.overshootPitch = doPitch ? (dPitch * inv) * overMag * 0.55f : 0.0f;
        } else {
            this.overshootYaw = 0.0f;
            this.overshootPitch = 0.0f;
        }

        this.active = true;
    }

    public void onMouseMoved(double dx, double dy, MacroslopConfig config) {
        if (!active || !cancelableByMouse || !config.cancelOnMouseMove) return;
        if (Math.abs(dx) > 1.5 || Math.abs(dy) > 1.5) {
            cancel();
        }
    }

    public void onRenderFrame(MacroslopConfig config) {
        if (!active) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            cancel();
            return;
        }

        if (useExactEasing) {
            long elapsed = System.nanoTime() - startNanos;
            float progress = durationNanos <= 0 ? 1.0f : (float) ((double) elapsed / (double) durationNanos);
            if (progress >= 1.0f) {
                applyExact(player, 1.0f);
                active = false;
                return;
            }
            applyExact(player, config.easing.apply(progress));
            return;
        }

        // Critically-damped 2nd-order spring step (Unity/AAA SmoothDamp formula)
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : (float) Math.min(0.04, Math.max(0.0005, (now - lastFrameNanos) / 1_000_000_000.0));
        lastFrameNanos = now;

        float curYaw = player.getYRot();
        float curPitch = player.getXRot();

        float remYaw = applyYaw ? Mth.wrapDegrees(targetYaw - curYaw) : 0.0f;
        float remPitch = applyPitch ? (targetPitch - curPitch) : 0.0f;
        float remDist = (float) Math.hypot(remYaw, remPitch);

        // Asymmetric cubic Bezier C/S-curve + overshoot envelope + velocity-modulated multi-octave jitter
        float prog = Mth.clamp(1.0f - (remDist / initialAngDist), 0.0f, 1.0f);
        float u = 1.0f - prog;
        float b1 = 3.0f * u * u * prog;
        float b2 = 3.0f * u * prog * prog;
        float overW = (float) Math.exp(-Math.pow((prog - 0.78) / 0.15, 2.0)) * (1.0f - prog) * 1.45f;

        float speedNow = (float) Math.hypot(yawVel, pitchVel);
        noiseTime += dt * (4.2 + 1.8 * Math.min(1.0f, speedNow / 190.0f));
        float jitterStr = config != null ? config.humanJitterStrength : 0.45f;
        float bell = (float) Math.sin(Math.PI * prog);
        float jitterAmp = jitterStr * (0.10f + 1.15f * bell) * Math.min(1.35f, 0.35f + initialAngDist / 48.0f);
        float jitterYaw = applyYaw ? HumanMotion.fbm1D(noiseTime, noiseSeed) * 1.45f * jitterAmp : 0.0f;
        float jitterPitch = applyPitch ? HumanMotion.fbm1D(noiseTime + 31.7, noiseSeed + 77) * 1.15f * jitterAmp : 0.0f;

        float maxSpeed = config != null ? config.maxTurnSpeedDegPerSec : 240.0f;
        float st = Math.max(0.04f, smoothTimeSec);
        float omega = 2.0f / st;
        float x = omega * dt;
        float exp = 1.0f / (1.0f + x + 0.48f * x * x + 0.235f * x * x * x);

        float nextYaw = curYaw;
        if (applyYaw) {
            float guidedTargetYaw = curYaw + remYaw + (c1Yaw * b1 + c2Yaw * b2) + (overshootYaw * overW) + jitterYaw;
            float change = curYaw - guidedTargetYaw;
            float maxChange = maxSpeed * st;
            change = Mth.clamp(change, -maxChange, maxChange);
            float temp = (yawVel + omega * change) * dt;
            yawVel = (yawVel - omega * temp) * exp;
            nextYaw = (curYaw - change) + (change + temp) * exp;
        }

        float nextPitch = curPitch;
        if (applyPitch) {
            float guidedTargetPitch = Mth.clamp(targetPitch + (c1Pitch * b1 + c2Pitch * b2) + (overshootPitch * overW) + jitterPitch, -90.0f, 90.0f);
            float change = curPitch - guidedTargetPitch;
            float maxChange = maxSpeed * st;
            change = Mth.clamp(change, -maxChange, maxChange);
            float temp = (pitchVel + omega * change) * dt;
            pitchVel = (pitchVel - omega * temp) * exp;
            nextPitch = Mth.clamp((curPitch - change) + (change + temp) * exp, -90.0f, 90.0f);
        }

        HumanMotion.applyHumanRotation(player, nextYaw, nextPitch, gcdCarry);

        // Settle organically within natural deadzone without snapping to sterile exact coordinates
        float finalRemYaw = applyYaw ? Math.abs(Mth.wrapDegrees(targetYaw - player.getYRot())) : 0.0f;
        float finalRemPitch = applyPitch ? Math.abs(targetPitch - player.getXRot()) : 0.0f;
        float endSpeed = (float) Math.hypot(yawVel, pitchVel);
        if (finalRemYaw < settleDeadzone && finalRemPitch < settleDeadzone && endSpeed < 20.0f) {
            yawVel = 0.0f;
            pitchVel = 0.0f;
            active = false;
        }
    }

    private void applyExact(LocalPlayer player, float eased) {
        if (applyYaw) {
            float newYaw = startYaw + deltaYaw * eased;
            player.setYRot(newYaw);
            player.yRotO = newYaw;
            player.setYHeadRot(newYaw);
        }
        if (applyPitch) {
            float newPitch = Mth.clamp(startPitch + deltaPitch * eased, -90.0f, 90.0f);
            player.setXRot(newPitch);
            player.xRotO = newPitch;
        }
    }
}
