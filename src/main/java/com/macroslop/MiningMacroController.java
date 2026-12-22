package com.macroslop;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dwarven Mines Mithril & Classic Ore Vein Miner using Macroslop's RotationController,
 * visible face-center targeting, organic timing/jitter, Titanium re-click pause, Pickobulus presets,
 * Mini-A* local vein walking, and Custom Routes with AOTE / Walk travel.
 */
public class MiningMacroController {
    public enum State {
        IDLE("Idle"),
        SEARCHING("Scanning Vein"),
        ROTATING("Aiming"),
        MINING("Mining"),
        RECLICK_PAUSE("Re-clicking"),
        WALKING_LOCAL("Moving on Vein"),
        WALKING_ROUTE("Walking Route"),
        AOTE_AIMING("Aiming AOTE"),
        AOTE_SETTLE("AOTE Teleport"),
        ETHERWARP_AIMING("Aiming Etherwarp"),
        ETHERWARP_SETTLE("Etherwarping"),
        CENTERING("Centering Feet"),
        POWDER_WALKING("Powder Digging"),
        POWDER_TURNING("Turning Lane"),
        CHEST_WALKING("Pathing to Chest"),
        CHEST_CLEARING("Clearing to Chest"),
        CHEST_SOLVING("Lockpicking Chest"),
        DIVAN_TREASURE_PROBE("Triangulating Treasure"),
        DIVAN_TREASURE_WALK("Walking to Treasure"),
        DIVAN_TREASURE_CLAIM("Claiming Treasure"),
        GOBLIN_KILLING("Clicking Goblin"),
        REFUELING("Refueling Drill"),
        WAYPOINT_PAUSE("Waypoint Pause"),
        WAYPOINT_WAIT_RESPAWN("Waiting Respawn"),
        PROXIMITY_PAUSED("Proximity Pause"),
        ABILITY_ROTATING("Aiming Pickobulus"),
        ABILITY_FIRING("Casting Pickobulus");

        public final String label;
        State(String label) { this.label = label; }
    }

    private final com.macroslop.tasks.mining.MiningContext ctx = new com.macroslop.tasks.mining.MiningContext();
    private final com.macroslop.tasks.mining.DrillRefuelTask drillRefuel = new com.macroslop.tasks.mining.DrillRefuelTask();
    private final com.macroslop.tasks.mining.GoblinHandler goblinHandler = new com.macroslop.tasks.mining.GoblinHandler();
    private final com.macroslop.tasks.mining.TreasureChestSolver chestSolver = new com.macroslop.tasks.mining.TreasureChestSolver();
    private final com.macroslop.tasks.mining.DivanTreasureTask divanTask = new com.macroslop.tasks.mining.DivanTreasureTask();
    private final com.macroslop.tasks.mining.PowderGrindTask powderTask = new com.macroslop.tasks.mining.PowderGrindTask();
    private final com.macroslop.tasks.mining.RouteRunnerTask routeRunner = new com.macroslop.tasks.mining.RouteRunnerTask();
    private final com.macroslop.tasks.mining.VeinMinerTask veinMiner = new com.macroslop.tasks.mining.VeinMinerTask();
    private final com.macroslop.render.MiningHudRenderer hudRenderer = new com.macroslop.render.MiningHudRenderer();
    private final com.macroslop.tasks.mining.RouteRunnerTask.Host routeHost = new com.macroslop.tasks.mining.RouteRunnerTask.Host() {
        @Override public int getSavedPickaxeSlot() { return savedPickaxeSlot; }
        @Override public void setSavedPickaxeSlot(int slot) { savedPickaxeSlot = slot; }
        @Override public void setState(State s) { state = s; }
        @Override public long getWaitUntilMs() { return waitUntilMs; }
        @Override public void setWaitUntilMs(long ms) { waitUntilMs = ms; }
        @Override public void setSuppressTpCheckUntilMs(long ms) { suppressTpCheckUntilMs = ms; }
        @Override public void stopWithReason(String reason) { stop(reason); }
        @Override public boolean startRefuelSequence(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now, int drillSlot, String reason) {
            return MiningMacroController.this.startRefuelSequence(mc, cfg, now, drillSlot, reason);
        }
        @Override public BlockPos findNearestVeinBlockInRadius(Minecraft mc, com.macroslop.config.MiningConfig cfg, int radius) {
            return veinMiner.findNearestVeinBlockInRadius(mc, cfg, radius, routeRunner);
        }
    };
    private final PathWalker pathWalker = ctx.pathWalker;

    private boolean running = false;
    private State state = State.IDLE;
    private long waitUntilMs = 0L;

    // Calm full-FPS wrist-rest micro-drift & organic tunnel sweep
    private long lastDriftFrameNanos = 0L;
    private double driftPhase = 0.0;
    private int driftSeed = 1;
    private final float[] gcdCarry = new float[2];

