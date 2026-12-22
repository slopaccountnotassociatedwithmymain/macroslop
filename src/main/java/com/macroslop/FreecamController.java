package com.macroslop;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Macro-Safe Showcase Freecam:
 * Detaches the visual camera so you can fly around freely (WASD + Space/Shift + Mouse + Scroll speed)
 * and watch your character run macros in full 3rd-person, without stealing any macro KeyMappings or
 * disturbing RotationController / PathWalker.
 */
public class FreecamController {
    private boolean active = false;
    private boolean followPlayer = false;
    private double x = 0.0, y = 0.0, z = 0.0;
    private float yaw = 0.0f, pitch = 0.0f;
    private float flySpeed = 10.0f;

    private double lastPlayerX = 0.0, lastPlayerY = 0.0, lastPlayerZ = 0.0;
    private long lastFrameNanos = 0L;

    // Physical freecam flight keys (intercepted from KeyboardHandler so macro KeyMappings stay untouched)
    private boolean keyForward = false;
    private boolean keyBack = false;
    private boolean keyLeft = false;
    private boolean keyRight = false;
    private boolean keyUp = false;
    private boolean keyDown = false;
    private boolean keyBoost = false;

    public boolean isActive() { return active; }
    public boolean isFollowPlayer() { return followPlayer; }
    public double getX() { return x; }
    public double getY() { return y; }
    public double getZ() { return z; }
    public float getYaw() { return yaw; }
    public float getPitch() { return pitch; }

