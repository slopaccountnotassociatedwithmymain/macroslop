package com.macroslop;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Automatic Fishing Macro controller.
 * Uses SkyHanni-style ArmorStand / TextDisplay "!!!" hologram detection above the player's own
 * FishingHook (and/or vanilla bobber velocity dip detection) — zero sound reliance.
 */
public class FishingMacroController {
    public enum State {
        IDLE("Idle"),
        CASTING("Casting"),
        WAITING("Waiting"),
        REELING("Bite! Reeling"),
        RECASTING("Recasting");

        public final String label;
        State(String label) { this.label = label; }
    }

    private boolean running = false;
    private State state = State.IDLE;
    private long stateStartMs = 0L;
    private long scheduledActionMs = 0L;
    private long castTimeMs = 0L;
    private long lastGuiPausedMs = 0L;

    // Bobber settling tracking for vanilla bobber dip detection
    private int bobberInFluidTicks = 0;
    private double settledBobberY = Double.NaN;
    private String lastHologramText = "";

    // Teleport / world-change failsafe
    private Object lastLevelRef = null;
    private double lastPlayerX = Double.NaN;
    private double lastPlayerY = Double.NaN;
    private double lastPlayerZ = Double.NaN;

    // Session stats
    private int catchCount = 0;
    private long sessionStartMs = 0L;

    public boolean isRunning() { return running; }
    public State getState() { return state; }
    public int getCatchCount() { return catchCount; }

    public double getCatchesPerHour() {
        if (catchCount <= 0 || sessionStartMs <= 0L) return 0.0;
        double hours = Math.max(1.0 / 3600.0, (System.currentTimeMillis() - sessionStartMs) / 3_600_000.0);
        return catchCount / hours;
    }

    public void resetStats() {
        catchCount = 0;
        sessionStartMs = running ? System.currentTimeMillis() : 0L;
    }

    public void toggle(MacroslopConfig config) {
        if (running) {
            stop("Stopped");
        } else {
            start(config);
        }
    }