    // Hotbar & proximity pause state
    private int savedPickaxeSlot = -1;
    private long proximityClearSinceMs = 0L;
    private State proximityResumeState = null;

    // Pickobulus / Pickaxe Ability tracking
    private boolean abilityReady = false;
    private long lastAbilityMs = 0L;
    private long abilityWaitUntilMs = 0L;
    private boolean manualAbilityTest = false;

    // Commission & ability swap state
    private long lastCommDoneAlertMs = 0L;
    private long lastPigeonClaimMs = 0L;
    private boolean usingAbilitySwapSlot = false;

    // Humanized multi-tick Royal Pigeon auto-claim (no 0-tick swap-use-swap-back)
    private int pigeonStage = 0; // 0=idle, 1=wait-to-use, 2=wait-to-restore
    private int pigeonPrevSlot = -1;
    private long pigeonNextActionMs = 0L;

    // Teleport / world-change failsafe (ignored during our own AOTE teleports)
    private Object lastLevelRef = null;
    private double lastPlayerX = Double.NaN;
    private double lastPlayerY = Double.NaN;
    private double lastPlayerZ = Double.NaN;
    private long suppressTpCheckUntilMs = 0L;

    // Session stats
    private long sessionStartMs = 0L;

    public boolean isRunning() { return running; }
    public State getState() { return state; }
    public int getBlocksMined() { return veinMiner.getBlocksMined(); }
    public int getTitaniumMined() { return veinMiner.getTitaniumMined(); }

    public int getAbilitySecondsLeft(MacroslopConfig config) {
        if (abilityReady || config == null || config.mining == null) return 0;
        if (lastAbilityMs <= 0L) return 0;
        long elapsedSec = (System.currentTimeMillis() - lastAbilityMs) / 1000L;
        return Math.max(0, config.mining.abilityCooldownSec - (int) elapsedSec);
    }

    public double getBlocksPerHour() {
        int mined = veinMiner.getBlocksMined();
        if (mined <= 0 || sessionStartMs <= 0L) return 0.0;
        double hours = Math.max(1.0 / 3600.0, (System.currentTimeMillis() - sessionStartMs) / 3_600_000.0);
        return mined / hours;
    }

    public int getChestsOpened() { return chestSolver.getChestsOpened(); }
    public int getTreasuresFound() { return divanTask.getTreasuresFound(); }
    public double getLastDetectorDist() { return divanTask.getLastDetectorDist(); }

    public double getChestsPerHour() {
        int opened = chestSolver.getChestsOpened();
        if (opened <= 0 || sessionStartMs <= 0L) return 0.0;
        double hours = Math.max(1.0 / 3600.0, (System.currentTimeMillis() - sessionStartMs) / 3_600_000.0);
        return opened / hours;
    }

    public void resetStats() {
        veinMiner.resetStats();
        chestSolver.resetStats();
        divanTask.resetStats();
        sessionStartMs = running ? System.currentTimeMillis() : 0L;
    }

    public void onParticleEvent(ParticleType<?> type, double x, double y, double z) {
        if (!running || type == null) return;
        boolean interesting = type == ParticleTypes.CRIT
                || type == ParticleTypes.HAPPY_VILLAGER
                || type == ParticleTypes.FLAME
                || type == ParticleTypes.ENCHANTED_HIT
                || type == ParticleTypes.ENCHANT
                || type == ParticleTypes.PORTAL
                || type == ParticleTypes.ELECTRIC_SPARK
                || type == ParticleTypes.DUST
                || type == ParticleTypes.WITCH
                || type == ParticleTypes.END_ROD;
        if (!interesting) return;

        long now = System.currentTimeMillis();
        Vec3 pos = new Vec3(x, y, z);
        veinMiner.onParticle(pos, now);
        chestSolver.onParticle(pos, now);
    }

    public void quickAddWaypoint(MacroslopConfig config) {
        routeRunner.quickAddWaypoint(config);
    }

