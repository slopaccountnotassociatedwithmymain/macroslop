package com.macroslop.tasks.mining;

import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.MiningMacroController;
import com.macroslop.PathWalker;
import com.macroslop.input.InputController;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mines of Divan Metal Detector Treasure Finder:
 * SkyHanni exact anchor lookup (39 chest offsets), 3D least-squares trilateration fallback,
 * rough-terrain PathWalker/AOTE navigation, and reach-distance chest claiming.
 */
public final class DivanTreasureTask {
    private record DetectorSample(double x, double y, double z, double dist) {}

    private static final Pattern DETECTOR_PATTERN =
            Pattern.compile("treasure:\\s*([0-9]+(?:\\.[0-9]+)?)\\s*m", Pattern.CASE_INSENSITIVE);

    // Exact 39 Mines of Divan relative chest offsets from SkyHanni-REPO/constants/MetalDetectorChests.json
    private static final int[][] DIVAN_CHEST_OFFSETS = {
            {-7, 38, -2}, {-15, 38, 31}, {-17, 38, 19}, {47, 37, 33}, {36, 38, 45},
            {48, 39, 45}, {45, 39, -13}, {-38, 38, 21}, {42, 38, 27}, {29, 39, -7},
            {22, 38, -15}, {-7, 39, -26}, {-2, 38, -6}, {43, 39, -21}, {10, 38, -11},
            {17, 38, 49}, {19, 38, -17}, {-35, 39, 35}, {25, 39, 5}, {-37, 36, 46},
            {-24, 38, 49}, {-7, 38, 48}, {-14, 39, -24}, {-18, 39, 44}, {-1, 38, -23},
            {41, 37, -37}, {19, 38, -38}, {-7, 39, 27}, {42, 38, 19}, {-33, 39, 31},
            {6, 39, 25}, {-2, 38, -17}, {-15, 39, 5}, {-20, 39, -12}, {-25, 38, 30},
            {28, 39, -35}, {-19, 39, -22}, {4, 38, -15}, {36, 38, 17}
    };

    private final List<DetectorSample> samples = new ArrayList<>();
    private final List<BlockPos> predictedChests = new ArrayList<>();
    private BlockPos baseCoords = null;
    private BlockPos ignorePos = null;
    private long lastBaseScanMs = 0L;
    private long lastAoteMs = 0L;
    private BlockPos treasureTarget = null;
    private int probeStep = 0;
    private long claimStartMs = 0L;
    private long lastClickMs = 0L;
    private int treasuresFound = 0;

    // Volatile thread-boundary fields written by chat/actionbar thread, read by client tick
    private volatile double lastDetectorDist = -1.0;
    private volatile long lastDetectorMs = 0L;
    private volatile boolean treasureClaimed = false;

    public int getTreasuresFound() { return treasuresFound; }
    public double getLastDetectorDist() { return lastDetectorDist; }
    public BlockPos getTreasureTarget() { return treasureTarget; }

    public void resetStats() {
        treasuresFound = 0;
    }

    public void resetOnStart() {
        samples.clear();
        predictedChests.clear();
        baseCoords = null;
        ignorePos = null;
        lastBaseScanMs = 0L;
        lastAoteMs = 0L;
        treasureTarget = null;
        probeStep = 0;
        treasureClaimed = false;
        lastDetectorDist = -1.0;
        lastDetectorMs = 0L;
    }

    public void onChatMessage(String clean, String lower) {
        // Mines of Divan Metal Detector action bar: "TREASURE: 14.2m"
        Matcher dm = DETECTOR_PATTERN.matcher(clean);
        if (dm.find()) {
            try {
                lastDetectorDist = Double.parseDouble(dm.group(1));
                lastDetectorMs = System.currentTimeMillis();
            } catch (NumberFormatException ignored) {}
        }
        if (lower.contains("you found ")
                && (lower.contains("scavenger") || lower.contains("treasure")
                || lower.contains("tool") || lower.contains("metal detector"))) {
            treasureClaimed = true;
        }
    }

    public MiningMacroController.State tick(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            long now,
            MiningMacroController.State state,
            PathWalker pathWalker,
            TreasureChestSolver chestSolver,
            long waitUntilMs,
            boolean outOfManaDetected,
            Runnable clearOutOfMana,
            LongConsumer setWaitUntilMs,
            LongConsumer setSuppressTpCheckUntilMs
    ) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyShift.setDown(false);

        findBaseCoordinates(mc, now);

