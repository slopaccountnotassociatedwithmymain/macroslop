package com.macroslop.tasks.mining;

import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.MiningMacroController;
import com.macroslop.PathWalker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;

/**
 * Vein block scanner, priority scorer, visible face-center aimer, Titanium re-click handler,
 * Precision Miner particle tracker, Next-Block Lookahead, and core SEARCHING/ROTATING/MINING loop.
 */
public final class VeinMinerTask {
    public record TargetCandidate(BlockPos pos, Vec3 aimPoint, double score) {}

    private BlockPos currentTarget = null;
    private BlockPos lastMinedPos = null;
    private Block currentTargetBlock = null;
    private Vec3 currentAimPoint = null;
    private BlockPos nextTarget = null;
    private Vec3 nextAimPoint = null;
    private long targetStartMs = 0L;
    private int offTargetTicks = 0;
    private long lastLookaheadMs = 0L;

    // Precision Miner particle snapshot (written on packet/client thread, read on client tick)
    private volatile Vec3 lastParticlePos = null;
    private volatile long lastParticleMs = 0L;
    private long lastPrecisionAimMs = 0L;

    private final Map<BlockPos, Long> ignoredUntil = new HashMap<>();
    private int blocksMined = 0;
    private int titaniumMined = 0;

    public BlockPos getCurrentTarget() { return currentTarget; }
    public BlockPos getNextTarget() { return nextTarget; }
    public int getBlocksMined() { return blocksMined; }
    public int getTitaniumMined() { return titaniumMined; }

    public void resetStats() {
        blocksMined = 0;
        titaniumMined = 0;
    }

    public void onParticle(Vec3 pos, long now) {
        lastParticlePos = pos;
        lastParticleMs = now;
    }

    public void clearTarget() {
        currentTarget = null;
        currentTargetBlock = null;
        currentAimPoint = null;
    }

    public void resetOnStart() {
        clearTarget();
        lastMinedPos = null;
        nextTarget = null;
        nextAimPoint = null;
        lastParticlePos = null;
        offTargetTicks = 0;
        ignoredUntil.clear();
    }

    public void resetOnStop() {
        clearTarget();
        lastMinedPos = null;
        nextTarget = null;
        nextAimPoint = null;
        offTargetTicks = 0;
    }