    public void onChatMessage(String raw, MacroslopConfig config) {
        if (!running || raw == null || raw.isEmpty() || config == null || config.fishing == null) return;
        String clean = ChatFormatting.stripFormatting(raw);
        if (clean == null) return;
        String lower = clean.toLowerCase(Locale.ROOT);
        boolean seaCreature = lower.contains("sea creature")
                || lower.contains("you caught a ")
                || lower.contains("from the water")
                || lower.contains("has surfaced")
                || lower.contains("rises from the")
                || lower.contains("stumbled upon a")
                || lower.contains("abyssal")
                || lower.contains("jawbus")
                || lower.contains("thunder")
                || lower.contains("plhlegblast");
        if (!seaCreature) return;

        Minecraft mc = Minecraft.getInstance();
        com.macroslop.config.FishingConfig fc = config.fishing;
        if (fc.seaCreatureAlert && mc != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.45f, 1.0f));
            if (mc.player != null) {
                mc.player.sendOverlayMessage(Component.literal("§c§l[SEA CREATURE] §e" + clean));
            }
        }
        if (fc.weaponSwapSlot >= 0 && fc.weaponSwapSlot <= 8 && mc != null && mc.player != null) {
            mc.player.getInventory().setSelectedSlot(fc.weaponSwapSlot);
        }
        if (fc.seaCreaturePause) {
            stop("Sea Creature!");
        }
    }

    public void start(MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || config == null) return;
        com.macroslop.config.FishingConfig fc = config.fishing;

        if (!isHoldingRod(mc)) {
            if (fc.autoSelectRod) {
                int rodSlot = findRodHotbarSlot(mc);
                if (rodSlot >= 0) {
                    mc.player.getInventory().setSelectedSlot(rodSlot);
                } else {
                    mc.player.sendOverlayMessage(Component.literal("§c[Macroslop] §fNo Fishing Rod found in hotbar!"));
                    return;
                }
            } else {
                mc.player.sendOverlayMessage(Component.literal("§c[Macroslop] §fHold a Fishing Rod to start Fishing Macro!"));
                return;
            }
        }

        running = true;
        MacroslopClient.stopOtherAutomation("fishing");
        lastGuiPausedMs = 0L;
        if (sessionStartMs <= 0L) sessionStartMs = System.currentTimeMillis();
        lastLevelRef = mc.level;
        lastPlayerX = mc.player.getX();
        lastPlayerY = mc.player.getY();
        lastPlayerZ = mc.player.getZ();
        bobberInFluidTicks = 0;
        settledBobberY = Double.NaN;
        lastHologramText = "";

        long now = System.currentTimeMillis();
        if (mc.player.fishing != null) {
            state = State.WAITING;
            stateStartMs = now;
            castTimeMs = now;
        } else {
            state = State.CASTING;
            stateStartMs = now;
            scheduledActionMs = now + 80L;
        }
        mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aFishing Macro: STARTED"));
    }

    public void stop() {
        stop(null);
    }

    public void stop(String reason) {
        if (!running && state == State.IDLE) return;
        running = false;
        state = State.IDLE;
        bobberInFluidTicks = 0;
        settledBobberY = Double.NaN;
        lastHologramText = "";
        Minecraft mc = Minecraft.getInstance();
        if (reason != null && mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §cFishing Macro: " + reason));
        }
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (!running || config == null) return;
        if (mc == null || mc.player == null || mc.level == null) {
            stop();
            return;
        }

        com.macroslop.config.FishingConfig fc = config.fishing;

        // Teleport / world-change failsafe
        if (fc.stopOnTeleport) {
            if (lastLevelRef != null && lastLevelRef != mc.level) {
                stop("World Changed");
                return;
            }
            if (!Double.isNaN(lastPlayerX)) {
                double dx = mc.player.getX() - lastPlayerX;
                double dy = mc.player.getY() - lastPlayerY;
                double dz = mc.player.getZ() - lastPlayerZ;
                if (dx * dx + dy * dy + dz * dz > 15.0 * 15.0) {
                    stop("Teleport Detected");
                    return;
                }
            }
        }
        lastLevelRef = mc.level;
        lastPlayerX = mc.player.getX();
        lastPlayerY = mc.player.getY();
        lastPlayerZ = mc.player.getZ();

        // Pause on GUI open (compensate internal timers so recast/cooldowns don't drift)
        if (fc.stopOnGuiOpen && mc.gui.screen() != null) {
            if (lastGuiPausedMs == 0L) lastGuiPausedMs = System.currentTimeMillis();
            return;
        }
        if (lastGuiPausedMs != 0L) {
            long pausedDelta = Math.max(0L, System.currentTimeMillis() - lastGuiPausedMs);
            castTimeMs += pausedDelta;
            scheduledActionMs += pausedDelta;
            stateStartMs += pausedDelta;
            lastGuiPausedMs = 0L;
        }

        // Ensure rod is still held
        if (!isHoldingRod(mc)) {
            if (fc.autoSelectRod) {
                int rodSlot = findRodHotbarSlot(mc);
                if (rodSlot >= 0) {
                    mc.player.getInventory().setSelectedSlot(rodSlot);
                } else {
                    stop("No Rod in Hotbar");
                    return;
                }
            } else {
                stop("Rod Unequipped");
                return;
            }
        }

        long now = System.currentTimeMillis();
        FishingHook hook = mc.player.fishing;

        switch (state) {
            case CASTING -> {
                if (hook != null) {
                    state = State.WAITING;
                    stateStartMs = now;
                    castTimeMs = now;
                    bobberInFluidTicks = 0;
                    settledBobberY = Double.NaN;
                    lastHologramText = "";
                } else if (now >= scheduledActionMs) {
                    useRod(mc);
                    state = State.WAITING;
                    stateStartMs = now;
                    castTimeMs = now;
                    bobberInFluidTicks = 0;
                    settledBobberY = Double.NaN;
                    lastHologramText = "";
                }
            }
            case WAITING -> {
                // Wait a tiny grace period after casting for hook entity to spawn
                if (hook == null) {
                    if (now - castTimeMs > 1200L) {
                        if (fc.autoRecast) {
                            scheduleRecast(now, fc);
                        } else {
                            stop("Hook Lost");
                        }
                    }
                    return;
                }

                // Max cast timeout failsafe (e.g. bobber landed on dry land or lagged out)
                if (fc.maxCastTimeoutSec > 0 && (now - castTimeMs) >= fc.maxCastTimeoutSec * 1000L) {
                    useRod(mc); // reel in stuck hook
                    if (fc.autoRecast) {
                        scheduleRecast(now, fc);
                    } else {
                        stop("Cast Timeout");
                    }
                    return;
                }

                boolean biteDetected = false;
                com.macroslop.config.FishingDetectionMode mode = fc.detectionMode;

                // 1. SkyHanni-style ArmorStand / TextDisplay "!!!" hologram detection near our bobber
                if (mode == com.macroslop.config.FishingDetectionMode.HOLOGRAM_ONLY
                        || mode == com.macroslop.config.FishingDetectionMode.BOTH) {
                    if (checkSkyblockHologramBite(mc, hook)) {
                        biteDetected = true;
                    }
                }

                // 2. Vanilla / SMP bobber velocity / Y-dip detection
                if (!biteDetected && (mode == com.macroslop.config.FishingDetectionMode.BOBBER_ONLY
                        || mode == com.macroslop.config.FishingDetectionMode.BOTH)) {
                    if (checkBobberDipBite(hook, now)) {
                        biteDetected = true;
                    }
                }

                if (biteDetected) {
                    int delay = randomBetween(fc.reactionMinMs, fc.reactionMaxMs);
                    state = State.REELING;
                    stateStartMs = now;
                    scheduledActionMs = now + delay;
                }
            }
            case REELING -> {
                if (now >= scheduledActionMs) {
                    if (mc.player.fishing != null) {
                        useRod(mc);
                    }
                    catchCount++;
                    if (fc.playAlertOnCatch) {
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.25f, 0.45f));
                    }
                    if (fc.autoRecast) {
                        scheduleRecast(now, fc);
                    } else {
                        stop("Caught Fish");
                    }
                }
            }
            case RECASTING -> {
                if (now >= scheduledActionMs) {
                    if (mc.player.fishing != null) {
                        // Still out — reel it in first and wait briefly
                        useRod(mc);
                        scheduledActionMs = now + 220L;
                    } else {
                        state = State.CASTING;
                        stateStartMs = now;
                        scheduledActionMs = now;
                    }
                }
            }
            case IDLE -> {}
        }
    }

    private void scheduleRecast(long now, com.macroslop.config.FishingConfig fc) {
        state = State.RECASTING;
        stateStartMs = now;
        scheduledActionMs = now + randomBetween(fc.recastMinMs, fc.recastMaxMs);
        bobberInFluidTicks = 0;
        settledBobberY = Double.NaN;
        lastHologramText = "";
    }

    /**
     * Matches SkyHanni's exact Hypixel SkyBlock fishing indicator:
     * an invisible ArmorStand (or TextDisplay) right above the player's FishingHook
     * whose custom name strips to "!!!".
     */
    private boolean checkSkyblockHologramBite(Minecraft mc, FishingHook hook) {
        if (mc.level == null) return false;
        AABB searchBox = hook.getBoundingBox().inflate(2.2, 3.0, 2.2);
        List<Entity> nearby = mc.level.getEntities(hook, searchBox,
                e -> e instanceof ArmorStand || e instanceof Display.TextDisplay);

        for (Entity e : nearby) {
            Component name = e.getCustomName();
            if (name == null) continue;
            String raw = ChatFormatting.stripFormatting(name.getString());
            if (raw == null) continue;
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) continue;

            // Track countdown text (e.g. "1.5", "0.5", "!!!") for live HUD readout
            if (trimmed.equals("!!!") || trimmed.matches("\\d+(\\.\\d+)?")) {
                lastHologramText = trimmed;
            }
            if (trimmed.equals("!!!")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Vanilla / standard SMP bobber physics bite detection:
     * waits until the bobber settles in water/lava, then detects the sharp downward velocity / Y drop.
     */
    private boolean checkBobberDipBite(FishingHook hook, long now) {
        if (now - castTimeMs < 1100L) return false;
        boolean inFluid = hook.isInWater() || hook.isInLava();
        if (!inFluid) {
            bobberInFluidTicks = 0;
            settledBobberY = Double.NaN;
            return false;
        }

        bobberInFluidTicks++;
        double vy = hook.getDeltaMovement().y;
        double y = hook.getY();

        if (bobberInFluidTicks < 12) {
            settledBobberY = Double.isNaN(settledBobberY) ? y : (settledBobberY * 0.7 + y * 0.3);
            return false;
        }

        if (vy < -0.055 || (!Double.isNaN(settledBobberY) && y < settledBobberY - 0.16)) {
            return true;
        }

        // Slowly track gentle bobbing baseline
        if (Math.abs(vy) < 0.03) {
            settledBobberY = settledBobberY * 0.9 + y * 0.1;
        }
        return false;
    }

    private static void useRod(Minecraft mc) {
        if (mc.gameMode == null || mc.player == null) return;
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
    }

    public static boolean isHoldingRod(Minecraft mc) {
        if (mc == null || mc.player == null) return false;
        ItemStack stack = mc.player.getMainHandItem();
        return stack != null && stack.getItem() instanceof FishingRodItem;
    }

    public static int findRodHotbarSlot(Minecraft mc) {
        if (mc == null || mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack != null && stack.getItem() instanceof FishingRodItem) {
                return i;
            }
        }
        return -1;
    }

    private static int randomBetween(int min, int max) {
        if (max <= min) return Math.max(0, min);
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    public boolean isHudVisible(MacroslopConfig config) {
        if (!running || config == null || !config.keyHolderShowHud) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && mc.gui.screen() == null;
    }

    public void renderHud(GuiGraphicsExtractor graphics, MacroslopConfig config) {
        if (!isHudVisible(config)) return;
        Minecraft mc = Minecraft.getInstance();

        String holo = lastHologramText.isEmpty() ? "" : ("  [" + lastHologramText + "]");
        String text = String.format(Locale.ROOT, "🎣 Fishing: %s%s  •  %d caught (%.0f/h)",
                state.label, holo, catchCount, getCatchesPerHour());

        int accent = (state == State.REELING) ? ModernUi.AMBER : ModernUi.primary();
        ModernUi.drawStatusBadge(graphics, mc.font, config, text, accent, ModernUi.nextStatusSlot());
    }
}
