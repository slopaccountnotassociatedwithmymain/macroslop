package com.macroslop;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Speed-adaptive, Jump-Boost-aware closed-loop path walker.
 *
 * Executes typed path edges (WALK / STEP_UP / JUMP / DROP / GAP_JUMP / AOTE / CLIMB) produced by
 * {@link LocalPathfinder}, with time-sliced planning, cached per-leg paths, progress trimming,
 * and a short recent-trail memory that suppresses look-back oscillation.
 */
public class PathWalker {
    public enum Status {
        IDLE,
        WALKING,
        ARRIVED,
        FAILED
    }

    private static final int MAX_TRAIL = 64;
    private static final long START_PLAN_BUDGET_NANOS = 4_000_000L;
    private static final int START_PLAN_EXPANSIONS = 1_200;
    private static final long TICK_PLAN_BUDGET_NANOS = 2_500_000L;
    private static final int TICK_PLAN_EXPANSIONS = 700;

    /** Timestamp of the last "not enough mana" chat message (server-side AOTE rejection). */
    private static volatile long aoteNoManaChatAtMs = 0L;

    private List<PathNode> path = Collections.emptyList();
    private List<PathNode> rawPath = Collections.emptyList();
    private LocalPathfinder.Search activeSearch = null;
    private int nodeIndex = 0;
    private BlockPos finalGoal = null;
    private int arrivalRadiusBlocks = 1;
    private boolean roughTerrainMode = false;
    private boolean allowAoteMode = false;
    private int aoteHopSlot = -1;
    private int aoteSavedSlot = -1;
    private boolean aoteAiming = false;
    private boolean aoteSettling = false;
    private long aoteCastMs = 0L;
    private long aoteSettleUntilMs = 0L;
    private double aoteStartX = 0.0, aoteStartY = 0.0, aoteStartZ = 0.0;
    private Status status = Status.IDLE;

    // Progress / stuck tracking
    private double lastProgressDistSq = Double.MAX_VALUE;
    private long lastProgressMs = 0L;
    private long offPathSinceMs = 0L;
    private int repathAttempts = 0;
    private int totalRepaths = 0;
    private double lastRepathDist = Double.MAX_VALUE;
    private int stalledPeriods = 0;
    private int blockedSlowTicks = 0;
    private static final int MAX_FAILED_EDGES = 48;
    private final Set<Long> failedEdges = new LinkedHashSet<>();

    /** Hooked from macroslop chat events: lets the AOTE settle logic react to server messages. */
    public static void onChatMessage(String raw) {
        if (raw == null || raw.isEmpty()) return;
        String clean = ChatFormatting.stripFormatting(raw);
        if (clean != null && clean.toLowerCase(Locale.ROOT).contains("not enough mana")) {
            aoteNoManaChatAtMs = System.currentTimeMillis();
        }
    }

    // Full-FPS 2nd-order critically damped spring steering & human wander while walking
    private float desiredYaw = 0.0f;
    private float desiredPitch = 8.0f;
    private boolean hasSteerTarget = false;
    private long lastFrameNanos = 0L;
    private double nodeOffsetX = 0.0, nodeOffsetZ = 0.0;
    private double walkNoiseTime = 0.0;
    private int walkSeed = 1;
    private float brakeJitter = 0.0f;
    private final float[] gcdCarry = new float[2];
    private final LinkedHashSet<BlockPos> recentTrail = new LinkedHashSet<>();

    public Status getStatus() { return status; }
    public boolean isWalking() { return status == Status.WALKING; }
    public int getTotalRepaths() { return totalRepaths; }