    public MiningMacroController.State tickMiningLoop(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            long now,
            MiningMacroController.State state,
            long waitUntilMs,
            PathWalker pathWalker,
            RouteRunnerTask routeRunner,
            RouteRunnerTask.Host routeHost,
            LongConsumer setWaitUntilMs
    ) {
        // Handle finger-lift pause (~250ms) when a block transforms into a non-bedrock block (e.g. Titanium)
        if (state == MiningMacroController.State.RECLICK_PAUSE) {
            mc.options.keyAttack.setDown(false);
            if (now < waitUntilMs) return state;

            if (currentTarget != null) {
                BlockState st = mc.level.getBlockState(currentTarget);
                if (isTargetBlock(st, cfg) && MiningContext.isWithinReach(mc, currentTarget, cfg.reach)) {
                    currentTargetBlock = st.getBlock();
                    targetStartMs = now;
                    offTargetTicks = 0;
                    state = MiningMacroController.State.MINING;
                } else {
                    clearTarget();
                    state = MiningMacroController.State.SEARCHING;
                }
            } else {
                state = MiningMacroController.State.SEARCHING;
            }
        }

        if (state == MiningMacroController.State.SEARCHING && now < waitUntilMs) {
            mc.options.keyAttack.setDown(false);
            return state;
        }

        if (!ignoredUntil.isEmpty()) {
            ignoredUntil.entrySet().removeIf(e -> now >= e.getValue());
        }

        // Validate current target and detect block transformation (e.g. Mithril -> Titanium vs -> Bedrock)
        if (currentTarget != null) {
            MiningMacroController.State validated = validateCurrentTarget(mc, cfg, now, state, routeRunner, setWaitUntilMs);
            if (validated != null) return validated;
        }

        // Per-waypoint MINE_FOR_SECONDS / WAIT_RESPAWN timer expiry
        com.macroslop.config.MiningWaypoint arrivedWp = routeRunner.getCurrentArrivedWaypoint();
        if (cfg.useRoute && arrivedWp != null
                && (arrivedWp.action == com.macroslop.config.WaypointAction.MINE_FOR_SECONDS
                || arrivedWp.action == com.macroslop.config.WaypointAction.WAIT_RESPAWN)
                && now >= routeRunner.getWaypointActionEndMs()) {
            mc.options.keyAttack.setDown(false);
            clearTarget();
            routeRunner.clearCurrentArrivedWaypoint();
            if (routeRunner.tryMoveToMoreOreOrNextWaypoint(mc, cfg, pathWalker, now, routeHost)) {
                return null; // routeHost already updated state
            }
        }

        // Find next visible vein block within reach
        if (currentTarget == null) {
            TargetCandidate next = findBestTarget(mc, cfg, routeRunner);
            if (next == null) {
                mc.options.keyAttack.setDown(false);
                if (cfg.mode == com.macroslop.config.MiningMode.POWDER_GRIND && !cfg.useRoute) {
                    setWaitUntilMs.accept(now + 900L);
                    return MiningMacroController.State.POWDER_WALKING;
                }
                arrivedWp = routeRunner.getCurrentArrivedWaypoint();
                if (cfg.useRoute && arrivedWp != null && now < routeRunner.getWaypointActionEndMs()) {
                    if (arrivedWp.action == com.macroslop.config.WaypointAction.WAIT_RESPAWN) {
                        return MiningMacroController.State.WAYPOINT_WAIT_RESPAWN;
                    } else if (arrivedWp.action == com.macroslop.config.WaypointAction.MINE_FOR_SECONDS) {
                        setWaitUntilMs.accept(now + 200L);
                        return MiningMacroController.State.SEARCHING;
                    }
                }
                routeRunner.clearCurrentArrivedWaypoint();
                if (routeRunner.tryMoveToMoreOreOrNextWaypoint(mc, cfg, pathWalker, now, routeHost)) {
                    return null;
                }
                setWaitUntilMs.accept(now + 250L);
                return MiningMacroController.State.SEARCHING;
            }
            currentTarget = next.pos;
            currentTargetBlock = mc.level.getBlockState(next.pos).getBlock();
            currentAimPoint = next.aimPoint;
            targetStartMs = now;
            offTargetTicks = 0;
            MiningContext.aimAtPointNatural(mc, currentAimPoint, cfg.rotateDurationSec);
            state = MiningMacroController.State.ROTATING;
        }

        if (state == MiningMacroController.State.ROTATING) {
            state = tickRotating(mc, cfg, now);
            if (state == MiningMacroController.State.SEARCHING) return state;
        }

        if (state == MiningMacroController.State.MINING) {
            state = tickMining(mc, cfg, now, routeRunner);
        }
        return state;
    }