        int detSlot = resolveDetectorSlot(mc, cfg);
        if (detSlot >= 0 && mc.player.getInventory().getSelectedSlot() != detSlot && now >= waitUntilMs) {
            mc.player.getInventory().setSelectedSlot(detSlot);
        }

        if (treasureClaimed) {
            treasureClaimed = false;
            treasuresFound++;
            ignorePos = treasureTarget;
            clearCandidateState();
            probeStep = 0;
            clearOutOfMana.run();
            pathWalker.stop(mc);
            setWaitUntilMs.accept(now + MiningContext.randomInt(320, 500));
            return MiningMacroController.State.DIVAN_TREASURE_PROBE;
        }

        updateTargetFromReading(mc, now);

        double distToSolved = treasureTarget != null
                ? mc.player.getEyePosition().distanceTo(Vec3.atCenterOf(treasureTarget)) : 999.0;
        boolean closeByDetector = lastDetectorDist > 0.0 && lastDetectorDist <= 2.4 && (now - lastDetectorMs) < 1200L;
        if ((distToSolved <= 4.3 || closeByDetector) && state != MiningMacroController.State.DIVAN_TREASURE_CLAIM) {
            pathWalker.stop(mc);
            claimStartMs = now;
            lastClickMs = 0L;
            BlockPos claimPos = treasureTarget != null ? treasureTarget : mc.player.blockPosition().below();
            MiningContext.aimAtPointNatural(mc, Vec3.atCenterOf(claimPos), Math.min(0.20f, cfg.rotateDurationSec));
            return MiningMacroController.State.DIVAN_TREASURE_CLAIM;
        }

        if (state == MiningMacroController.State.DIVAN_TREASURE_CLAIM) {
            return tickClaiming(mc, chestSolver, now);
        }

        if (now < waitUntilMs) return state;

        if (state == MiningMacroController.State.DIVAN_TREASURE_WALK) {
            return tickWalking(mc, cfg, pathWalker, now, distToSolved, outOfManaDetected, setWaitUntilMs, setSuppressTpCheckUntilMs);
        }

        if (treasureTarget != null) {
            int aoteSlot = MiningContext.resolveAoteSlot(mc, cfg);
            if (pathWalker.startTo(mc, treasureTarget, 3, true, aoteSlot)) {
                return MiningMacroController.State.DIVAN_TREASURE_WALK;
            }
            if (tryRoughTerrainAote(mc, cfg, treasureTarget, now, outOfManaDetected, setWaitUntilMs, setSuppressTpCheckUntilMs)) {
                return state;
            }
            treasureTarget = null;
        }

        if (state == MiningMacroController.State.DIVAN_TREASURE_PROBE && pathWalker.isWalking()) {
            PathWalker.Status ws = pathWalker.tick(mc);
            if (ws == PathWalker.Status.ARRIVED || ws == PathWalker.Status.FAILED || ws == PathWalker.Status.IDLE) {
                pathWalker.stop(mc);
                probeStep = (probeStep + 1) % 4;
                setWaitUntilMs.accept(now + 220L);
            }
            return state;
        }

