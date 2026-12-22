package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Shared human motor-control & hardware mouse emulation utilities:
 * - Multi-octave quintic value noise (fractional Brownian motion) for non-repeating hand tremor,
 *   slight vertical ups/downs, and organic wandering curves.
 * - Real Minecraft mouse sensitivity GCD quantization with sub-step fractional remainder carry
 *   so camera motion never emits impossible micro-increments or stalls at high frame rates.
 */
public final class HumanMotion {
    private HumanMotion() {}

    /**
     * Smooth, non-repeating 1D fractal noise in [-1.0, 1.0].
     * Combines 3 incommensurate octaves so motion never looks like a robotic sine wave.
     */
    public static float fbm1D(double t, int seed) {
        double n1 = valueNoise1D(t, seed);
        double n2 = valueNoise1D(t * 2.31 + 17.3, seed + 101) * 0.50;
        double n3 = valueNoise1D(t * 5.37 + 43.7, seed + 257) * 0.25;
        return (float) ((n1 + n2 + n3) / 1.75);
    }

    private static double valueNoise1D(double t, int seed) {
        int i = (int) Math.floor(t);
        double frac = t - i;
        // C2-continuous quintic fade: zero 1st & 2nd derivatives at grid boundaries
        double u = frac * frac * frac * (frac * (frac * 6.0 - 15.0) + 10.0);
        double a = hashToUnit(i, seed);
        double b = hashToUnit(i + 1, seed);
        return a + (b - a) * u;
    }

    private static double hashToUnit(int x, int seed) {
        int h = x * 374761393 + seed * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h = h ^ (h >>> 16);
        return ((h & 0x7FFFFFFF) / (double) 0x3FFFFFFF) - 1.0;
    }

    /**
     * Computes Minecraft's exact mouse step (GCD in degrees) from the player's Sensitivity setting.
     */
    public static float computeMouseGcd(Minecraft mc) {
        double sens = 0.5;
        if (mc != null && mc.options != null && mc.options.sensitivity() != null) {
            sens = mc.options.sensitivity().get();
        }
        double f = sens * 0.6 + 0.2;
        return (float) Math.max(0.004, f * f * f * 8.0 * 0.15);
    }

    /**
     * Applies desired camera angles while optionally quantizing deltas to real hardware mouse GCD steps.
     * Sub-step fractional remainders are preserved in carry[0..1] (yaw, pitch).
     */
    public static void applyHumanRotation(LocalPlayer player, float desiredYaw, float desiredPitch, float[] carry) {
        if (player == null) return;
        float clampedTargetPitch = Mth.clamp(desiredPitch, -90.0f, 90.0f);

        MacroslopConfig cfg = MacroslopClient.getConfig();
        if (cfg == null || !cfg.useMouseGcd || carry == null || carry.length < 2) {
            player.setYRot(desiredYaw);
            player.yRotO = desiredYaw;
            player.setYHeadRot(desiredYaw);
            player.setXRot(clampedTargetPitch);
            player.xRotO = clampedTargetPitch;
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        float gcd = computeMouseGcd(mc);

        float curYaw = player.getYRot();
        float curPitch = player.getXRot();

        float rawDYaw = Mth.wrapDegrees(desiredYaw - curYaw) + carry[0];
        float rawDPitch = (clampedTargetPitch - curPitch) + carry[1];

        int stepsYaw = Math.round(rawDYaw / gcd);
        int stepsPitch = Math.round(rawDPitch / gcd);

        float stepYaw = stepsYaw * gcd;
        float stepPitch = stepsPitch * gcd;

        carry[0] = Mth.clamp(rawDYaw - stepYaw, -gcd, gcd);
        carry[1] = Mth.clamp(rawDPitch - stepPitch, -gcd, gcd);

        float newYaw = curYaw + stepYaw;
        float newPitch = Mth.clamp(curPitch + stepPitch, -90.0f, 90.0f);

        player.setYRot(newYaw);
        player.yRotO = newYaw;
        player.setYHeadRot(newYaw);
        player.setXRot(newPitch);
        player.xRotO = newPitch;
    }
}