    public void cyclePriorityPreset(MacroslopConfig config) {
        if (config == null || config.mining == null) return;
        config.mining.priorityPreset = config.mining.priorityPreset.next();
        config.save();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal(
                    "§b[Macroslop] §fMining Priority: §e" + config.mining.priorityPreset.displayName));
        }
    }

    public void onChatMessage(String raw) {
        if (raw == null || raw.isEmpty()) return;
        String clean = ChatFormatting.stripFormatting(raw);
        if (clean == null) return;
        String lower = clean.toLowerCase(Locale.ROOT);
        if (lower.contains("not enough mana")) {
            routeRunner.onOutOfManaChat();
        } else if (lower.contains("pickobulus is now available")
                || lower.contains("mining speed boost is now available")
                || lower.contains("vein seeker is now available")
                || lower.contains("maniac miner is now available")
                || lower.contains("is now available!")) {
            abilityReady = true;
        } else if (lower.contains("you used your pickobulus")
                || lower.contains("you used your mining speed boost")
                || lower.contains("your pickobulus")) {
            abilityReady = false;
            lastAbilityMs = System.currentTimeMillis();
        } else if (lower.contains("successfully picked the lock")
                || lower.contains("you have already opened this chest")
                || lower.contains("you have opened the chest")) {
            chestSolver.onChatUnlocked();
        }
        powderTask.onChatMessage(lower);
        divanTask.onChatMessage(clean, lower);
    }

    public void triggerPickobulusNow(MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || config == null) return;
        manualAbilityTest = true;
        abilityReady = true;
        if (!running) {
            beginAbilitySequence(mc, config);
        }
    }

    public void toggle(MacroslopConfig config) {
        if (running) {
            stop("Stopped");
        } else {
            start(config);
        }
    }

    public void start(MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null || config == null) return;
        MacroslopClient.stopOtherAutomation("mining");

        running = true;
        manualAbilityTest = false;
        usingAbilitySwapSlot = false;
        state = State.SEARCHING;
        veinMiner.resetOnStart();
        chestSolver.resetOnStart();
        powderTask.resetOnStart();
        divanTask.resetOnStart();
        routeRunner.resetOnStart();
        proximityClearSinceMs = 0L;
        proximityResumeState = null;
        savedPickaxeSlot = mc.player.getInventory().getSelectedSlot();
        waitUntilMs = 0L;
        driftPhase = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
        driftSeed = ThreadLocalRandom.current().nextInt();
        gcdCarry[0] = 0.0f;
        gcdCarry[1] = 0.0f;
        lastDriftFrameNanos = System.nanoTime();
        goblinHandler.resetOnStart();
        drillRefuel.resetOnStart();
        pathWalker.stop(mc);
        if (sessionStartMs <= 0L) sessionStartMs = System.currentTimeMillis();
        if (lastAbilityMs <= 0L) lastAbilityMs = System.currentTimeMillis();

        lastLevelRef = mc.level;
        lastPlayerX = mc.player.getX();
        lastPlayerY = mc.player.getY();
        lastPlayerZ = mc.player.getZ();

        if (config.mining != null && config.mining.mode == com.macroslop.config.MiningMode.POWDER_GRIND) {
            powderTask.initStart(mc, config.mining);
            state = State.POWDER_TURNING;
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aPowder Grinding: STARTED"));
        } else {
            if (config.mining != null && config.mining.useRoute && config.mining.validateRouteOnStart) {
                com.macroslop.config.MiningRoute activeRoute = getSelectedRoute(config.mining);
                if (activeRoute != null && activeRoute.waypoints.size() >= 2) {
                    RouteValidator.RouteReport rep = RouteValidator.validate(mc, activeRoute, config.mining);
                    if (rep.unreachableCount() > 0 || rep.hazardCount() > 0) {
                        mc.player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                                "§e[Route Validator] §f%s: §c%d unreachable§f, §6%d hazards§f (total %.0fm, ~%.0fs)",
                                activeRoute.name, rep.unreachableCount(), rep.hazardCount(), rep.totalLength(), rep.totalEtaSec())));
                    } else {
                        mc.player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                                "§a[Route Validator] §f%s: OK (%.0fm, ~%.0fs)",
                                activeRoute.name, rep.totalLength(), rep.totalEtaSec())));
                    }
                }
            }
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aMining Macro: STARTED"));
        }
    }

    public void pauseForProximity() {
        if (!running) return;
        if (state == State.PROXIMITY_PAUSED || state == State.REFUELING) return;
        MacroslopConfig config = MacroslopClient.getConfig();
        if (config != null && config.mining != null && !config.mining.schedulerPauseOnProximity) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            releaseAllKeys(mc);
            pathWalker.stop(mc);
            MacroslopClient.getController().cancel();
            if (mc.player != null) {
                mc.player.sendOverlayMessage(Component.literal(
                        "§b[Macroslop] §ePlayer nearby — route auto-paused"));
            }
        }
        proximityResumeState = state;
        proximityClearSinceMs = 0L;
        state = State.PROXIMITY_PAUSED;
    }

    public void stop() {
        stop(null);
    }

    public void stop(String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            mc.options.keyAttack.setDown(false);
            mc.options.keyShift.setDown(false);
            mc.options.keyJump.setDown(false);
            mc.options.keyUp.setDown(false);
            mc.options.keyDown.setDown(false);
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
        }
        pathWalker.stop(mc);
        boolean wasRunning = running;
        running = false;
        manualAbilityTest = false;
        usingAbilitySwapSlot = false;
        state = State.IDLE;
        veinMiner.resetOnStop();
        chestSolver.resetOnStop();
        routeRunner.resetOnStop();
        proximityClearSinceMs = 0L;
        proximityResumeState = null;
        goblinHandler.resetOnStop();
        waitUntilMs = 0L;
        if (wasRunning && reason != null && mc != null && mc.player != null) {
            mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §cMining Macro: " + reason));
        }
    }

    /**
     * Full-FPS camera smoothing hook called from GameRendererMixin:
     * - Drives PathWalker's buttery exponential yaw/pitch steering while walking.
     * - Adds an ultra-subtle, calm wrist-rest drift while mining so the screen never looks frozen.
     */
    public void onRenderFrame() {
        if (!running) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null) return;

        if (state == State.WALKING_LOCAL || state == State.WALKING_ROUTE
                || state == State.CHEST_WALKING || state == State.DIVAN_TREASURE_PROBE || state == State.DIVAN_TREASURE_WALK) {
            pathWalker.onRenderFrame(mc);
            return;
        }

        if ((state == State.MINING || state == State.POWDER_WALKING) && !MacroslopClient.getController().isActive()
                && (veinMiner.getCurrentTarget() != null || state == State.POWDER_WALKING)) {
            MacroslopConfig cfg = MacroslopClient.getConfig();
            float drift = cfg != null ? cfg.miningDriftStrength : 0.35f;
            float jitter = cfg != null ? cfg.humanJitterStrength : 0.45f;
            long now = System.nanoTime();
            double dt = lastDriftFrameNanos == 0L ? 0.016 : Math.min(0.05, (now - lastDriftFrameNanos) / 1_000_000_000.0);
            lastDriftFrameNanos = now;

            if (state == State.POWDER_WALKING) {
                if (powderTask.getFocusBlock() == null) driftPhase += dt * 1.35;
                powderTask.applyRenderFrameAim(mc, cfg, dt, jitter, driftPhase, driftSeed, gcdCarry);
            } else {
                float amp = Math.max(drift, jitter * 0.40f);
                if (amp > 0.01f) {
                    driftPhase += dt * 1.55;
                    float yawStep = (float) (HumanMotion.fbm1D(driftPhase, driftSeed) * 0.65 * amp * dt);
                    float pitchStep = (float) (HumanMotion.fbm1D(driftPhase * 0.78 + 21.3, driftSeed + 53) * 0.48 * amp * dt);
                    float newYaw = mc.player.getYRot() + yawStep;
                    float newPitch = Mth.clamp(mc.player.getXRot() + pitchStep, -90.0f, 90.0f);
                    HumanMotion.applyHumanRotation(mc.player, newYaw, newPitch, gcdCarry);
                }
            }
        } else {
            lastDriftFrameNanos = System.nanoTime();
        }
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (config == null || config.mining == null) return;
        if (mc == null || mc.player == null || mc.level == null) {
            if (running) stop();
            return;
        }

        // Passive Golden & Diamond Goblin Spawn Alert (works whether mining macro is on or off)
        if (config.mining.goblinAlertEnabled) {
            goblinHandler.scanAlerts(mc, config.mining, System.currentTimeMillis());
        }

        // Allow standalone one-shot Pickobulus test even when mining isn't running
        if (!running) {
            if (manualAbilityTest && (state == State.ABILITY_ROTATING || state == State.ABILITY_FIRING)) {
                tickAbilityStates(mc, config);
            }
            return;
        }

        com.macroslop.config.MiningConfig cfg = config.mining;
        long now = System.currentTimeMillis();

        // Teleport / world-change failsafe (suppressed briefly right after our own AOTE right-click)
        if (cfg.stopOnTeleport) {
            if (lastLevelRef != null && lastLevelRef != mc.level) {
                stop("World Changed");
                return;
            }
            if (now >= suppressTpCheckUntilMs && !Double.isNaN(lastPlayerX)) {
                double dx = mc.player.getX() - lastPlayerX;
                double dy = mc.player.getY() - lastPlayerY;
                double dz = mc.player.getZ() - lastPlayerZ;
                if (dx * dx + dy * dy + dz * dz > 16.0 * 16.0) {
                    stop("Teleport Detected");
                    return;
                }
            }
        }
        lastLevelRef = mc.level;
        lastPlayerX = mc.player.getX();
        lastPlayerY = mc.player.getY();
        lastPlayerZ = mc.player.getZ();

        // Handle Automatic Drill Refuel BEFORE GUI-open pause (refuel intentionally opens Abiphone & Drill Anvil)
        if (state == State.REFUELING) {
            tickRefueling(mc, cfg, now);
            return;
        }

        // Proximity Pause (auto-resumes once area is clear for 4s)
        if (state == State.PROXIMITY_PAUSED) {
            releaseAllKeys(mc);
            if (MacroslopClient.getPlayerAlert().isPlayerNearby()) {
                proximityClearSinceMs = 0L;
            } else if (proximityClearSinceMs == 0L) {
                proximityClearSinceMs = now;
            } else if ((now - proximityClearSinceMs) >= 4000L) {
                proximityClearSinceMs = 0L;
                State prev = proximityResumeState;
                proximityResumeState = null;
                if (prev == State.WAYPOINT_PAUSE || prev == State.WAYPOINT_WAIT_RESPAWN) {
                    state = prev;
                    mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aArea clear — resuming route"));
                    return;
                }
                if (routeRunner.resumeAfterProximity(mc, cfg, pathWalker, prev, now, routeHost)) {
                    return;
                }
                if (prev == State.POWDER_WALKING || prev == State.POWDER_TURNING) {
                    state = State.POWDER_TURNING;
                    waitUntilMs = now + 150L;
                    mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aArea clear — resuming route"));
                    return;
                }
                state = State.SEARCHING;
                waitUntilMs = now + 150L;
                mc.player.sendOverlayMessage(Component.literal("§b[Macroslop] §aArea clear — resuming route"));
            }
            return;
        }

        // Pause when GUI is open
        if (cfg.stopOnGuiOpen && mc.gui.screen() != null) {
            mc.options.keyAttack.setDown(false);
            if (pathWalker.isWalking()) pathWalker.stop(mc);
            return;
        }

        // Per-waypoint PAUSE / COMMAND wait
        if (state == State.WAYPOINT_PAUSE) {
            releaseAllKeys(mc);
            if (now >= routeRunner.getWaypointActionEndMs()) {
                routeRunner.clearCurrentArrivedWaypoint();
                if (!routeRunner.tryMoveToMoreOreOrNextWaypoint(mc, cfg, pathWalker, now, routeHost)) {
                    state = State.SEARCHING;
                    waitUntilMs = now + 150L;
                }
            }
            return;
        }

        // Per-waypoint WAIT_RESPAWN
        if (state == State.WAYPOINT_WAIT_RESPAWN) {
            mc.options.keyAttack.setDown(false);
            if (veinMiner.findBestTarget(mc, cfg, routeRunner) != null) {
                state = State.SEARCHING;
            } else if (now >= routeRunner.getWaypointActionEndMs()) {
                routeRunner.clearCurrentArrivedWaypoint();
                if (!routeRunner.tryMoveToMoreOreOrNextWaypoint(mc, cfg, pathWalker, now, routeHost)) {
                    state = State.SEARCHING;
                    waitUntilMs = now + 200L;
                }
            }
            return;
        }

        // Handle active Golden/Diamond Goblin look-and-click
        if (state == State.GOBLIN_KILLING) {
            if (!goblinHandler.tickEngaging(mc, now)) {
                resumePowderOrSearch(mc, cfg, now);
            }
            return;
        }

        // Handle active Pickobulus sequence first
        if (state == State.ABILITY_ROTATING || state == State.ABILITY_FIRING) {
            tickAbilityStates(mc, config);
            return;
        }

        // Periodic Automatic Drill Refuel check (only when not mid-chest/ability/travel)
        boolean canInterrupt = state == State.SEARCHING || state == State.MINING
                || state == State.ROTATING || state == State.POWDER_WALKING || state == State.POWDER_TURNING;
        if (canInterrupt && maybeStartRefuel(mc, cfg, now)) {
            return;
        }

        // Golden & Diamond Goblin check (if still in reach after goblinWaitSec, smoothly look & click)
        if (canInterrupt && cfg.autoKillGoblin && goblinHandler.tryEngage(mc, cfg, now)) {
            pathWalker.stop(mc);
            state = State.GOBLIN_KILLING;
            return;
        }

        // Humanized multi-tick Royal Pigeon auto-claim state machine (never 0-tick swap-use-swap-back)
        if (pigeonStage == 1 && now >= pigeonNextActionMs) {
            clickVanillaKey(mc.options.keyUse);
            pigeonStage = 2;
            pigeonNextActionMs = now + randomInt(170, 250);
            return;
        } else if (pigeonStage == 2 && now >= pigeonNextActionMs) {
            if (pigeonPrevSlot >= 0 && pigeonPrevSlot <= 8) {
                mc.player.getInventory().setSelectedSlot(pigeonPrevSlot);
            }
            pigeonStage = 0;
            pigeonPrevSlot = -1;
        }

        // Commission completion chime / optional Royal Pigeon auto-claim
        if (MacroslopClient.getStatsHud().isAnyCommissionDone() && (now - lastCommDoneAlertMs) > 30_000L) {
            lastCommDoneAlertMs = now;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.35f, 0.7f));
            mc.player.sendOverlayMessage(Component.literal("§a§l[Macroslop] §eCommission 100% READY!"));
            if (cfg.autoClaimPigeon && cfg.pigeonSlot >= 0 && cfg.pigeonSlot <= 8 && pigeonStage == 0
                    && (now - lastPigeonClaimMs) > 10_000L) {
                lastPigeonClaimMs = now;
                pigeonPrevSlot = mc.player.getInventory().getSelectedSlot();
                mc.player.getInventory().setSelectedSlot(cfg.pigeonSlot);
                pigeonStage = 1;
                pigeonNextActionMs = now + randomInt(120, 190);
            }
        }

        // Handle AOTE / Etherwarp travel states
        if (state == State.AOTE_AIMING || state == State.AOTE_SETTLE) {
            routeRunner.tickAoteStates(mc, cfg, pathWalker, state, now, routeHost);
            return;
        }
        if (state == State.ETHERWARP_AIMING || state == State.ETHERWARP_SETTLE) {
            routeRunner.tickEtherwarpStates(mc, cfg, pathWalker, state, now, routeHost);
            return;
        }

        // Optional Foot-Centering after waypoint arrival
        if (state == State.CENTERING) {
            routeRunner.tickCentering(mc, cfg, now, routeHost);
            return;
        }

        // Handle Powder Treasure Chest walking, clearing & variable-particle lockpicking
        if (state == State.CHEST_WALKING) {
            State next = chestSolver.tickWalking(mc, cfg, pathWalker, com.macroslop.tasks.mining.PowderGrindTask::isAllowedBlock, now);
            if (next == null) resumePowderOrSearch(mc, cfg, now);
            else state = next;
            return;
        }
        if (state == State.CHEST_CLEARING) {
            State next = chestSolver.tickClearing(mc, cfg, now);
            if (next == null) resumePowderOrSearch(mc, cfg, now);
            else state = next;
            return;
        }
        if (state == State.CHEST_SOLVING) {
            State next = chestSolver.tickSolving(mc, cfg, pathWalker,
                    com.macroslop.tasks.mining.PowderGrindTask::isAllowedBlock,
                    pos -> com.macroslop.tasks.mining.VeinMinerTask.isCrosshairOnTarget(mc, pos), now);
            if (next == null) resumePowderOrSearch(mc, cfg, now);
            else state = next;
            return;
        }

        // Handle Powder Lane Turning (smooth cardinal turn after lava/drop/wall/chest)
        if (state == State.POWDER_TURNING) {
            state = powderTask.tickTurning(mc, now, waitUntilMs);
            return;
        }

        // Handle PathWalker movement states
        if (state == State.WALKING_LOCAL || state == State.WALKING_ROUTE) {
            mc.options.keyAttack.setDown(false);
            PathWalker.Status ws = pathWalker.tick(mc);
            if (ws == PathWalker.Status.ARRIVED || ws == PathWalker.Status.FAILED || ws == PathWalker.Status.IDLE) {
                boolean wasRoute = (state == State.WALKING_ROUTE);
                routeRunner.handlePathWalkerDone(mc, cfg, pathWalker, ws, wasRoute, now, routeHost);
            }
            return;
        }

        // Crystal Hollows Powder Grinding Mode: dedicated tunnel digging + chest lockpicking
        if (cfg.mode == com.macroslop.config.MiningMode.POWDER_GRIND) {
            State next = powderTask.tickGrind(mc, cfg, now, state, chestSolver, pathWalker,
                    () -> shouldFireAbility(cfg), () -> beginAbilitySequence(mc, config), v -> waitUntilMs = v);
            if (next != null) state = next;
            return;
        }

        // Mines of Divan Treasure Finding Mode: Metal Detector triangulation + pathfinding + claiming
        if (cfg.mode == com.macroslop.config.MiningMode.MINES_OF_DIVAN
                && cfg.divanMode == com.macroslop.config.DivanSubMode.TREASURE_FINDING) {
            state = divanTask.tick(mc, cfg, now, state, pathWalker, chestSolver, waitUntilMs,
                    routeRunner.isOutOfManaDetected(), routeRunner::clearOutOfMana,
                    v -> waitUntilMs = v, v -> suppressTpCheckUntilMs = v);
            return;
        }

        // Check if Pickobulus / Pickaxe Ability should fire
        if (shouldFireAbility(cfg)) {
            beginAbilitySequence(mc, config);
            return;
        }

        State nextState = veinMiner.tickMiningLoop(
                mc, cfg, now, state, waitUntilMs, pathWalker, routeRunner, routeHost, v -> waitUntilMs = v);
        if (nextState != null) {
            state = nextState;
        }
    }

    private void resumePowderOrSearch(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        if (cfg.mode == com.macroslop.config.MiningMode.POWDER_GRIND) {
            state = State.POWDER_TURNING;
            powderTask.resumeTurning(cfg, now, v -> waitUntilMs = v);
        } else {
            state = State.SEARCHING;
            waitUntilMs = now + randomInt(90, 160);
        }
    }

    public static int resolveAoteSlot(Minecraft mc, com.macroslop.config.MiningConfig cfg) {
        return com.macroslop.tasks.mining.MiningContext.resolveAoteSlot(mc, cfg);
    }

    public static com.macroslop.config.MiningRoute getSelectedRoute(com.macroslop.config.MiningConfig cfg) {
        if (cfg == null || cfg.routes == null || cfg.routes.isEmpty()) return null;
        if (cfg.selectedRouteIndex < 0 || cfg.selectedRouteIndex >= cfg.routes.size()) return null;
        return cfg.routes.get(cfg.selectedRouteIndex);
    }

    private boolean shouldFireAbility(com.macroslop.config.MiningConfig cfg) {
        if (!cfg.autoAbility) return false;
        long now = System.currentTimeMillis();
        return switch (cfg.abilityTrigger) {
            case CHAT_ONLY -> abilityReady;
            case COOLDOWN_ONLY -> (now - lastAbilityMs) >= cfg.abilityCooldownSec * 1000L;
            case CHAT_AND_COOLDOWN -> abilityReady || (now - lastAbilityMs) >= cfg.abilityCooldownSec * 1000L;
        };
    }

    private static boolean isUnsafeAbilityItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return true;
        if (stack.has(DataComponents.FOOD) || stack.has(DataComponents.CONSUMABLE)) return true;
        if (stack.getItem() instanceof FishingRodItem) return true;
        String name = ChatFormatting.stripFormatting(stack.getHoverName().getString());
        if (name != null) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("aspect of the end") || lower.contains("aspect of the void")) return true;
        }
        return false;
    }

    private void beginAbilitySequence(Minecraft mc, MacroslopConfig config) {
        mc.options.keyAttack.setDown(false);
        if (mc.player == null) return;
        com.macroslop.config.MiningConfig cfg = config.mining;
        savedPickaxeSlot = mc.player.getInventory().getSelectedSlot();
        usingAbilitySwapSlot = false;

        if (cfg.abilitySwapSlot >= 0 && cfg.abilitySwapSlot <= 8) {
            ItemStack swapStack = mc.player.getInventory().getItem(cfg.abilitySwapSlot);
            if (!isUnsafeAbilityItem(swapStack)) {
                mc.player.getInventory().setSelectedSlot(cfg.abilitySwapSlot);
                usingAbilitySwapSlot = true;
            }
        }

        if (isUnsafeAbilityItem(mc.player.getMainHandItem())) {
            if (savedPickaxeSlot >= 0 && savedPickaxeSlot <= 8
                    && !isUnsafeAbilityItem(mc.player.getInventory().getItem(savedPickaxeSlot))) {
                mc.player.getInventory().setSelectedSlot(savedPickaxeSlot);
                usingAbilitySwapSlot = false;
            } else {
                manualAbilityTest = false;
                abilityReady = false;
                lastAbilityMs = System.currentTimeMillis();
                return;
            }
        }
        com.macroslop.config.PickobulusPreset preset = getSelectedPreset(cfg);
        if (preset != null) {
            float jitterYaw = preset.yaw + randomFloat(-0.6f, 0.6f);
            float jitterPitch = Mth.clamp(preset.pitch + randomFloat(-0.5f, 0.5f), -90.0f, 90.0f);
            MacroslopClient.getController().startNaturalTo(jitterYaw, jitterPitch, cfg.rotateDurationSec);
        }
        state = State.ABILITY_ROTATING;
        abilityWaitUntilMs = System.currentTimeMillis() + randomInt(80, 140);
    }

    private void tickAbilityStates(Minecraft mc, MacroslopConfig config) {
        mc.options.keyAttack.setDown(false);
        long now = System.currentTimeMillis();
        if (state == State.ABILITY_ROTATING) {
            if (!MacroslopClient.getController().isActive() && now >= abilityWaitUntilMs) {
                if (mc.gameMode != null && mc.player != null) {
                    if (isUnsafeAbilityItem(mc.player.getMainHandItem()) && savedPickaxeSlot >= 0 && savedPickaxeSlot <= 8
                            && !isUnsafeAbilityItem(mc.player.getInventory().getItem(savedPickaxeSlot))) {
                        mc.player.getInventory().setSelectedSlot(savedPickaxeSlot);
                        usingAbilitySwapSlot = false;
                    }
                    if (!isUnsafeAbilityItem(mc.player.getMainHandItem())) {
                        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                    }
                }
                abilityReady = false;
                lastAbilityMs = now;
                state = State.ABILITY_FIRING;
                abilityWaitUntilMs = now + randomInt(230, 320);
            }
        } else if (state == State.ABILITY_FIRING) {
            if (now >= abilityWaitUntilMs) {
                if (usingAbilitySwapSlot && mc.player != null && savedPickaxeSlot >= 0 && savedPickaxeSlot <= 8) {
                    mc.player.getInventory().setSelectedSlot(savedPickaxeSlot);
                }
                usingAbilitySwapSlot = false;
                manualAbilityTest = false;
                if (running) {
                    veinMiner.clearTarget();
                    state = State.SEARCHING;
                } else {
                    state = State.IDLE;
                }
            }
        }
    }

    public static com.macroslop.config.PickobulusPreset getSelectedPreset(com.macroslop.config.MiningConfig cfg) {
        if (cfg == null || cfg.abilityPresets == null || cfg.abilityPresets.isEmpty()) return null;
        if (cfg.selectedAbilityPreset < 0 || cfg.selectedAbilityPreset >= cfg.abilityPresets.size()) return null;
        return cfg.abilityPresets.get(cfg.selectedAbilityPreset);
    }

    private static void clickVanillaKey(KeyMapping mapping) {
        com.macroslop.input.InputController.clickVanillaKey(mapping);
    }

    private void releaseAllKeys(Minecraft mc) {
        com.macroslop.input.InputController.releaseAllKeys(mc);
    }

    private boolean maybeStartRefuel(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        if (!drillRefuel.shouldStartAutoRefuel(mc, cfg, savedPickaxeSlot, now)) return false;
        pathWalker.stop(mc);
        state = State.REFUELING;
        return true;
    }

    private boolean startRefuelSequence(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now,
                                        int drillSlot, String reason) {
        if (!drillRefuel.begin(mc, now, drillSlot, reason)) return false;
        pathWalker.stop(mc);
        state = State.REFUELING;
        return true;
    }

    private void tickRefueling(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        com.macroslop.tasks.mining.DrillRefuelTask.Outcome out =
                drillRefuel.tick(mc, cfg, savedPickaxeSlot, now, this::stop);
        if (out == com.macroslop.tasks.mining.DrillRefuelTask.Outcome.RUNNING) return;
        if (routeRunner.consumePendingPostRefuelAdvance()) {
            state = State.SEARCHING;
            if (!routeRunner.tryMoveToMoreOreOrNextWaypoint(mc, cfg, pathWalker, now, routeHost)) {
                state = State.SEARCHING;
                waitUntilMs = now + 200L;
            }
        } else {
            resumePowderOrSearch(mc, cfg, now);
        }
    }

    private static int randomInt(int min, int max) {
        return com.macroslop.tasks.mining.MiningContext.randomInt(min, max);
    }

    private static float randomFloat(float min, float max) {
        return com.macroslop.tasks.mining.MiningContext.randomFloat(min, max);
    }

    public static boolean isTitanium(BlockState s) {
        return com.macroslop.tasks.mining.VeinMinerTask.isTitanium(s);
    }

    public static boolean isNormalOre(BlockState s) {
        return com.macroslop.tasks.mining.VeinMinerTask.isNormalOre(s);
    }

    public static boolean isRawOreBlock(BlockState s) {
        return com.macroslop.tasks.mining.VeinMinerTask.isRawOreBlock(s);
    }

    public static boolean isLiteralMineralBlock(BlockState s) {
        return com.macroslop.tasks.mining.VeinMinerTask.isLiteralMineralBlock(s);
    }

    public static boolean isGemstone(BlockState s, com.macroslop.config.MiningConfig cfg) {
        return com.macroslop.tasks.mining.VeinMinerTask.isGemstone(s, cfg);
    }

    private com.macroslop.render.MiningHudRenderer.Snapshot buildHudSnapshot(MacroslopConfig config) {
        return new com.macroslop.render.MiningHudRenderer.Snapshot(
                running, state, veinMiner.getCurrentTarget(), veinMiner.getNextTarget(),
                chestSolver.getChestPos(), divanTask.getTreasureTarget(),
                powderTask.getFocusBlock(), chestSolver.getParticlePos(), chestSolver.getParticleMs(), pathWalker,
                veinMiner.getBlocksMined(), getBlocksPerHour(), abilityReady, getAbilitySecondsLeft(config),
                routeRunner.getActiveWaypointIdx(), routeRunner.getCurrentArrivedWaypointIdx(),
                routeRunner.getRouteWaypointIndex(), routeRunner.getLegStartMs(),
                routeRunner.getTotalRouteRepaths(), routeRunner.getTotalRouteFailures(),
                routeRunner.getSchedulerLoopsCompleted(),
                powderTask.getLastWallDistDebug(), powderTask.getLastDensityCardinals(),
                chestSolver.getChestsOpened(), divanTask.getTreasuresFound());
    }

    public void emitGizmos(MacroslopConfig config) {
        hudRenderer.emitGizmos(config, buildHudSnapshot(config));
    }

    public void reapplyIfHeld(InputConstants.Key key) {
        if (!running || key == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.gui.screen() != null) return;
        if (state == State.MINING && mc.options.keyAttack.matches(key)) {
            mc.options.keyAttack.setDown(true);
        } else if ((state == State.WALKING_LOCAL || state == State.WALKING_ROUTE)
                && pathWalker.isWalking()
                && mc.options.keyUp.matches(key)) {
            mc.options.keyUp.setDown(true);
        }
    }

    public boolean isHudVisible(MacroslopConfig config) {
        if (!running || config == null || !config.keyHolderShowHud) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && mc.gui.screen() == null;
    }

    public void renderHud(GuiGraphicsExtractor graphics, MacroslopConfig config) {
        Minecraft mc = Minecraft.getInstance();
        goblinHandler.renderAlertHud(graphics, config, mc);
        if (!isHudVisible(config)) return;
        hudRenderer.renderHud(graphics, config, mc, buildHudSnapshot(config));
    }
}