        BlockPos feet = mc.player.blockPosition();
        int[][] offsets = {{3, 0}, {0, 3}, {-3, 0}, {0, -3}};
        int[] off = offsets[probeStep % 4];
        BlockPos probeGoal = feet.offset(off[0], 0, off[1]);
        if (pathWalker.startTo(mc, probeGoal, 1, true)) {
            return MiningMacroController.State.DIVAN_TREASURE_PROBE;
        }
        probeStep = (probeStep + 1) % 4;
        setWaitUntilMs.accept(now + 250L);
        return state;
    }

    private MiningMacroController.State tickClaiming(Minecraft mc, TreasureChestSolver chestSolver, long now) {
        BlockPos claimPos = treasureTarget != null ? treasureTarget : mc.player.blockPosition().below();
        if ((now - claimStartMs) > 4500L) {
            clearCandidateState();
            probeStep = 0;
            return MiningMacroController.State.DIVAN_TREASURE_PROBE;
        }
        if (!MacroslopClient.getController().isActive() && (now - lastClickMs) >= 420L) {
            BlockPos nearChest = chestSolver.findNearby(mc, 4);
            BlockPos target = nearChest != null ? nearChest : claimPos;
            boolean lookingAtTarget = mc.hitResult instanceof BlockHitResult bhr
                    && bhr.getBlockPos().distSqr(target) <= 2.25;
            if (!lookingAtTarget) {
                MiningContext.aimAtPointNatural(mc, Vec3.atCenterOf(target), 0.16f);
            } else {
                lastClickMs = now;
                InputController.clickVanillaKey(mc.options.keyUse);
            }
        }
        return MiningMacroController.State.DIVAN_TREASURE_CLAIM;
    }

    private MiningMacroController.State tickWalking(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            PathWalker pathWalker,
            long now,
            double distToSolved,
            boolean outOfManaDetected,
            LongConsumer setWaitUntilMs,
            LongConsumer setSuppressTpCheckUntilMs
    ) {
        PathWalker.Status ws = pathWalker.tick(mc);
        if (treasureTarget == null) {
            pathWalker.stop(mc);
            return MiningMacroController.State.DIVAN_TREASURE_PROBE;
        }
        if (distToSolved <= 4.3 || ws == PathWalker.Status.ARRIVED) {
            pathWalker.stop(mc);
            claimStartMs = now;
            lastClickMs = 0L;
            MiningContext.aimAtPointNatural(mc, Vec3.atCenterOf(treasureTarget), Math.min(0.20f, cfg.rotateDurationSec));
            return MiningMacroController.State.DIVAN_TREASURE_CLAIM;
        }
        if (ws == PathWalker.Status.FAILED || ws == PathWalker.Status.IDLE) {
            pathWalker.stop(mc);
            if (!tryRoughTerrainAote(mc, cfg, treasureTarget, now, outOfManaDetected, setWaitUntilMs, setSuppressTpCheckUntilMs)) {
                clearCandidateState();
                return MiningMacroController.State.DIVAN_TREASURE_PROBE;
            }
        }
        return MiningMacroController.State.DIVAN_TREASURE_WALK;
    }

    private void updateTargetFromReading(Minecraft mc, long now) {
        if (lastDetectorDist <= 0.0 || (now - lastDetectorMs) >= 1200L) return;
        if (baseCoords != null) {
            updatePredictedFromBase(mc, lastDetectorDist);
            return;
        }
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        boolean shouldAdd = samples.isEmpty();
        if (!shouldAdd) {
            DetectorSample last = samples.get(samples.size() - 1);
            if (Math.hypot(px - last.x, pz - last.z) >= 1.6) shouldAdd = true;
        }
        if (shouldAdd) {
            samples.add(new DetectorSample(px, py, pz, lastDetectorDist));
            if (samples.size() > 6) samples.remove(0);
            if (samples.size() >= 3) {
                BlockPos solved = triangulateTreasure(samples);
                if (solved != null) treasureTarget = solved;
            }
        }
    }

    private void clearCandidateState() {
        samples.clear();
        predictedChests.clear();
        treasureTarget = null;
    }

    private int resolveDetectorSlot(Minecraft mc, com.macroslop.config.MiningConfig cfg) {
        if (cfg.divanDetectorSlot >= 0 && cfg.divanDetectorSlot <= 8) return cfg.divanDetectorSlot;
        for (int i = 0; i < 9; i++) {
            ItemStack st = mc.player.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            String name = ChatFormatting.stripFormatting(st.getHoverName().getString());
            if (name != null && name.toLowerCase(Locale.ROOT).contains("metal detector")) {
                return i;
            }
        }
        return -1;
    }

    private void findBaseCoordinates(Minecraft mc, long now) {
        if (mc.level == null || mc.player == null) return;
        if (baseCoords != null || (now - lastBaseScanMs) < 10_000L) return;
        lastBaseScanMs = now;
        BlockPos origin = mc.player.blockPosition();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        for (int dx = -50; dx < 50; dx++) {
            for (int dy = 30; dy >= -30; dy--) {
                for (int dz = -50; dz < 50; dz++) {
                    probe.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (mc.level.getBlockState(probe).is(Blocks.QUARTZ_STAIRS)) {
                        BlockPos above13 = probe.above(13);
                        if (mc.level.getBlockState(above13).is(Blocks.BARRIER)) {
                            BlockPos corner = above13.immutable();
                            boolean moved = true;
                            while (moved) {
                                moved = false;
                                if (mc.level.getBlockState(corner.east()).is(Blocks.BARRIER)) { corner = corner.east(); moved = true; }
                                if (mc.level.getBlockState(corner.above()).is(Blocks.BARRIER)) { corner = corner.above(); moved = true; }
                                if (mc.level.getBlockState(corner.south()).is(Blocks.BARRIER)) { corner = corner.south(); moved = true; }
                            }
                            baseCoords = corner;
                            return;
                        }
                    }
                }
            }
        }
    }

    private void updatePredictedFromBase(Minecraft mc, double detectorDist) {
        if (baseCoords == null || mc.player == null) return;
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();

        List<BlockPos> matches = new ArrayList<>();
        for (int[] off : DIVAN_CHEST_OFFSETS) {
            BlockPos cand = baseCoords.offset(-off[0], -off[1], -off[2]);
            if (cand.equals(ignorePos)) continue;
            double d = Math.sqrt(
                    (cand.getX() + 0.5 - px) * (cand.getX() + 0.5 - px)
                            + (cand.getY() - py) * (cand.getY() - py)
                            + (cand.getZ() + 0.5 - pz) * (cand.getZ() + 0.5 - pz));
            if (Math.abs(d - detectorDist) <= 0.35) {
                matches.add(cand);
            }
        }
        if (matches.isEmpty()) return;

        if (predictedChests.isEmpty()) {
            predictedChests.addAll(matches);
        } else {
            predictedChests.retainAll(matches);
            if (predictedChests.isEmpty()) {
                predictedChests.addAll(matches);
            }
        }
        if (predictedChests.size() == 1) {
            treasureTarget = predictedChests.get(0);
        } else if (!predictedChests.isEmpty()) {
            BlockPos closest = predictedChests.get(0);
            double bestD = mc.player.position().distanceToSqr(Vec3.atCenterOf(closest));
            for (BlockPos c : predictedChests) {
                double ds = mc.player.position().distanceToSqr(Vec3.atCenterOf(c));
                if (ds < bestD) { bestD = ds; closest = c; }
            }
            treasureTarget = closest;
        }
    }

    private boolean tryRoughTerrainAote(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            BlockPos target,
            long now,
            boolean outOfManaDetected,
            LongConsumer setWaitUntilMs,
            LongConsumer setSuppressTpCheckUntilMs
    ) {
        if ((now - lastAoteMs) < 950L || outOfManaDetected) return false;
        int aoteSlot = MiningContext.resolveAoteSlot(mc, cfg);
        if (aoteSlot < 0 || mc.gameMode == null) return false;

        double dyBoost = (target.getY() > mc.player.getY() + 1.5) ? 2.6 : 1.8;
        Vec3 aim = new Vec3(target.getX() + 0.5, target.getY() + dyBoost, target.getZ() + 0.5);
        MiningContext.aimAtPointNatural(mc, aim, Math.min(0.22f, cfg.rotateDurationSec));
        lastAoteMs = now;
        setSuppressTpCheckUntilMs.accept(now + 950L);
        setWaitUntilMs.accept(now + 240L);
        return true;
    }

    private static BlockPos triangulateTreasure(List<DetectorSample> samples) {
        if (samples.size() < 3) return null;
        DetectorSample ref = samples.get(samples.size() - 1);
        int cx = Mth.floor(ref.x);
        int cy = Mth.floor(ref.y);
        int cz = Mth.floor(ref.z);
        int r = Math.min(48, (int) Math.ceil(ref.dist) + 4);

        BlockPos best = null;
        double bestErr = Double.POSITIVE_INFINITY;
        for (int y = cy - 4; y <= cy + 4; y++) {
            for (int x = cx - r; x <= cx + r; x += 2) {
                for (int z = cz - r; z <= cz + r; z += 2) {
                    double err = trilaterationError(samples, x + 0.5, y + 0.5, z + 0.5);
                    if (err < bestErr) {
                        bestErr = err;
                        best = new BlockPos(x, y, z);
                    }
                }
            }
        }
        if (best == null) return null;
        BlockPos refined = best;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos cand = best.offset(dx, dy, dz);
                    double err = trilaterationError(samples, cand.getX() + 0.5, cand.getY() + 0.5, cand.getZ() + 0.5);
                    if (err < bestErr) {
                        bestErr = err;
                        refined = cand;
                    }
                }
            }
        }
        return bestErr < 3.5 ? refined : null;
    }

    private static double trilaterationError(List<DetectorSample> samples, double tx, double ty, double tz) {
        double sumSq = 0.0;
        for (DetectorSample s : samples) {
            double d = Math.sqrt((tx - s.x) * (tx - s.x) + (ty - s.y) * (ty - s.y) + (tz - s.z) * (tz - s.z));
            double diff = d - s.dist;
            sumSq += diff * diff;
        }
        return Math.sqrt(sumSq / samples.size());
    }
}
