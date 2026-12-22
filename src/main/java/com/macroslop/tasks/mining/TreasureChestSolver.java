package com.macroslop.tasks.mining;

import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.MiningMacroController;
import com.macroslop.PathWalker;
import com.macroslop.input.InputController;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Crystal Hollows Treasure Chest scanner, blocker clearer, variable-particle lockpicker,
 * and multi-chest FIFO chainer.
 */
public final class TreasureChestSolver {
    private BlockPos chestPos = null;
    private BlockPos blockingPos = null;
    private long startMs = 0L;
    private long lastProgressMs = 0L;
    private long lastClickMs = 0L;
    private long lastDoneMs = 0L;
    private long lastParticleAimMs = 0L;
    private int clicksSent = 0;
    private int chestsOpened = 0;
    private Vec3 lastAimedParticle = null;
    private final Map<BlockPos, Long> openedChests = new HashMap<>();

    // Volatile thread-boundary fields written by packet/chat threads, read by client tick
    private volatile Vec3 particlePos = null;
    private volatile long particleMs = 0L;
    private volatile int particlesSeen = 0;
    private volatile boolean unlockedByChat = false;

    public BlockPos getChestPos() { return chestPos; }
    public Vec3 getParticlePos() { return particlePos; }
    public long getParticleMs() { return particleMs; }
    public int getChestsOpened() { return chestsOpened; }
    public void resetStats() { chestsOpened = 0; }

    public void resetOnStart() {
        chestPos = null;
        blockingPos = null;
        particlePos = null;
        particleMs = 0L;
        particlesSeen = 0;
        unlockedByChat = false;
        lastDoneMs = 0L;
        lastAimedParticle = null;
        openedChests.clear();
    }

    public void resetOnStop() {
        chestPos = null;
        blockingPos = null;
    }

    public void onChatUnlocked() {
        unlockedByChat = true;
    }

    public void onParticle(Vec3 pos, long now) {
        BlockPos cp = chestPos;
        if (cp == null) return;
        if (pos.distanceTo(Vec3.atCenterOf(cp)) <= 0.95) {
            Vec3 prev = particlePos;
            if (prev == null || prev.distanceTo(pos) > 0.10) {
                particlesSeen++;
            }
            particlePos = pos;
            particleMs = now;
        }
    }

    public static boolean isTreasureChest(BlockState st) {
        return st.is(Blocks.CHEST) || st.is(Blocks.TRAPPED_CHEST);
    }