    private MiningMacroController.State validateCurrentTarget(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            long now,
            MiningMacroController.State state,
            RouteRunnerTask routeRunner,
            LongConsumer setWaitUntilMs
    ) {
        BlockState targetState = mc.level.getBlockState(currentTarget);
        Block actualBlock = targetState.getBlock();
        boolean inReach = MiningContext.isWithinReach(mc, currentTarget, cfg.reach);

        if (currentTargetBlock != null && actualBlock != currentTargetBlock) {
            if (state == MiningMacroController.State.MINING) {
                blocksMined++;
                if (currentTargetBlock == Blocks.POLISHED_DIORITE) {
                    titaniumMined++;
                }
            }
            if (!targetState.isAir() && !targetState.is(Blocks.BEDROCK)) {
                mc.options.keyAttack.setDown(false);
                currentTargetBlock = actualBlock;
                setWaitUntilMs.accept(now + MiningContext.randomInt(220, 290));
                return MiningMacroController.State.RECLICK_PAUSE;
            }
            lastMinedPos = currentTarget;
            if (cfg.useRoute && currentTarget != null) {
                routeRunner.getMinedAtCurrentWaypoint().add(currentTarget.immutable());
            }
            if (cfg.nextBlockLookahead && nextTarget != null && !nextTarget.equals(currentTarget)) {
                BlockState ns = mc.level.getBlockState(nextTarget);
                boolean alreadyDoneHere = routeRunner.shouldIgnoreMinedAtCurrentWaypoint(cfg)
                        && routeRunner.getMinedAtCurrentWaypoint().contains(nextTarget) && !isTitanium(ns);
                if (!alreadyDoneHere && isTargetBlock(ns, cfg)
                        && MiningContext.isWithinReach(mc, nextTarget, cfg.reach)
                        && !ignoredUntil.containsKey(nextTarget)) {
                    Vec3 nAim = findVisibleAimPoint(mc, mc.player.getEyePosition(), nextTarget, true);
                    if (nAim != null) {
                        currentTarget = nextTarget;
                        currentTargetBlock = ns.getBlock();
                        currentAimPoint = nAim;
                        nextTarget = null;
                        nextAimPoint = null;
                        targetStartMs = now;
                        offTargetTicks = 0;
                        MiningContext.aimAtPointNatural(mc, currentAimPoint, Math.min(0.16f, cfg.rotateDurationSec));
                        mc.options.keyAttack.setDown(isCrosshairOnTarget(mc, currentTarget));
                        return MiningMacroController.State.ROTATING;
                    }
                }
            }
            mc.options.keyAttack.setDown(false);
            clearTarget();
            nextTarget = null;
            nextAimPoint = null;
            setWaitUntilMs.accept(now + MiningContext.randomInt(10, 28));
            return MiningMacroController.State.SEARCHING;
        }
        if (!isTargetBlock(targetState, cfg) || !inReach) {
            mc.options.keyAttack.setDown(false);
            clearTarget();
            setWaitUntilMs.accept(now + MiningContext.randomInt(35, 95));
            return MiningMacroController.State.SEARCHING;
        }
        if (state == MiningMacroController.State.MINING && (now - targetStartMs) > cfg.maxBreakTimeoutSec * 1000L) {
            mc.options.keyAttack.setDown(false);
            ignoredUntil.put(currentTarget, now + 5000L);
            clearTarget();
            setWaitUntilMs.accept(now + MiningContext.randomInt(50, 120));
            return MiningMacroController.State.SEARCHING;
        }
        return null;
    }

    private MiningMacroController.State tickRotating(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        boolean pointingAtTarget = isCrosshairOnTarget(mc, currentTarget);
        if (pointingAtTarget) {
            mc.options.keyAttack.setDown(true);
            if (!MacroslopClient.getController().isActive()) {
                targetStartMs = now;
                offTargetTicks = 0;
                return MiningMacroController.State.MINING;
            }
        } else if (!MacroslopClient.getController().isActive()) {
            Vec3 strictAim = findVisibleAimPoint(mc, mc.player.getEyePosition(), currentTarget, false);
            if (strictAim != null) {
                currentAimPoint = strictAim;
                MiningContext.aimAtPointNatural(mc, currentAimPoint, Math.min(0.12f, cfg.rotateDurationSec));
            } else {
                ignoredUntil.put(currentTarget, now + 3000L);
                clearTarget();
                return MiningMacroController.State.SEARCHING;
            }
        } else {
            mc.options.keyAttack.setDown(false);
        }
        return MiningMacroController.State.ROTATING;
    }

    private MiningMacroController.State tickMining(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, long now, RouteRunnerTask routeRunner) {
        if (isCrosshairOnTarget(mc, currentTarget)) {
            offTargetTicks = 0;
            mc.options.keyAttack.setDown(true);

            Vec3 pPos = lastParticlePos;
            if (cfg.precisionMinerTrack && pPos != null
                    && (now - lastParticleMs) < 900L && (now - lastPrecisionAimMs) > 260L) {
                Vec3 center = Vec3.atCenterOf(currentTarget);
                if (pPos.distanceTo(center) <= 0.85
                        && hitsBlock(mc, mc.player.getEyePosition(), pPos, currentTarget)) {
                    lastPrecisionAimMs = now;
                    MiningContext.aimAtPointNatural(mc, pPos, Math.min(0.14f, cfg.rotateDurationSec));
                }
            }

            if (cfg.nextBlockLookahead && (now - lastLookaheadMs) > 100L) {
                lastLookaheadMs = now;
                TargetCandidate upcoming = findBestTargetExcluding(mc, cfg, currentTarget, routeRunner);
                nextTarget = upcoming != null ? upcoming.pos : null;
                nextAimPoint = upcoming != null ? upcoming.aimPoint : null;
            }
            return MiningMacroController.State.MINING;
        }
        offTargetTicks++;
        if (offTargetTicks >= 3) {
            mc.options.keyAttack.setDown(false);
            Vec3 strictAim = findVisibleAimPoint(mc, mc.player.getEyePosition(), currentTarget, false);
            offTargetTicks = 0;
            if (strictAim != null) {
                currentAimPoint = strictAim;
                MiningContext.aimAtPointNatural(mc, currentAimPoint, Math.min(0.15f, cfg.rotateDurationSec));
                return MiningMacroController.State.ROTATING;
            }
            ignoredUntil.put(currentTarget, now + 3000L);
            clearTarget();
            return MiningMacroController.State.SEARCHING;
        }
        return MiningMacroController.State.MINING;
    }