    public void setFollowPlayer(boolean follow) {
        this.followPlayer = follow;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            this.lastPlayerX = mc.player.getX();
            this.lastPlayerY = mc.player.getY();
            this.lastPlayerZ = mc.player.getZ();
            if (active) {
                mc.player.sendOverlayMessage(Component.literal(
                        "§b[Macroslop] §fFreecam Mode: " + (follow ? "§aFollow Player" : "§eFree Fly")));
            }
        }
    }

    public void toggle() {
        if (active) {
            disable();
        } else {
            enable();
        }
    }

    public void enable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;

        Vec3 eye = mc.player.getEyePosition();
        float pYaw = mc.player.getYRot();
        float pPitch = Mth.clamp(mc.player.getXRot(), -60.0f, 60.0f);

        // Spawn camera ~3.5 blocks behind & slightly above player so you immediately see your character in 3rd-person
        double rad = Math.toRadians(pYaw);
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        this.x = eye.x - fx * 3.5;
        this.y = eye.y + 1.4;
        this.z = eye.z - fz * 3.5;
        this.yaw = pYaw;
        this.pitch = Mth.clamp(pPitch + 16.0f, -89.0f, 89.0f);

        this.lastPlayerX = mc.player.getX();
        this.lastPlayerY = mc.player.getY();
        this.lastPlayerZ = mc.player.getZ();
        this.lastFrameNanos = System.nanoTime();
        clearKeys();
        this.active = true;

        mc.player.sendOverlayMessage(Component.literal(
                "§b[Macroslop] §aMacro Freecam: ON §7(WASD+Space/Shift fly • Scroll speed • R Follow)"));
    }

    public void disable() {
        boolean was = active;
        active = false;
        clearKeys();
        Minecraft mc = Minecraft.getInstance();
        if (was && mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §cMacro Freecam: OFF"));
        }
    }

    public void clearKeys() {
        keyForward = false;
        keyBack = false;
        keyLeft = false;
        keyRight = false;
        keyUp = false;
        keyDown = false;
        keyBoost = false;
    }

    public void onClientTick(Minecraft mc) {
        if (!active) return;
        if (mc == null || mc.player == null || mc.level == null) {
            disable();
            return;
        }
        if (mc.gui.screen() != null) {
            clearKeys();
        }
    }

    /**
     * Intercepts physical flight keys when Freecam is active and no GUI screen is open.
     * Returns true if the key event was consumed by Freecam (so it won't touch player KeyMappings).
     */
    public boolean handlePhysicalKey(int key, int action) {
        if (!active) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui.screen() != null) {
            clearKeys();
            return false;
        }
        boolean down = (action != InputConstants.RELEASE);
        switch (key) {
            case InputConstants.KEY_W -> { keyForward = down; return true; }
            case InputConstants.KEY_S -> { keyBack = down; return true; }
            case InputConstants.KEY_A -> { keyLeft = down; return true; }
            case InputConstants.KEY_D -> { keyRight = down; return true; }
            case InputConstants.KEY_SPACE -> { keyUp = down; return true; }
            case InputConstants.KEY_LSHIFT -> { keyDown = down; return true; }
            case InputConstants.KEY_LCONTROL -> { keyBoost = down; return true; }
            case InputConstants.KEY_R -> {
                if (action == InputConstants.PRESS) {
                    setFollowPlayer(!followPlayer);
                }
                return true;
            }
            default -> { return false; }
        }
    }

    public void onMouseDelta(double dx, double dy, Minecraft mc) {
        if (!active || mc == null) return;
        double sens = mc.options.sensitivity().get() * 0.6 + 0.2;
        double scale = sens * sens * sens * 8.0 * 0.15;
        yaw = Mth.wrapDegrees((float) (yaw + dx * scale));
        double invert = mc.options.invertMouseY().get() ? -1.0 : 1.0;
        pitch = Mth.clamp((float) (pitch + dy * scale * invert), -89.9f, 89.9f);
    }

    public void adjustSpeed(double scrollY) {
        if (!active) return;
        flySpeed = Mth.clamp(flySpeed + (float) (scrollY * 1.5), 2.0f, 40.0f);
    }

    public void onCameraFrame() {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;

        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L ? 0.016 : Math.min(0.05, Math.max(0.0005, (now - lastFrameNanos) / 1_000_000_000.0));
        lastFrameNanos = now;

        // Optional Follow Player mode: move camera along with player's position delta
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        if (followPlayer) {
            x += (px - lastPlayerX);
            y += (py - lastPlayerY);
            z += (pz - lastPlayerZ);
        }
        lastPlayerX = px;
        lastPlayerY = py;
        lastPlayerZ = pz;

        if (mc.gui.screen() != null) return;

        double fwd = (keyForward ? 1.0 : 0.0) - (keyBack ? 1.0 : 0.0);
        double strafe = (keyLeft ? 1.0 : 0.0) - (keyRight ? 1.0 : 0.0);
        double vert = (keyUp ? 1.0 : 0.0) - (keyDown ? 1.0 : 0.0);

        if (fwd != 0.0 || strafe != 0.0 || vert != 0.0) {
            double yawRad = Math.toRadians(yaw);
            double pitchRad = Math.toRadians(pitch);
            // 3D forward vector along camera look direction
            double fx = -Math.sin(yawRad) * Math.cos(pitchRad);
            double fy = -Math.sin(pitchRad);
            double fz = Math.cos(yawRad) * Math.cos(pitchRad);
            // Horizontal left vector
            double lx = Math.cos(yawRad);
            double lz = Math.sin(yawRad);

            double mx = fx * fwd + lx * strafe;
            double my = fy * fwd + vert;
            double mz = fz * fwd + lz * strafe;

            double len = Math.sqrt(mx * mx + my * my + mz * mz);
            if (len > 1e-4) {
                double speed = flySpeed * (keyBoost ? 2.2 : 1.0) * dt;
                x += (mx / len) * speed;
                y += (my / len) * speed;
                z += (mz / len) * speed;
            }
        }
    }

    public void renderHud(GuiGraphicsExtractor graphics, MacroslopConfig config) {
        if (!active || config == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;
        String mode = followPlayer ? "Follow" : "Free Fly";
        String text = String.format(Locale.ROOT, "🎥 Freecam • %s (%.0f b/s) • R: Mode", mode, flySpeed);
        ModernUi.drawStatusBadge(graphics, mc.font, config, text, ModernUi.primary(), ModernUi.nextStatusSlot());
    }
}