    public BlockPos findNearby(Minecraft mc, int radius) {
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestSq = Double.POSITIVE_INFINITY;
        for (int dy = -3; dy <= 3; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    double dSq = dx * dx + dy * dy + dz * dz;
                    if (dSq > radius * radius || dSq >= bestSq) continue;
                    probe.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (isTreasureChest(mc.level.getBlockState(probe))) {
                        BlockPos imm = probe.immutable();
                        if (!openedChests.containsKey(imm)) {
                            best = imm;
                            bestSq = dSq;
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * Scans for a nearby unopened chest; returns the next MiningMacroController.State
     * ({@code CHEST_WALKING}, {@code CHEST_CLEARING}, or {@code CHEST_SOLVING}), or null if none found.
     */
    public MiningMacroController.State tryAcquireChest(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, PathWalker walker,
            BiPredicate<BlockState, com.macroslop.config.MiningConfig> isPowderAllowed, long now) {
        if (!cfg.autoTreasureChest || chestPos != null || (now - lastDoneMs) < 250L) return null;
        openedChests.entrySet().removeIf(e -> now >= e.getValue());
        BlockPos nearby = findNearby(mc, cfg.powderChestScanRadius);
        if (nearby == null) return null;

        mc.options.keyAttack.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keyJump.setDown(false);
        lockChest(nearby);

        double dist = mc.player.position().distanceTo(Vec3.atCenterOf(nearby));
        if (dist <= 3.6) {
            return enterSolvingOrClear(mc, cfg, isPowderAllowed, now);
        } else if (walker.startTo(mc, nearby, 2)) {
            return MiningMacroController.State.CHEST_WALKING;
        }
        openedChests.put(nearby, now + 10_000L);
        chestPos = null;
        return null;
    }

    public MiningMacroController.State tickWalking(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, PathWalker walker,
            BiPredicate<BlockState, com.macroslop.config.MiningConfig> isPowderAllowed, long now) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyShift.setDown(false);
        PathWalker.Status ws = walker.tick(mc);
        double dist = chestPos != null ? mc.player.position().distanceTo(Vec3.atCenterOf(chestPos)) : 999.0;
        if (chestPos == null || !isTreasureChest(mc.level.getBlockState(chestPos))) {
            walker.stop(mc);
            chestPos = null;
            return null;
        }
        if (dist <= 3.5 || ws == PathWalker.Status.ARRIVED) {
            walker.stop(mc);
            return enterSolvingOrClear(mc, cfg, isPowderAllowed, now);
        }
        if (ws == PathWalker.Status.FAILED || ws == PathWalker.Status.IDLE) {
            walker.stop(mc);
            if (dist <= cfg.reach + 0.5) {
                return enterSolvingOrClear(mc, cfg, isPowderAllowed, now);
            }
            openedChests.put(chestPos, now + 12_000L);
            chestPos = null;
            return null;
        }
        return MiningMacroController.State.CHEST_WALKING;
    }

    public MiningMacroController.State tickClearing(Minecraft mc, com.macroslop.config.MiningConfig cfg, long now) {
        mc.options.keyUp.setDown(false);
        mc.options.keyShift.setDown(false);
        if (chestPos == null || !isTreasureChest(mc.level.getBlockState(chestPos))) {
            mc.options.keyAttack.setDown(false);
            blockingPos = null;
            chestPos = null;
            return null;
        }
        if (blockingPos == null || mc.level.getBlockState(blockingPos).isAir() || (now - startMs) > 2200L) {
            mc.options.keyAttack.setDown(false);
            blockingPos = null;
            startMs = now;
            lastProgressMs = now;
            MiningContext.aimAtPointNatural(mc, Vec3.atCenterOf(chestPos), Math.min(0.18f, cfg.rotateDurationSec));
            return MiningMacroController.State.CHEST_SOLVING;
        }
        if (!MacroslopClient.getController().isActive()) {
            mc.options.keyAttack.setDown(true);
        }
        return MiningMacroController.State.CHEST_CLEARING;
    }

    public MiningMacroController.State tickSolving(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, PathWalker walker,
            BiPredicate<BlockState, com.macroslop.config.MiningConfig> isPowderAllowed,
            Predicate<BlockPos> isCrosshairOnTarget, long now) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyShift.setDown(false);

        if (chestPos == null || !isTreasureChest(mc.level.getBlockState(chestPos)) || unlockedByChat) {
            return finishAndChain(mc, cfg, walker, isPowderAllowed, now);
        }

        long totalElapsed = now - startMs;
        if (totalElapsed > 12_000L || (particlesSeen == 0 && clicksSent >= 4 && (now - lastProgressMs) > 600L)) {
            openedChests.put(chestPos, now + 15_000L);
            clearActiveChest(now);
            return null;
        }

        Vec3 chestCenter = Vec3.atCenterOf(chestPos);
        Vec3 particle = particlePos;
        if (particle != null && (now - particleMs) < 1300L && particle.distanceTo(chestCenter) <= 0.95) {
            if ((lastAimedParticle == null || lastAimedParticle.distanceTo(particle) > 0.10) && (now - lastParticleAimMs) > 130L) {
                lastParticleAimMs = now;
                lastAimedParticle = particle;
                lastProgressMs = now;
                MiningContext.aimAtPointNatural(mc, particle, Math.min(0.14f, cfg.rotateDurationSec));
            }
            return MiningMacroController.State.CHEST_SOLVING;
        }

        long waitThreshold = particlesSeen == 0 ? cfg.powderParticleWaitMs : 950L;
        if (totalElapsed >= waitThreshold && (now - particleMs) >= waitThreshold) {
            if (!MacroslopClient.getController().isActive() && !isCrosshairOnTarget.test(chestPos)) {
                MiningContext.aimAtPointNatural(mc, chestCenter, Math.min(0.16f, cfg.rotateDurationSec));
                return MiningMacroController.State.CHEST_SOLVING;
            }
            if (!MacroslopClient.getController().isActive() && (now - lastClickMs) >= 450L) {
                if (mc.hitResult instanceof BlockHitResult bhr && bhr.getBlockPos().equals(chestPos)) {
                    lastClickMs = now;
                    clicksSent++;
                    lastProgressMs = now;
                    InputController.clickVanillaKey(mc.options.keyUse);
                } else {
                    MiningContext.aimAtPointNatural(mc, chestCenter, Math.min(0.16f, cfg.rotateDurationSec));
                }
            }
        }
        return MiningMacroController.State.CHEST_SOLVING;
    }

    private MiningMacroController.State enterSolvingOrClear(
            Minecraft mc, com.macroslop.config.MiningConfig cfg,
            BiPredicate<BlockState, com.macroslop.config.MiningConfig> isPowderAllowed, long now) {
        if (chestPos == null || !isTreasureChest(mc.level.getBlockState(chestPos))) {
            chestPos = null;
            return null;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 chestCenter = Vec3.atCenterOf(chestPos);
        BlockHitResult hit = mc.level.clip(new ClipContext(
                eye, chestCenter, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(chestPos)) {
            BlockPos blocker = hit.getBlockPos();
            if (isPowderAllowed.test(mc.level.getBlockState(blocker), cfg)
                    && eye.distanceTo(Vec3.atCenterOf(blocker)) <= cfg.reach) {
                blockingPos = blocker;
                startMs = now;
                MiningContext.aimAtPointNatural(mc, Vec3.atCenterOf(blocker), Math.min(0.18f, cfg.rotateDurationSec));
                return MiningMacroController.State.CHEST_CLEARING;
            }
        }
        startMs = now;
        lastProgressMs = now;
        MiningContext.aimAtPointNatural(mc, chestCenter, Math.min(0.20f, cfg.rotateDurationSec));
        return MiningMacroController.State.CHEST_SOLVING;
    }

    private MiningMacroController.State finishAndChain(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, PathWalker walker,
            BiPredicate<BlockState, com.macroslop.config.MiningConfig> isPowderAllowed, long now) {
        if (chestPos != null) {
            openedChests.put(chestPos, now + 30_000L);
            chestsOpened++;
        }
        clearActiveChest(now);

        if (cfg.mode == com.macroslop.config.MiningMode.POWDER_GRIND && cfg.autoTreasureChest) {
            BlockPos next = findNearby(mc, cfg.powderChestScanRadius);
            if (next != null) {
                lockChest(next);
                double dist = mc.player.position().distanceTo(Vec3.atCenterOf(next));
                if (dist <= 3.6) return enterSolvingOrClear(mc, cfg, isPowderAllowed, now);
                if (walker.startTo(mc, next, 2, true, MiningContext.resolveAoteSlot(mc, cfg))) {
                    return MiningMacroController.State.CHEST_WALKING;
                }
                openedChests.put(next, now + 10_000L);
                chestPos = null;
            }
        }
        return null;
    }

    private void lockChest(BlockPos pos) {
        chestPos = pos;
        blockingPos = null;
        particlePos = null;
        particleMs = 0L;
        particlesSeen = 0;
        unlockedByChat = false;
        lastAimedParticle = null;
        clicksSent = 0;
        lastClickMs = 0L;
    }

    private void clearActiveChest(long now) {
        chestPos = null;
        particlePos = null;
        unlockedByChat = false;
        lastAimedParticle = null;
        lastDoneMs = now;
    }
}