    public double getRemainingDistance(Vec3 playerPos) {
        if (!isWalking() || path.isEmpty() || playerPos == null) return 0.0;
        int start = Math.max(0, Math.min(nodeIndex, path.size() - 1));
        BlockPos first = path.get(start).pos();
        double total = playerPos.distanceTo(new Vec3(first.getX() + 0.5, first.getY(), first.getZ() + 0.5));
        for (int i = start; i < path.size() - 1; i++) {
            BlockPos a = path.get(i).pos();
            BlockPos b = path.get(i + 1).pos();
            double dx = b.getX() - a.getX();
            double dy = b.getY() - a.getY();
            double dz = b.getZ() - a.getZ();
            total += Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return total;
    }

    public List<BlockPos> getPath() {
        List<BlockPos> out = new ArrayList<>(path.size());
        for (PathNode n : path) out.add(n.pos());
        return out;
    }

    public boolean startTo(Minecraft mc, BlockPos goal, int arrivalRadiusBlocks) {
        return startTo(mc, goal, arrivalRadiusBlocks, false, -1);
    }

    public boolean startTo(Minecraft mc, BlockPos goal, int arrivalRadiusBlocks, boolean roughTerrain) {
        return startTo(mc, goal, arrivalRadiusBlocks, roughTerrain, -1);
    }

    public boolean startTo(Minecraft mc, BlockPos goal, int arrivalRadiusBlocks, boolean roughTerrain, int aoteSlot) {
        if (mc == null || mc.player == null || mc.level == null || goal == null) {
            stop(mc);
            status = Status.FAILED;
            return false;
        }

        this.finalGoal = goal;
        this.arrivalRadiusBlocks = Math.max(1, arrivalRadiusBlocks);
        this.roughTerrainMode = roughTerrain;
        this.allowAoteMode = roughTerrain && aoteSlot >= 0 && aoteSlot <= 8;
        this.aoteHopSlot = aoteSlot;
        this.aoteAiming = false;
        this.aoteSettling = false;
        this.aoteCastMs = 0L;
        this.aoteSettleUntilMs = 0L;
        this.status = Status.WALKING;
        this.path = Collections.emptyList();
        this.rawPath = Collections.emptyList();
        this.nodeIndex = 0;
        this.lastProgressDistSq = Double.MAX_VALUE;
        this.lastProgressMs = System.currentTimeMillis();
        this.offPathSinceMs = 0L;
        this.repathAttempts = 0;
        this.totalRepaths = 0;
        this.stalledPeriods = 0;
        this.blockedSlowTicks = 0;
        this.lastRepathDist = mc.player.position().distanceTo(Vec3.atCenterOf(goal));
        this.failedEdges.clear();
        this.hasSteerTarget = false;
        this.lastFrameNanos = System.nanoTime();
        this.walkSeed = ThreadLocalRandom.current().nextInt();
        this.brakeJitter = (ThreadLocalRandom.current().nextFloat() - 0.5f) * 0.65f;
        this.gcdCarry[0] = 0.0f;
        this.gcdCarry[1] = 0.0f;
        this.recentTrail.clear();
        rerollNodeWander();

        beginSearch(mc, goal, arrivalRadiusBlocks);
        return status != Status.FAILED;
    }

    private void beginSearch(Minecraft mc, BlockPos goal, int arrivalRadius) {
        int maxJump = computeSafeMaxJump(mc);
        boolean autoStep = hasAutoStep(mc);
        activeSearch = LocalPathfinder.search(
                mc.level, mc.player.blockPosition(), goal, maxJump, arrivalRadius,
                roughTerrainMode, autoStep, allowAoteMode, recentTrail, failedEdges);
        PathPlan quick = activeSearch.step(START_PLAN_BUDGET_NANOS, START_PLAN_EXPANSIONS);
        if (quick == null) {
            // Search is still running; the tick() planner branch finishes it in small slices.
            // Keep any existing path so a mid-walk repath doesn't stop the player.
            return;
        }
        activeSearch = null;
        if (quick.isEmpty()) {
            fail(mc);
            return;
        }
        applyPlan(quick);
    }

    private void applyPlan(PathPlan plan) {
        this.path = plan.nodes();
        List<PathNode> raw = plan.rawNodes();
        this.rawPath = raw.size() >= 2 ? raw : plan.nodes();
        this.nodeIndex = path.size() > 1 ? 1 : 0;
        this.lastProgressDistSq = Double.MAX_VALUE;
        this.lastProgressMs = System.currentTimeMillis();
        this.offPathSinceMs = 0L;
        this.stalledPeriods = 0;
        this.blockedSlowTicks = 0;
        rerollNodeWander();
    }

    private void fail(Minecraft mc) {
        releaseMovementKeys(mc);
        activeSearch = null;
        path = Collections.emptyList();
        rawPath = Collections.emptyList();
        nodeIndex = 0;
        failedEdges.clear();
        status = Status.FAILED;
    }

    private void rerollNodeWander() {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        this.nodeOffsetX = (rng.nextDouble() - 0.5) * 0.28;
        this.nodeOffsetZ = (rng.nextDouble() - 0.5) * 0.28;
    }

    public void stop(Minecraft mc) {
        releaseMovementKeys(mc);
        activeSearch = null;
        path = Collections.emptyList();
        rawPath = Collections.emptyList();
        nodeIndex = 0;
        finalGoal = null;
        status = Status.IDLE;
        hasSteerTarget = false;
        aoteAiming = false;
        aoteSettling = false;
        offPathSinceMs = 0L;
        blockedSlowTicks = 0;
        totalRepaths = 0;
        recentTrail.clear();
        failedEdges.clear();
    }

    public static boolean hasAutoStep(Minecraft mc) {
        MacroslopConfig cfg = MacroslopClient.getConfig();
        if (cfg != null && cfg.autoStepTalisman) return true;
        return mc != null && mc.player != null && mc.player.maxUpStep() >= 1.0f;
    }

    /**
     * Critically-damped 2nd-order spring steering at full monitor FPS — zero sharp starts or stops!
     */
    public void onRenderFrame(Minecraft mc) {
        if (status != Status.WALKING || !hasSteerTarget || aoteAiming || aoteSettling || mc == null || mc.player == null) {
            lastFrameNanos = System.nanoTime();
            return;
        }
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : (float) Math.min(0.04, Math.max(0.0005, (now - lastFrameNanos) / 1_000_000_000.0));
        lastFrameNanos = now;

        MacroslopConfig cfg = MacroslopClient.getConfig();
        float st = cfg != null ? Math.max(0.06f, cfg.walkTurnSmoothness) : 0.22f;
        float maxSpd = cfg != null ? cfg.maxTurnSpeedDegPerSec : 240.0f;
        float jitterStr = cfg != null ? cfg.humanJitterStrength : 0.45f;

        Vec3 vel = mc.player.getDeltaMovement();
        double speed = Math.hypot(vel.x, vel.z);
        walkNoiseTime += dt * (2.4 + Math.min(2.0, speed * 3.5));

        // Organic wrist breathing, horizon wander & slight vertical ups/downs while moving
        float swayYaw = HumanMotion.fbm1D(walkNoiseTime, walkSeed) * 2.4f * jitterStr;
        float swayPitch = HumanMotion.fbm1D(walkNoiseTime * 0.85 + 19.4, walkSeed + 41) * 2.1f * jitterStr;
        float strideBob = (mc.player.onGround() && speed > 0.08)
                ? (float) (Math.sin(walkNoiseTime * 4.2) * 0.55 * jitterStr)
                : 0.0f;

        float targetYawNow = desiredYaw + swayYaw;
        float targetPitchNow = Mth.clamp(desiredPitch + swayPitch + strideBob, -85.0f, 85.0f);

        // Baritone-style clean wrapped exponential steering (zero overshoot, mathematically impossible to 360° air-spin)
        float curYaw = mc.player.getYRot();
        float curPitch = mc.player.getXRot();
        float yawErr = Mth.wrapDegrees(targetYawNow - curYaw);
        float pitchErr = targetPitchNow - curPitch;

        float rate = (mc.player.onGround() ? 1.0f : 0.65f) / st;
        float alpha = (float) (1.0 - Math.exp(-rate * dt));
        float maxStep = maxSpd * dt;
        float yawStep = Mth.clamp(yawErr * alpha, -maxStep, maxStep);
        float pitchStep = Mth.clamp(pitchErr * alpha, -maxStep, maxStep);

        float newYaw = curYaw + yawStep;
        float newPitch = Mth.clamp(curPitch + pitchStep, -90.0f, 90.0f);

        HumanMotion.applyHumanRotation(mc.player, newYaw, newPitch, gcdCarry);
    }

    public Status tick(Minecraft mc) {
        if (status != Status.WALKING || mc == null || mc.player == null || mc.level == null) {
            return status;
        }

        long now = System.currentTimeMillis();

        // Time-sliced planner: finish a large search over a few ticks instead of stalling the client.
        // If an old path exists (mid-walk repath), keep following it and swap seamlessly once the new
        // plan arrives. Only release keys when there is no path at all (the very first search).
        if (activeSearch != null) {
            boolean hadPath = !path.isEmpty();
            if (!hadPath) releaseMovementKeys(mc);
            PathPlan plan = activeSearch.step(TICK_PLAN_BUDGET_NANOS, TICK_PLAN_EXPANSIONS);
            if (plan != null) {
                activeSearch = null;
                if (!plan.isEmpty()) {
                    applyPlan(plan);
                } else if (!hadPath) {
                    fail(mc);
                    return status;
                }
                // Empty repath with an old path present: keep using the old path this tick.
            }
            if (path.isEmpty()) return status;
        }

        if (path.isEmpty()) {
            fail(mc);
            return status;
        }

        rememberTrail(mc.player.blockPosition());

        // Smooth first-class AOTE_HOP execution (uses RotationController — ZERO angle snapping!)
        if (aoteAiming) {
            releaseMovementKeys(mc);
            if (!MacroslopClient.getController().isActive() && aoteHopSlot >= 0 && aoteHopSlot <= 8) {
                if (mc.player.getInventory().getSelectedSlot() != aoteHopSlot) {
                    aoteSavedSlot = mc.player.getInventory().getSelectedSlot();
                    mc.player.getInventory().setSelectedSlot(aoteHopSlot);
                    return status; // wait 1+ tick after slot swap before right-click
                }
                aoteStartX = mc.player.getX();
                aoteStartY = mc.player.getY();
                aoteStartZ = mc.player.getZ();
                com.macroslop.input.InputController.clickVanillaKey(mc.options.keyUse);
                aoteAiming = false;
                aoteSettling = true;
                aoteCastMs = now;
                aoteSettleUntilMs = now + ThreadLocalRandom.current().nextLong(480L, 621L);
            }
            return status;
        }
        if (aoteSettling) {
            releaseMovementKeys(mc);
            double moved = Math.hypot(
                    Math.hypot(mc.player.getX() - aoteStartX, mc.player.getZ() - aoteStartZ),
                    mc.player.getY() - aoteStartY);
            long elapsed = now - aoteCastMs;
            boolean movedEnough = moved >= 2.0;
            boolean timeUp = now >= aoteSettleUntilMs;
            boolean noMana = aoteCastMs > 0L && aoteNoManaChatAtMs >= aoteCastMs;
            boolean success = movedEnough && elapsed >= 120L;
            boolean failed = !movedEnough && (noMana || timeUp);
            if (!success && !failed) {
                // Still waiting for the delayed server-side teleport.
                return status;
            }
            if (aoteSavedSlot >= 0 && aoteSavedSlot <= 8) {
                mc.player.getInventory().setSelectedSlot(aoteSavedSlot);
            }
            aoteSettling = false;
            if (success) {
                resyncAfterAote(mc);
                stalledPeriods = 0;
            } else {
                // Server rejected the cast (no mana / cooldown) or it timed out without moving.
                markCurrentEdgeFailed(mc.player.position());
                beginRepath(mc, now);
            }
            lastProgressMs = now;
            return status;
        }

        // Cancel any active Macroslop rotation so walking steering has clean control
        if (MacroslopClient.getController().isActive()) {
            MacroslopClient.getController().cancel();
        }

        Vec3 playerPos = mc.player.position();
        Vec3 vel = mc.player.getDeltaMovement();
        double horizSpeed = Math.hypot(vel.x, vel.z); // blocks/tick (~0.21 walk, ~0.28 sprint, ~0.8+ at 400% speed)
        if (mc.player.horizontalCollision && horizSpeed < 0.05) {
            blockedSlowTicks++;
        } else {
            blockedSlowTicks = 0;
        }

        BlockPos endNode = path.get(path.size() - 1).pos();
        double distToEndHoriz = Math.hypot((endNode.getX() + 0.5) - playerPos.x, (endNode.getZ() + 0.5) - playerPos.z);
        double distToEndY = Math.abs(endNode.getY() - playerPos.y);

        // Arrived at destination!
        double finishRadius = Math.max(0.65, arrivalRadiusBlocks * 0.75);
        if (distToEndHoriz <= finishRadius && distToEndY <= 1.6) {
            releaseMovementKeys(mc);
            failedEdges.clear();
            status = Status.ARRIVED;
            return status;
        }

        // Path cache validation: only replan early when we are genuinely off the current leg,
        // and never while a repath is already in flight.
        if (activeSearch == null && !isNearCurrentPath(playerPos, 2.0)) {
            if (offPathSinceMs == 0L) {
                offPathSinceMs = now;
            } else if (now - offPathSinceMs > 350L) {
                beginRepath(mc, now);
                return status;
            }
        } else {
            offPathSinceMs = 0L;
        }

        // Baritone-style progress trimming: advance past any node we reached OR already physically passed.
        // This is what prevents "look back" turns when a fast / wide corner clip misses the node's radius.
        int nodeBefore = nodeIndex;
        double nodeReach = Math.max(0.65, Math.min(1.85, 0.65 + horizSpeed * 2.6));
        while (nodeIndex < path.size() - 1) {
            PathNode n = path.get(nodeIndex);
            BlockPos np = n.pos();
            double dh = Math.hypot((np.getX() + 0.5) - playerPos.x, (np.getZ() + 0.5) - playerPos.z);
            double dy = Math.abs(np.getY() - playerPos.y);
            // Vertical/teleport nodes must be reached at their level; never advance a step-up early.
            double reachDy = (n.move() == PathMove.WALK) ? 1.5 : 0.55;
            boolean reached = dh <= nodeReach && dy <= reachDy;
            boolean passed = !reached && hasPassedNode(playerPos, nodeIndex, horizSpeed);
            if (!reached && !passed) break;
            nodeIndex++;
            rerollNodeWander();
        }
        // Real progress heals the repath budget: advancing a node or closing >1.5 blocks toward
        // the goal resets the hiccup counter so long route legs don't fail after 3 unrelated repaths.
        if (nodeIndex != nodeBefore) {
            repathAttempts = 0;
        }
        if (finalGoal != null) {
            double distToGoal = playerPos.distanceTo(
                    new Vec3(finalGoal.getX() + 0.5, finalGoal.getY(), finalGoal.getZ() + 0.5));
            if (distToGoal < lastRepathDist - 1.5) {
                repathAttempts = 0;
                lastRepathDist = distToGoal;
            }
        }

        // Speed-scaled pure-pursuit steering point along the path polyline, stopping at sharp corners.
        PathNode immediateNode = path.get(nodeIndex);
        BlockPos immediate = immediateNode.pos();
        double lookDist = Math.max(0.95, Math.min(2.6, 0.95 + horizSpeed * 3.2));
        double[] steerPoint = computeLookaheadPoint(mc, playerPos, lookDist);
        double steerX = steerPoint[0];
        double steerZ = steerPoint[1];

        double dx = steerX - playerPos.x;
        double dz = steerZ - playerPos.z;
        float targetYaw;
        if (Math.hypot(dx, dz) < 0.08) {
            // Climb / vertical-only edge: keep the current heading, never spin toward atan2(0, 0).
            targetYaw = mc.player.getYRot();
        } else {
            targetYaw = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
        }
        float currentYaw = Mth.wrapDegrees(mc.player.getYRot());
        float yawDelta = Mth.wrapDegrees(targetYaw - currentYaw);

        // Feed full-FPS damper (slight natural gentle pitch look-ahead toward path elevation)
        double dySteer = (immediate.getY() - playerPos.y);
        this.desiredYaw = targetYaw;
        this.desiredPitch = Mth.clamp(8.0f - (float) dySteer * 6.0f, -20.0f, 22.0f);
        this.hasSteerTarget = true;

        // Forward movement, natural corner strafe-feathering & varied braking.
        // Tighter heading gate: on narrow glass/bridge paths don't drift sideways while still turning.
        boolean aligned = Math.abs(yawDelta) < 55.0f;
        mc.options.keyUp.setDown(aligned);

        boolean nearEnd = distToEndHoriz < Math.max(1.05, horizSpeed * 2.2 + brakeJitter * 0.45);
        // Ease off sprint before sharp bends so a fast glide never overshoots a corner and doubles back.
        boolean sharpCornerSoon = hasSharpCornerAhead(playerPos, 2.6);
        boolean shouldSprint = aligned && !nearEnd && !sharpCornerSoon
                && Math.abs(yawDelta) < 38.0f && distToEndHoriz > 1.6;
        mc.options.keySprint.setDown(shouldSprint);
        mc.options.keyShift.setDown(nearEnd && horizSpeed > 0.42);

        boolean featherLeft = aligned && !nearEnd && horizSpeed > 0.12 && yawDelta < -22.0f && yawDelta > -48.0f;
        boolean featherRight = aligned && !nearEnd && horizSpeed > 0.12 && yawDelta > 22.0f && yawDelta < 48.0f;
        mc.options.keyLeft.setDown(featherLeft);
        mc.options.keyRight.setDown(featherRight);

        double distToImm = Math.hypot((immediate.getX() + 0.5) - playerPos.x, (immediate.getZ() + 0.5) - playerPos.z);
        double dyToImm = immediate.getY() - playerPos.y;

        // Typed teleport edge: no fragile "distance > 4.2 + air ahead" guessing.
        if (allowAoteMode && aoteHopSlot >= 0 && immediateNode.move() == PathMove.AOTE) {
            releaseMovementKeys(mc);
            aoteSavedSlot = mc.player.getInventory().getSelectedSlot();
            mc.player.getInventory().setSelectedSlot(aoteHopSlot);
            Vec3 eye = mc.player.getEyePosition();
            Vec3 aim = new Vec3(immediate.getX() + 0.5, immediate.getY() + 1.4, immediate.getZ() + 0.5);
            double adx = aim.x - eye.x;
            double ady = aim.y - eye.y;
            double adz = aim.z - eye.z;
            float ayaw = Mth.wrapDegrees((float) (Math.toDegrees(Math.atan2(adz, adx)) - 90.0));
            float apitch = Mth.clamp((float) (-Math.toDegrees(Math.atan2(ady, Math.max(1e-4, Math.hypot(adx, adz))))), -75.0f, 55.0f);
            MacroslopClient.getController().startTo(ayaw, apitch, true, true, 0.22f);
            aoteAiming = true;
            return status;
        }

        // Typed jump / climb execution. Never jump on plain flat ground.
        boolean autoStep = hasAutoStep(mc);
        boolean facingForward = Math.abs(yawDelta) < 35.0f;
        PathMove move = immediateNode.move();
        boolean isClimb = move == PathMove.CLIMB;
        boolean climbUp = isClimb && dyToImm > 0.35;
        boolean climbDown = isClimb && dyToImm < -0.35;
        boolean isOneBlockStep = move == PathMove.STEP_UP;
        boolean isHighClimb = move == PathMove.JUMP;
        boolean isGapJump = move == PathMove.GAP_JUMP;

        if (climbDown) {
            // Going down a ladder: holding Shift makes the player hang still. Release Shift/Jump,
            // stop pressing Forward while above the target so gravity carries us down, and only
            // press Forward when we've drifted horizontally off the ladder column (to re-attach).
            mc.options.keyShift.setDown(false);
            mc.options.keySprint.setDown(false);
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
            double offColumn = Math.hypot(playerPos.x - (immediate.getX() + 0.5),
                    playerPos.z - (immediate.getZ() + 0.5));
            mc.options.keyUp.setDown(aligned && offColumn > 0.35);
        }

        // Only wall-bump jump when genuinely blocked head-on: nearly aligned, truly stationary for
        // 3+ ticks, a solid block directly in front at feet level, and passable space above it.
        boolean wallBumpJump = canWallBumpJump(mc, playerPos, yawDelta, horizSpeed, steerX, steerZ);
        boolean needsJump = !climbDown && facingForward && (
                (isHighClimb && distToImm <= 1.6)
                || (isOneBlockStep && !autoStep && distToImm <= 1.15)
                || (isGapJump && distToImm > 1.2 && distToImm <= 4.0)
                || wallBumpJump
                || climbUp
        );
        mc.options.keyJump.setDown(needsJump && (mc.player.onGround() || isClimb));

        // Stuck / lagback detection -> auto re-path (node advancement also counts as progress!)
        double distToEndSq = distToEndHoriz * distToEndHoriz + distToEndY * distToEndY;
        if (nodeIndex != nodeBefore || distToEndSq < lastProgressDistSq - 0.15) {
            lastProgressDistSq = distToEndSq;
            lastProgressMs = now;
            stalledPeriods = 0;
        } else if (now - lastProgressMs > 1600L) {
            if (activeSearch != null) {
                return status; // a repath is already running; wait for it
            }
            // If we are still on the path and not physically blocked, forgive one stale period
            // (e.g. slow ladder / jump arc), then force a repath that avoids the failed edge.
            if (!mc.player.horizontalCollision && isNearCurrentPath(playerPos, 2.0)
                    && stalledPeriods < 1) {
                stalledPeriods++;
                lastProgressMs = now;
                return status;
            }
            markCurrentEdgeFailed(playerPos);
            beginRepath(mc, now);
        }

        return status;
    }

    private void beginRepath(Minecraft mc, long now) {
        repathAttempts++;
        totalRepaths++;
        if (repathAttempts > 3 || finalGoal == null) {
            fail(mc);
            return;
        }
        if (mc.player != null) {
            lastRepathDist = mc.player.position().distanceTo(Vec3.atCenterOf(finalGoal));
        }
        beginSearch(mc, finalGoal, arrivalRadiusBlocks);
        lastProgressDistSq = Double.MAX_VALUE;
        lastProgressMs = now;
        offPathSinceMs = 0L;
        stalledPeriods = 0;
    }

    /**
     * Penalises the planner edge we are currently stuck on so the next repath routes around it.
     * The simplified path can span up to 26 blocks per WALK node, so we map the player back onto
     * the unsmoothed raw A* chain and blacklist the nearest single-block edge there. Kept bounded
     * and cleared when the walk ends.
     */
    private void markCurrentEdgeFailed(Vec3 playerPos) {
        List<PathNode> raw = rawPath.size() >= 2 ? rawPath : path;
        if (raw.size() < 2 || playerPos == null) return;

        // Restrict the search to the raw chain between the previous and current smoothed nodes,
        // i.e. the actual leg the player is traversing right now.
        int fromRaw = 0;
        int toRaw = raw.size() - 1;
        if (path.size() >= 2 && nodeIndex > 0 && nodeIndex < path.size()) {
            int prevIdx = indexOfRaw(raw, path.get(nodeIndex - 1).pos());
            int curIdx = indexOfRaw(raw, path.get(nodeIndex).pos());
            if (prevIdx >= 0 && curIdx > prevIdx) {
                fromRaw = prevIdx;
                toRaw = curIdx;
            } else if (curIdx >= 0) {
                fromRaw = 0;
                toRaw = curIdx;
            }
        }

        int bestSeg = -1;
        double bestDist = Double.MAX_VALUE;
        int lastSeg = Math.min(toRaw, raw.size() - 1);
        for (int i = fromRaw; i < lastSeg; i++) {
            Vec3 a = Vec3.atCenterOf(raw.get(i).pos());
            Vec3 b = Vec3.atCenterOf(raw.get(i + 1).pos());
            double d = distanceToSegment(playerPos, a, b);
            if (d < bestDist) {
                bestDist = d;
                bestSeg = i;
            }
        }
        if (bestSeg < 0) {
            bestSeg = Math.max(0, Math.min(fromRaw, raw.size() - 2));
        }

        long key = LocalPathfinder.edgeKey(raw.get(bestSeg).pos(), raw.get(bestSeg + 1).pos());
        failedEdges.add(key);
        while (failedEdges.size() > MAX_FAILED_EDGES) {
            Iterator<Long> it = failedEdges.iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    private static int indexOfRaw(List<PathNode> raw, BlockPos pos) {
        for (int i = 0; i < raw.size(); i++) {
            if (raw.get(i).pos().equals(pos)) return i;
        }
        return -1;
    }

    private static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        double dx = b.x - a.x;
        double dy = b.y - a.y;
        double dz = b.z - a.z;
        double lenSq = dx * dx + dy * dy + dz * dz;
        double t = lenSq < 1e-9 ? 0.0
                : ((p.x - a.x) * dx + (p.y - a.y) * dy + (p.z - a.z) * dz) / lenSq;
        t = Math.max(0.0, Math.min(1.0, t));
        double cx = a.x + dx * t;
        double cy = a.y + dy * t;
        double cz = a.z + dz * t;
        double ex = p.x - cx;
        double ey = p.y - cy;
        double ez = p.z - cz;
        return Math.sqrt(ex * ex + ey * ey + ez * ez);
    }

    /**
     * True only when the player is genuinely pinned against a climbable 1-block obstacle dead
     * ahead: nearly aligned with the steer direction, stationary for 3+ ticks, a solid block in
     * front at feet level, and passable space above it. Brushing a wall at an angle never jumps.
     */
    private boolean canWallBumpJump(Minecraft mc, Vec3 playerPos, float yawDelta,
                                    double horizSpeed, double steerX, double steerZ) {
        if (mc == null || mc.level == null) return false;
        if (Math.abs(yawDelta) >= 20.0f) return false;
        if (horizSpeed >= 0.05 || blockedSlowTicks < 3) return false;

        double dx = steerX - playerPos.x;
        double dz = steerZ - playerPos.z;
        double len = Math.hypot(dx, dz);
        if (len < 1e-4) return false;
        dx /= len;
        dz /= len;

        BlockPos front = BlockPos.containing(playerPos.x + dx * 0.6, playerPos.y, playerPos.z + dz * 0.6);
        BlockState frontState = mc.level.getBlockState(front);
        if (frontState.getCollisionShape(mc.level, front).isEmpty()) return false;
        return LocalPathfinder.isPassableHead(mc.level, front.above());
    }

    private void rememberTrail(BlockPos pos) {
        recentTrail.add(pos.immutable());
        while (recentTrail.size() > MAX_TRAIL) {
            Iterator<BlockPos> it = recentTrail.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
    }

    /**
     * True when the player is physically past the plane of node {@code idx} (within a generous corridor),
     * even if a wide corner clip meant they never entered the small arrival radius.
     * Prevents the classic "walked past it -> turn around -> walk past again" ping-pong.
     */
    private boolean hasPassedNode(Vec3 playerPos, int idx, double horizSpeed) {
        if (path == null || idx < 0 || idx >= path.size()) return false;
        PathNode node = path.get(idx);
        BlockPos n = node.pos();
        BlockPos prev = path.get(Math.max(0, idx - 1)).pos();
        // Never "pass" a step/jump/teleport while still below/above it.
        if (node.move() != PathMove.WALK && Math.abs(playerPos.y - n.getY()) > 0.6) return false;
        double sx = n.getX() - prev.getX();
        double sz = n.getZ() - prev.getZ();
        double len = Math.hypot(sx, sz);
        if (len < 0.35) return false;
        double ux = sx / len;
        double uz = sz / len;
        double rx = playerPos.x - (n.getX() + 0.5);
        double rz = playerPos.z - (n.getZ() + 0.5);
        double along = rx * ux + rz * uz;
        double perp = Math.abs(rx * uz - rz * ux);
        double maxPerp = Math.min(2.2, 1.55 + horizSpeed * 0.6);
        double dy = Math.abs(playerPos.y - n.getY());
        double distFromNode = Math.hypot(rx, rz);
        return along >= -0.04 && perp <= maxPerp && dy <= 2.2 && distFromNode <= 4.5;
    }

    /**
     * Baritone-style follow point: aim at the next node, and only look slightly past it along a
     * nearly-straight next leg when the direct shortcut is provably walkable. Sharp corners stop
     * dead at the corner node so movement never cuts across walls or overhangs.
     */
    private double[] computeLookaheadPoint(Minecraft mc, Vec3 playerPos, double lookDist) {
        int last = path.size() - 1;
        BlockPos n = path.get(nodeIndex).pos();
        boolean nFinal = (nodeIndex == last);
        double nx = n.getX() + 0.5 + (nFinal ? 0.0 : nodeOffsetX);
        double nz = n.getZ() + 0.5 + (nFinal ? 0.0 : nodeOffsetZ);
        double dx = nx - playerPos.x;
        double dz = nz - playerPos.z;
        double distToNode = Math.hypot(dx, dz);
        if (nodeIndex >= last || distToNode >= lookDist || distToNode < 1e-4) {
            return new double[]{nx, nz};
        }

        BlockPos next = path.get(nodeIndex + 1).pos();
        double nnx = next.getX() + 0.5;
        double nnz = next.getZ() + 0.5;
        double ndx = nnx - (n.getX() + 0.5);
        double ndz = nnz - (n.getZ() + 0.5);
        double nlen = Math.hypot(ndx, ndz);
        if (nlen < 1e-4) return new double[]{nx, nz};

        double dot = (dx / distToNode) * (ndx / nlen) + (dz / distToNode) * (ndz / nlen);
        if (dot < 0.8829) return new double[]{nx, nz}; // > 28 degree bend: treat as corner

        double remaining = Math.min(lookDist - distToNode, nlen);
        double tx = nnx - (n.getX() + 0.5);
        double tz = nnz - (n.getZ() + 0.5);
        double steerX = (n.getX() + 0.5) + (tx / nlen) * remaining;
        double steerZ = (n.getZ() + 0.5) + (tz / nlen) * remaining;

        // Only use the shortcut if the straight line from the player is flat-walkable.
        int feetY = Mth.floor(playerPos.y);
        if (mc != null && mc.level != null && n.getY() == next.getY() && feetY == n.getY()) {
            BlockPos from = new BlockPos(Mth.floor(playerPos.x), n.getY(), Mth.floor(playerPos.z));
            BlockPos to = new BlockPos(Mth.floor(steerX), n.getY(), Mth.floor(steerZ));
            if (LocalPathfinder.isFlatLineWalkable(mc.level, from, to)) {
                return new double[]{steerX, steerZ};
            }
        }
        return new double[]{nx, nz};
    }

    /**
     * Detects a sharp (> 45 degree) bend coming up within {@code scanDist} blocks so sprint can ease off.
     */
    private boolean hasSharpCornerAhead(Vec3 playerPos, double scanDist) {
        double cx = playerPos.x;
        double cz = playerPos.z;
        double remaining = scanDist;
        for (int i = nodeIndex; i < path.size() - 1; i++) {
            BlockPos n = path.get(i).pos();
            double nx = n.getX() + 0.5;
            double nz = n.getZ() + 0.5;
            double dx = nx - cx;
            double dz = nz - cz;
            double dist = Math.hypot(dx, dz);
            if (dist > remaining) return false;
            if (dist < 1e-4) {
                cx = nx;
                cz = nz;
                continue;
            }
            BlockPos next = path.get(i + 1).pos();
            double ndx = (next.getX() + 0.5) - nx;
            double ndz = (next.getZ() + 0.5) - nz;
            double nlen = Math.hypot(ndx, ndz);
            if (nlen > 1e-4) {
                double dot = (dx / dist) * (ndx / nlen) + (dz / dist) * (ndz / nlen);
                double turn = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
                if (turn > 45.0) return true;
            }
            remaining -= dist;
            cx = nx;
            cz = nz;
            if (remaining <= 0.0) return false;
        }
        return false;
    }

    /**
     * Horizontal distance from the player to the current path leg. Used to cache a valid leg and
     * only replan when the player is genuinely off-path or blocked.
     */
    private boolean isNearCurrentPath(Vec3 playerPos, double maxDist) {
        if (path.size() < 2) return true;
        int from = Math.max(0, nodeIndex - 1);
        int to = Math.min(path.size() - 1, nodeIndex + 2);
        double best = Double.MAX_VALUE;
        for (int i = from; i < to; i++) {
            Vec3 a = Vec3.atCenterOf(path.get(i).pos());
            Vec3 b = Vec3.atCenterOf(path.get(i + 1).pos());
            double dx = b.x - a.x;
            double dz = b.z - a.z;
            double lenSq = dx * dx + dz * dz;
            double t = lenSq < 1e-6 ? 0.0 : ((playerPos.x - a.x) * dx + (playerPos.z - a.z) * dz) / lenSq;
            t = Math.max(0.0, Math.min(1.0, t));
            double px = a.x + dx * t;
            double pz = a.z + dz * t;
            best = Math.min(best, Math.hypot(playerPos.x - px, playerPos.z - pz));
        }
        return best <= maxDist;
    }

    /**
     * After a successful AOTE/Etherwarp hop, snap the path index to the node we actually landed on.
     * If we were thrown off the path entirely, re-path from the landing spot instead of walking back.
     */
    private void resyncAfterAote(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || path.isEmpty()) return;
        Vec3 p = mc.player.position();
        int best = -1;
        for (int i = nodeIndex; i < path.size(); i++) {
            BlockPos n = path.get(i).pos();
            double dh = Math.hypot((n.getX() + 0.5) - p.x, (n.getZ() + 0.5) - p.z);
            double dy = Math.abs(n.getY() - p.y);
            if (dh <= 2.4 && dy <= 2.4) {
                best = i;
            }
        }
        if (best >= nodeIndex) {
            nodeIndex = best;
            rerollNodeWander();
            lastProgressMs = System.currentTimeMillis();
            lastProgressDistSq = Double.MAX_VALUE;
            return;
        }
        if (finalGoal == null) return;
        beginSearch(mc, finalGoal, arrivalRadiusBlocks);
    }

    private static int computeSafeMaxJump(Minecraft mc) {
        return com.macroslop.nav.WorldPredicates.computeSafeMaxJump(mc);
    }

    private static void releaseMovementKeys(Minecraft mc) {
        com.macroslop.input.InputController.releaseMovementKeys(mc);
    }

    public void emitPathGizmos(int color) {
        if (status != Status.WALKING || path.size() < 2) return;
        for (int i = Math.max(0, nodeIndex - 1); i < path.size() - 1; i++) {
            PathNode aNode = path.get(i);
            PathNode bNode = path.get(i + 1);
            BlockPos a = aNode.pos();
            BlockPos b = bNode.pos();
            int segColor = switch (bNode.move()) {
                case AOTE -> 0xFFFFD700;
                case GAP_JUMP -> 0xFF4CC38A;
                case DROP -> 0xFFFF8A4C;
                case CLIMB -> 0xFF38BDF8;
                case JUMP, STEP_UP -> 0xFFB8E986;
                case WALK -> color;
            };
            int lineColor = ModernUi.withAlpha(segColor, 220);
            Vec3 va = new Vec3(a.getX() + 0.5, a.getY() + 0.25, a.getZ() + 0.5);
            Vec3 vb = new Vec3(b.getX() + 0.5, b.getY() + 0.25, b.getZ() + 0.5);
            Gizmos.line(va, vb, lineColor, 2.2f);
        }
    }
}