    public TargetCandidate findBestTarget(Minecraft mc, com.macroslop.config.MiningConfig cfg, RouteRunnerTask routeRunner) {
        return findBestTargetExcluding(mc, cfg, null, routeRunner);
    }

    public TargetCandidate findBestTargetExcluding(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, BlockPos exclude, RouteRunnerTask routeRunner) {
        Vec3 eye = mc.player.getEyePosition();
        float curYaw = Mth.wrapDegrees(mc.player.getYRot());
        float curPitch = mc.player.getXRot();

        int r = (int) Math.ceil(cfg.reach);
        int cx = Mth.floor(eye.x);
        int cy = Mth.floor(eye.y);
        int cz = Mth.floor(eye.z);
        double reachSq = cfg.reach * cfg.reach;

        com.macroslop.config.MiningPriorityPreset effectivePriority = cfg.priorityPreset != null
                ? cfg.priorityPreset : com.macroslop.config.MiningPriorityPreset.TITANIUM_FIRST;
        if (cfg.autoCommissionPriority && MacroslopClient.getStatsHud().isTitaniumCommissionActive()) {
            effectivePriority = com.macroslop.config.MiningPriorityPreset.TITANIUM_FIRST;
        }

        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        TargetCandidate best = null;

        for (int y = cy - r; y <= cy + r; y++) {
            for (int x = cx - r; x <= cx + r; x++) {
                for (int z = cz - r; z <= cz + r; z++) {
                    double dx = (x + 0.5) - eye.x;
                    double dy = (y + 0.5) - eye.y;
                    double dz = (z + 0.5) - eye.z;
                    double distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq > reachSq) continue;

                    probe.set(x, y, z);
                    if (exclude != null && probe.equals(exclude)) continue;
                    BlockState st = mc.level.getBlockState(probe);
                    if (!isTargetBlock(st, cfg)) continue;

                    BlockPos imm = probe.immutable();
                    if (ignoredUntil.containsKey(imm)) continue;
                    if (routeRunner.shouldIgnoreMinedAtCurrentWaypoint(cfg)
                            && routeRunner.getMinedAtCurrentWaypoint().contains(imm) && !isTitanium(st)) continue;

                    Vec3 aim = findVisibleAimPoint(mc, eye, imm, true);
                    if (aim == null) continue;

                    float[] ang = MiningContext.computeAngles(eye, aim);
                    float dYaw = Math.abs(Mth.wrapDegrees(ang[0] - curYaw));
                    float dPitch = Math.abs(ang[1] - curPitch);
                    double angleCost = Math.sqrt(dYaw * dYaw + dPitch * dPitch);

                    double priorityPenalty = computePriorityPenalty(st, cfg, effectivePriority);
                    double clusterBonus = (cfg.veinClustering && lastMinedPos != null && imm.distSqr(lastMinedPos) <= 3.2)
                            ? -24.0 : 0.0;
                    double spreadBonus = 0.0;
                    if (cfg.mode == com.macroslop.config.MiningMode.MINES_OF_DIVAN && cfg.divanSpreadOptimize) {
                        int adjGold = 0;
                        if (isTargetBlock(mc.level.getBlockState(imm.north()), cfg)) adjGold++;
                        if (isTargetBlock(mc.level.getBlockState(imm.south()), cfg)) adjGold++;
                        if (isTargetBlock(mc.level.getBlockState(imm.east()), cfg)) adjGold++;
                        if (isTargetBlock(mc.level.getBlockState(imm.west()), cfg)) adjGold++;
                        if (isTargetBlock(mc.level.getBlockState(imm.above()), cfg)) adjGold++;
                        if (isTargetBlock(mc.level.getBlockState(imm.below()), cfg)) adjGold++;
                        spreadBonus = -14.0 * adjGold;
                    }
                    double score = priorityPenalty + angleCost + Math.sqrt(distSq) * 4.0 + clusterBonus + spreadBonus;

                    if (best == null || score < best.score) {
                        best = new TargetCandidate(imm, aim, score);
                    }
                }
            }
        }
        return best;
    }

    public BlockPos findNearestVeinBlockInRadius(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, int radius, RouteRunnerTask routeRunner) {
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        int r = Math.max(5, Math.min(24, radius));

        for (int dy = -4; dy <= 5; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    double dSq = dx * dx + dy * dy + dz * dz;
                    if (dSq <= cfg.reach * cfg.reach || dSq > r * r) continue;
                    probe.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState st = mc.level.getBlockState(probe);
                    if (!isTargetBlock(st, cfg)) continue;
                    BlockPos imm = probe.immutable();
                    if (ignoredUntil.containsKey(imm)) continue;
                    if (routeRunner.shouldIgnoreMinedAtCurrentWaypoint(cfg)
                            && routeRunner.getMinedAtCurrentWaypoint().contains(imm) && !isTitanium(st)) continue;
                    double score = (cfg.titaniumPriority && isTitanium(st) ? 0.0 : 100.0) + dSq;
                    if (score < bestScore) {
                        bestScore = score;
                        best = imm;
                    }
                }
            }
        }
        return best;
    }

    private static double computePriorityPenalty(
            BlockState st, com.macroslop.config.MiningConfig cfg, com.macroslop.config.MiningPriorityPreset preset) {
        boolean isTi = isTitanium(st);
        boolean isMithril = st.is(Blocks.DARK_PRISMARINE) || st.is(Blocks.PRISMARINE_BRICKS)
                || st.is(Blocks.PRISMARINE) || st.is(Blocks.WOOL.lightBlue())
                || st.is(Blocks.WOOL.gray()) || st.is(Blocks.DYED_TERRACOTTA.cyan());
        boolean isGem = isGemstone(st, cfg);
        boolean isOre = isNormalOre(st) || isRawOreBlock(st) || isLiteralMineralBlock(st);

        return switch (preset) {
            case TITANIUM_FIRST -> isTi ? 0.0 : (isGem ? 260.0 : (isMithril ? 420.0 : (isOre ? 520.0 : 750.0)));
            case MITHRIL_FIRST -> isMithril ? 0.0 : (isTi ? (cfg.titaniumPriority ? 60.0 : 280.0) : (isOre ? 420.0 : 700.0));
            case GEMSTONE_FIRST -> isGem ? 0.0 : (isTi ? 220.0 : (isMithril ? 420.0 : 700.0));
            case ORES_FIRST -> isOre ? 0.0 : (isTi ? 200.0 : (isMithril ? 420.0 : 700.0));
        };
    }

    public static Vec3 findVisibleAimPoint(Minecraft mc, Vec3 eye, BlockPos pos, boolean allowJitter) {
        BlockState state = mc.level.getBlockState(pos);
        AABB shape = state.getShape(mc.level, pos).isEmpty()
                ? new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0)
                : state.getShape(mc.level, pos).bounds();

        double minX = pos.getX() + shape.minX, maxX = pos.getX() + shape.maxX;
        double minY = pos.getY() + shape.minY, maxY = pos.getY() + shape.maxY;
        double minZ = pos.getZ() + shape.minZ, maxZ = pos.getZ() + shape.maxZ;
        double bx = (minX + maxX) * 0.5;
        double by = (minY + maxY) * 0.5;
        double bz = (minZ + maxZ) * 0.5;
        double hx = Math.max(0.01, (maxX - minX) * 0.5 - 0.01);
        double hy = Math.max(0.01, (maxY - minY) * 0.5 - 0.01);
        double hz = Math.max(0.01, (maxZ - minZ) * 0.5 - 0.01);

        double dx = eye.x - bx;
        double dy = eye.y - by;
        double dz = eye.z - bz;

        List<Vec3> candidates = new ArrayList<>(7);
        if (Math.abs(dx) >= Math.abs(dy) && Math.abs(dx) >= Math.abs(dz)) {
            candidates.add(new Vec3(bx + (dx > 0 ? hx : -hx), by, bz));
        } else if (Math.abs(dz) >= Math.abs(dy)) {
            candidates.add(new Vec3(bx, by, bz + (dz > 0 ? hz : -hz)));
        } else {
            candidates.add(new Vec3(bx, by + (dy > 0 ? hy : -hy), bz));
        }

        candidates.add(new Vec3(bx, by, bz));
        if (dx > 0.1) candidates.add(new Vec3(bx + hx, by, bz));
        if (dx < -0.1) candidates.add(new Vec3(bx - hx, by, bz));
        if (dz > 0.1) candidates.add(new Vec3(bx, by, bz + hz));
        if (dz < -0.1) candidates.add(new Vec3(bx, by, bz - hz));
        if (dy > 0.1) candidates.add(new Vec3(bx, by + hy, bz));
        if (dy < -0.1) candidates.add(new Vec3(bx, by - hy, bz));

        for (Vec3 base : candidates) {
            if (hitsBlock(mc, eye, base, pos)) {
                if (allowJitter) {
                    double jScaleX = Math.min(0.11, hx * 0.35);
                    double jScaleY = Math.min(0.11, hy * 0.35);
                    double jScaleZ = Math.min(0.11, hz * 0.35);
                    double jx = Math.abs(base.x - bx) >= hx - 0.02 ? 0.0 : MiningContext.randomFloat((float) -jScaleX, (float) jScaleX);
                    double jy = Math.abs(base.y - by) >= hy - 0.02 ? 0.0 : MiningContext.randomFloat((float) -jScaleY, (float) jScaleY);
                    double jz = Math.abs(base.z - bz) >= hz - 0.02 ? 0.0 : MiningContext.randomFloat((float) -jScaleZ, (float) jScaleZ);
                    Vec3 jittered = new Vec3(base.x + jx, base.y + jy, base.z + jz);
                    if (hitsBlock(mc, eye, jittered, pos)) {
                        return jittered;
                    }
                }
                return base;
            }
        }
        return null;
    }

    public static boolean hitsBlock(Minecraft mc, Vec3 eye, Vec3 targetPoint, BlockPos expectedPos) {
        BlockHitResult hit = mc.level.clip(new ClipContext(
                eye, targetPoint, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(expectedPos);
    }

    public static boolean isCrosshairOnTarget(Minecraft mc, BlockPos target) {
        if (mc == null || target == null) return false;
        HitResult hr = mc.hitResult;
        return hr instanceof BlockHitResult bhr
                && bhr.getType() == HitResult.Type.BLOCK
                && bhr.getBlockPos().equals(target);
    }

    public static boolean isTitanium(BlockState s) {
        return s.is(Blocks.POLISHED_DIORITE);
    }

    public static boolean isNormalOre(BlockState s) {
        return s.is(Blocks.COAL_ORE) || s.is(Blocks.DEEPSLATE_COAL_ORE)
                || s.is(Blocks.IRON_ORE) || s.is(Blocks.DEEPSLATE_IRON_ORE)
                || s.is(Blocks.GOLD_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE)
                || s.is(Blocks.LAPIS_ORE) || s.is(Blocks.DEEPSLATE_LAPIS_ORE)
                || s.is(Blocks.REDSTONE_ORE) || s.is(Blocks.DEEPSLATE_REDSTONE_ORE)
                || s.is(Blocks.EMERALD_ORE) || s.is(Blocks.DEEPSLATE_EMERALD_ORE)
                || s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE)
                || s.is(Blocks.COPPER_ORE) || s.is(Blocks.DEEPSLATE_COPPER_ORE)
                || s.is(Blocks.NETHER_GOLD_ORE) || s.is(Blocks.NETHER_QUARTZ_ORE);
    }

    public static boolean isRawOreBlock(BlockState s) {
        return s.is(Blocks.RAW_IRON_BLOCK)
                || s.is(Blocks.RAW_GOLD_BLOCK)
                || s.is(Blocks.RAW_COPPER_BLOCK);
    }

    public static boolean isLiteralMineralBlock(BlockState s) {
        return s.is(Blocks.COAL_BLOCK)
                || s.is(Blocks.IRON_BLOCK)
                || s.is(Blocks.GOLD_BLOCK)
                || s.is(Blocks.LAPIS_BLOCK)
                || s.is(Blocks.REDSTONE_BLOCK)
                || s.is(Blocks.EMERALD_BLOCK)
                || s.is(Blocks.DIAMOND_BLOCK)
                || Blocks.COPPER_BLOCK.asList().contains(s.getBlock());
    }

    public static boolean isGemstone(BlockState s, com.macroslop.config.MiningConfig cfg) {
        if (cfg == null || !cfg.mineGemstones) return false;
        boolean panes = cfg.mineGemstonePanes;
        if (cfg.gemRuby && (s.is(Blocks.STAINED_GLASS.red()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.red())))) return true;
        if (cfg.gemAmber && (s.is(Blocks.STAINED_GLASS.orange()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.orange())))) return true;
        if (cfg.gemTopaz && (s.is(Blocks.STAINED_GLASS.yellow()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.yellow())))) return true;
        if (cfg.gemJade && (s.is(Blocks.STAINED_GLASS.lime()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.lime())))) return true;
        if (cfg.gemSapphire && (s.is(Blocks.STAINED_GLASS.lightBlue()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.lightBlue())))) return true;
        if (cfg.gemAmethyst && (s.is(Blocks.STAINED_GLASS.purple()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.purple())))) return true;
        if (cfg.gemJasper && (s.is(Blocks.STAINED_GLASS.magenta()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.magenta())))) return true;
        if (cfg.gemOpal && (s.is(Blocks.STAINED_GLASS.white()) || (panes && s.is(Blocks.STAINED_GLASS_PANE.white())))) return true;
        return false;
    }

    public static boolean isTargetBlock(BlockState s, com.macroslop.config.MiningConfig cfg) {
        if (s.isAir() || s.is(Blocks.BEDROCK)) return false;
        if (cfg.mode == com.macroslop.config.MiningMode.MINES_OF_DIVAN) {
            if (cfg.divanMode == com.macroslop.config.DivanSubMode.GOLD_MINING) {
                if (s.is(Blocks.GOLD_BLOCK)) return true;
                return cfg.divanIncludeGoldOres && (s.is(Blocks.GOLD_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE) || s.is(Blocks.RAW_GOLD_BLOCK));
            }
            return false;
        }
        if (cfg.mineTitanium && isTitanium(s)) return true;
        if (cfg.mineMithrilDarkPrismarine && s.is(Blocks.DARK_PRISMARINE)) return true;
        if (cfg.mineMithrilPrismarineBricks && s.is(Blocks.PRISMARINE_BRICKS)) return true;
        if (cfg.mineMithrilPrismarine && s.is(Blocks.PRISMARINE)) return true;
        if (cfg.mineMithrilLightBlueWool && s.is(Blocks.WOOL.lightBlue())) return true;
        if (cfg.mineMithrilGrayWool && s.is(Blocks.WOOL.gray())) return true;
        if (cfg.mineMithrilCyanTerracotta && s.is(Blocks.DYED_TERRACOTTA.cyan())) return true;
        if (cfg.mineClassicOres) {
            if (cfg.mineNormalOres && isNormalOre(s)) return true;
            if (cfg.mineRawOreBlocks && isRawOreBlock(s)) return true;
            if (cfg.mineLiteralMineralBlocks && isLiteralMineralBlock(s)) return true;
        }
        if (isGemstone(s, cfg)) return true;
        if ((cfg.mineHardstone || cfg.mode == com.macroslop.config.MiningMode.POWDER_GRIND)
                && (s.is(Blocks.STONE) || s.is(Blocks.INFESTED_STONE))) return true;
        if (cfg.mineGlacite && s.is(Blocks.PACKED_ICE)) return true;
        if (cfg.mineUmber && (s.is(Blocks.TERRACOTTA) || s.is(Blocks.DYED_TERRACOTTA.brown())
                || s.is(Blocks.DYED_TERRACOTTA.red()) || s.is(Blocks.SMOOTH_RED_SANDSTONE))) return true;
        if (cfg.mineTungsten && (s.is(Blocks.CLAY) || s.is(Blocks.COBBLESTONE))) return true;
        return false;
    }
}
