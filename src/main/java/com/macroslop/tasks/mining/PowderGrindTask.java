package com.macroslop.tasks.mining;

import com.macroslop.HumanMotion;
import com.macroslop.MacroslopClient;
import com.macroslop.MacroslopConfig;
import com.macroslop.MiningMacroController;
import com.macroslop.PathWalker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/**
 * Crystal Hollows Gemstone Powder Grinding:
 * cardinal lane digging with SWEEPING / CIRCLE head arcs, wall-distance W-tapping,
 * 50-block Hardstone density scoring, head-Y Mining Spread focus, and hazard/barrier avoidance.
 */
public final class PowderGrindTask {
    private float headingYaw = 0.0f;
    private double arcPhase = 0.0;
    private double laneStartX = 0.0, laneStartZ = 0.0;
    private double lastProgressX = 0.0, lastProgressZ = 0.0;
    private long lastProgressMs = 0L;
    private int turnBias = 1;
    private long lastDensityScanMs = 0L;
    private int jumpTicks = 0;
    private int tapTick = 0;
    private BlockPos focusBlock = null;
    private double lastWallDistDebug = 0.0;
    private final double[] lastDensityCardinals = new double[4]; // S(0), W(90), N(180), E(-90)

    // Written by chat thread, read by client tick
    private volatile long magicalForceDetectedMs = 0L;

    public BlockPos getFocusBlock() { return focusBlock; }
    public double getLastWallDistDebug() { return lastWallDistDebug; }
    public double[] getLastDensityCardinals() { return lastDensityCardinals; }
    public float getHeadingYaw() { return headingYaw; }

    public void resetOnStart() {
        magicalForceDetectedMs = 0L;
        jumpTicks = 0;
        tapTick = 0;
        focusBlock = null;
    }

    public void onChatMessage(String lower) {
        if (lower.contains("magical force surrounding this area")
                || lower.contains("prevents you from breaking blocks")) {
            magicalForceDetectedMs = System.currentTimeMillis();
        }
    }

    public void initStart(Minecraft mc, com.macroslop.config.MiningConfig cfg) {
        headingYaw = cfg.powderSeekDenseWall
                ? pickDensestHeading(mc, cfg, mc.player.blockPosition(), snapToCardinalYaw(mc.player.getYRot()))
                : snapToCardinalYaw(mc.player.getYRot());
        arcPhase = 0.0;
        long now = System.currentTimeMillis();
        lastDensityScanMs = now;
        laneStartX = mc.player.getX();
        laneStartZ = mc.player.getZ();
        lastProgressX = mc.player.getX();
        lastProgressZ = mc.player.getZ();
        lastProgressMs = now;
        MacroslopClient.getController().startTo(
                headingYaw, cfg.powderTunnelPitch, true, true, cfg.rotateDurationSec);
    }

    public void resumeTurning(com.macroslop.config.MiningConfig cfg, long now, LongConsumer setWaitUntilMs) {
        setWaitUntilMs.accept(now + MiningContext.randomInt(90, 160));
        MacroslopClient.getController().startTo(
                headingYaw, cfg.powderTunnelPitch, true, true, Math.min(0.28f, cfg.rotateDurationSec));
    }

    public void applyRenderFrameAim(
            Minecraft mc,
            MacroslopConfig cfg,
            double dt,
            float jitter,
            double driftPhase,
            int driftSeed,
            float[] gcdCarry
    ) {
        com.macroslop.config.MiningConfig mcCfg = cfg != null ? cfg.mining : null;
        com.macroslop.config.PowderPattern pattern = mcCfg != null && mcCfg.powderPattern != null
                ? mcCfg.powderPattern : com.macroslop.config.PowderPattern.SWEEPING;
        float sweepWidth = mcCfg != null ? mcCfg.powderSweepWidthDeg : 28.0f;
        float sweepSpeed = mcCfg != null ? mcCfg.powderSweepSpeed : 1.6f;
        float circleHeight = mcCfg != null ? mcCfg.powderCircleHeightDeg : 12.0f;
        float basePitch = mcCfg != null ? mcCfg.powderTunnelPitch : 8.0f;
        float vertSway = mcCfg != null ? mcCfg.powderVerticalSwayDeg : 1.5f;

        float targetYaw;
        float targetPitch;
        BlockPos focus = focusBlock;
        if (focus != null && mc.level != null && !mc.level.getBlockState(focus).isAir()) {
            Vec3 eye = mc.player.getEyePosition();
            Vec3 aim = Vec3.atCenterOf(focus);
            double dx = aim.x - eye.x;
            double dy = aim.y - eye.y;
            double dz = aim.z - eye.z;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            targetPitch = Mth.clamp((float) (-Math.toDegrees(Math.atan2(dy, Math.max(1e-4, horiz)))), -85.0f, 65.0f);
        } else {
            arcPhase += dt * sweepSpeed * 1.4;
            float arcYaw = (float) (Math.sin(arcPhase) * sweepWidth);
            float microYaw = (float) (HumanMotion.fbm1D(driftPhase, driftSeed) * 0.7 * jitter);
            float humanVert = vertSway > 0.01f
                    ? (float) (HumanMotion.fbm1D(driftPhase * 0.72 + 13.7, driftSeed + 91) * vertSway)
                    : 0.0f;
            float patternPitch = (pattern == com.macroslop.config.PowderPattern.CIRCLE)
                    ? (float) (-Math.cos(arcPhase) * circleHeight)
                    : 0.0f;
            targetYaw = headingYaw + arcYaw + microYaw;
            targetPitch = Mth.clamp(basePitch + patternPitch + humanVert, -35.0f, 28.0f);
        }

        float yawDiff = Mth.wrapDegrees(targetYaw - mc.player.getYRot());
        float pitchDiff = targetPitch - mc.player.getXRot();
        float trackRate = Math.max(12.0f, 10.0f + sweepSpeed * 3.0f);
        float alpha = (float) (1.0 - Math.exp(-trackRate * dt));
        float newYaw = mc.player.getYRot() + yawDiff * alpha;
        float newPitch = Mth.clamp(mc.player.getXRot() + pitchDiff * alpha, -89.0f, 89.0f);
        HumanMotion.applyHumanRotation(mc.player, newYaw, newPitch, gcdCarry);
    }

    public MiningMacroController.State tickTurning(Minecraft mc, long now, long waitUntilMs) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyShift.setDown(false);
        if (!MacroslopClient.getController().isActive() && now >= waitUntilMs) {
            laneStartX = mc.player.getX();
            laneStartZ = mc.player.getZ();
            lastProgressX = mc.player.getX();
            lastProgressZ = mc.player.getZ();
            lastProgressMs = now;
            arcPhase = 0.0;
            return MiningMacroController.State.POWDER_WALKING;
        }
        return MiningMacroController.State.POWDER_TURNING;
    }

    public MiningMacroController.State tickGrind(
            Minecraft mc,
            com.macroslop.config.MiningConfig cfg,
            long now,
            MiningMacroController.State state,
            TreasureChestSolver chestSolver,
            PathWalker pathWalker,
            BooleanSupplier shouldFireAbility,
            Runnable beginAbilitySequence,
            LongConsumer setWaitUntilMs
    ) {
        if (jumpTicks > 0) {
            jumpTicks--;
            mc.options.keyJump.setDown(jumpTicks > 0);
        }

        MiningMacroController.State chestState = chestSolver.tryAcquireChest(
                mc, cfg, pathWalker, PowderGrindTask::isAllowedBlock, now);
        if (chestState != null) return chestState;

        if (shouldFireAbility.getAsBoolean()) {
            mc.options.keyUp.setDown(false);
            mc.options.keyShift.setDown(false);
            mc.options.keyJump.setDown(false);
            beginAbilitySequence.run();
            return null; // caller's beginAbilitySequence sets state
        }

        if (state != MiningMacroController.State.POWDER_WALKING) {
            lastProgressX = mc.player.getX();
            lastProgressZ = mc.player.getZ();
            lastProgressMs = now;
        }

        if (magicalForceDetectedMs > 0L && (now - magicalForceDetectedMs) < 1500L) {
            magicalForceDetectedMs = 0L;
            return beginSafeTurn(mc, cfg, now, setWaitUntilMs);
        }

        int[] step = yawToCardinalStep(headingYaw);
        BlockPos feet = mc.player.blockPosition();
        BlockPos frontFeet = new BlockPos(feet.getX() + step[0], feet.getY(), feet.getZ() + step[1]);
        BlockPos frontHead = frontFeet.above();
        BlockPos frontAbove = frontFeet.above(2);
        BlockState stFrontFeet = mc.level.getBlockState(frontFeet);
        BlockState stFrontHead = mc.level.getBlockState(frontHead);

        boolean feetSolid = !stFrontFeet.getCollisionShape(mc.level, frontFeet).isEmpty();
        boolean headSolid = !stFrontHead.getCollisionShape(mc.level, frontHead).isEmpty();

        if (headSolid && isAllowedBlock(stFrontHead, cfg)) {
            focusBlock = frontHead;
        } else if (feetSolid && isAllowedBlock(stFrontFeet, cfg)) {
            BlockPos headAttached = cfg.powderHeadYPriority
                    ? findAttachedHeadYAllowedBlock(mc, frontHead, cfg) : null;
            focusBlock = (headAttached != null) ? headAttached : frontFeet;
        } else {
            focusBlock = null;
        }

        if (feetSolid && !isAllowedBlock(stFrontFeet, cfg)
                && !headSolid
                && mc.level.getBlockState(frontAbove).getCollisionShape(mc.level, frontAbove).isEmpty()
                && !isUnbreakableBarrier(stFrontFeet)
                && mc.player.onGround() && jumpTicks == 0) {
            focusBlock = null;
            mc.options.keyAttack.setDown(false);
            mc.options.keyShift.setDown(false);
            mc.options.keyUp.setDown(true);
            if (!PathWalker.hasAutoStep(mc)) {
                mc.options.keyJump.setDown(true);
                jumpTicks = 4;
            }
            return MiningMacroController.State.POWDER_WALKING;
        }

        boolean hazardAhead = hasHazardAhead(mc, cfg, feet, step[0], step[1]);

        double wallDist = measureWallDistanceAhead(mc, feet, step[0], step[1]);
        lastWallDistDebug = wallDist;
        boolean holdBackForWall = wallDist <= (cfg.powderWallDist - 0.45);
        boolean tapForwardForWall = !holdBackForWall && wallDist <= (cfg.powderWallDist + 0.35);

        boolean pressW;
        if (holdBackForWall) {
            pressW = false;
        } else if (tapForwardForWall) {
            tapTick++;
            pressW = (tapTick % 5) < 2;
        } else {
            pressW = true;
        }

        double movedSinceCheck = Math.hypot(mc.player.getX() - lastProgressX, mc.player.getZ() - lastProgressZ);
        if (movedSinceCheck >= 0.40) {
            lastProgressX = mc.player.getX();
            lastProgressZ = mc.player.getZ();
            lastProgressMs = now;
        }
        long stuckLimit = (holdBackForWall || tapForwardForWall || focusBlock != null) ? 4500L : 3000L;
        boolean stuck = (now - lastProgressMs) > stuckLimit;

        double laneDist = Math.hypot(mc.player.getX() - laneStartX, mc.player.getZ() - laneStartZ);
        boolean laneDone = cfg.powderMaxLaneBlocks > 0 && laneDist >= cfg.powderMaxLaneBlocks;

        if (!hazardAhead && !stuck && !laneDone && focusBlock == null && (now - lastDensityScanMs) >= 1400L) {
            lastDensityScanMs = now;
            double curDensity = scoreDirection(mc, cfg, feet, step[0], step[1]);
            float bestYaw = pickDensestHeading(mc, cfg, feet, headingYaw);
            if (bestYaw != headingYaw) {
                int[] bestStep = yawToCardinalStep(bestYaw);
                double bestDensity = scoreDirection(mc, cfg, feet, bestStep[0], bestStep[1]);
                boolean shouldSwitch = cfg.powderSeekDenseWall
                        ? (bestDensity > 35.0 && curDensity < bestDensity * 0.42)
                        : (curDensity < 3.0 && bestDensity > 8.0);
                if (shouldSwitch) {
                    headingYaw = bestYaw;
                    setWaitUntilMs.accept(now + MiningContext.randomInt(90, 160));
                    MacroslopClient.getController().startTo(
                            headingYaw, cfg.powderTunnelPitch, true, true, Math.max(0.24f, cfg.rotateDurationSec));
                    return MiningMacroController.State.POWDER_TURNING;
                }
            }
        }

        if (hazardAhead || stuck || laneDone) {
            focusBlock = null;
            return beginSafeTurn(mc, cfg, now, setWaitUntilMs);
        }

        boolean allowAttack = true;
        if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            BlockPos hitPos = bhr.getBlockPos();
            BlockState aimed = mc.level.getBlockState(hitPos);
            if (hitPos.getY() < feet.getY()) {
                allowAttack = false;
            } else if (!aimed.isAir() && !isAllowedBlock(aimed, cfg)) {
                allowAttack = false;
            }
        }

        BlockPos frontDown1 = new BlockPos(feet.getX() + step[0], feet.getY() - 1, feet.getZ() + step[1]);
        BlockPos frontDown2 = new BlockPos(feet.getX() + step[0], feet.getY() - 2, feet.getZ() + step[1]);
        boolean safeOneBlockStepDown = mc.level.getBlockState(frontDown1).getCollisionShape(mc.level, frontDown1).isEmpty()
                && !mc.level.getBlockState(frontDown2).getCollisionShape(mc.level, frontDown2).isEmpty();

        boolean holdShift = cfg.powderSneakWhileMoving && jumpTicks == 0 && !safeOneBlockStepDown;

        double lateralOffset = (mc.player.getX() - laneStartX) * (-step[1])
                + (mc.player.getZ() - laneStartZ) * (step[0]);
        boolean strafeLeft = pressW && lateralOffset > 0.55;
        boolean strafeRight = pressW && lateralOffset < -0.55;

        mc.options.keyUp.setDown(pressW);
        mc.options.keyLeft.setDown(strafeLeft);
        mc.options.keyRight.setDown(strafeRight);
        mc.options.keyAttack.setDown(allowAttack);
        mc.options.keyShift.setDown(holdShift);
        return MiningMacroController.State.POWDER_WALKING;
    }

    private MiningMacroController.State beginSafeTurn(
            Minecraft mc, com.macroslop.config.MiningConfig cfg, long now, LongConsumer setWaitUntilMs) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyUp.setDown(false);
        mc.options.keyShift.setDown(false);

        BlockPos feet = mc.player.blockPosition();
        float firstSide = Mth.wrapDegrees(headingYaw + 90.0f * turnBias);
        float secondSide = Mth.wrapDegrees(headingYaw - 90.0f * turnBias);
        float reverse = Mth.wrapDegrees(headingYaw + 180.0f);
        float[] candidates = {firstSide, secondSide, reverse};

        float chosen = reverse;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (float candYaw : candidates) {
            int[] step = yawToCardinalStep(candYaw);
            if (hasHazardAhead(mc, cfg, feet, step[0], step[1])) continue;
            double score = scoreDirection(mc, cfg, feet, step[0], step[1]);
            if (score > bestScore) {
                bestScore = score;
                chosen = candYaw;
            }
        }
        turnBias = -turnBias;
        headingYaw = snapToCardinalYaw(chosen);
        lastDensityScanMs = now;
        setWaitUntilMs.accept(now + MiningContext.randomInt(100, 190));
        MacroslopClient.getController().startTo(
                headingYaw, cfg.powderTunnelPitch, true, true, Math.max(0.24f, cfg.rotateDurationSec));
        return MiningMacroController.State.POWDER_TURNING;
    }

    private BlockPos findAttachedHeadYAllowedBlock(Minecraft mc, BlockPos frontHead, com.macroslop.config.MiningConfig cfg) {
        if (mc.level == null) return null;
        BlockPos best = null;
        int bestNeighbors = -1;
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                BlockPos cand = frontHead.offset(ox, 0, oz);
                BlockState st = mc.level.getBlockState(cand);
                if (st.getCollisionShape(mc.level, cand).isEmpty() || !isAllowedBlock(st, cfg)) continue;
                int n = 0;
                if (isAllowedBlock(mc.level.getBlockState(cand.north()), cfg)) n++;
                if (isAllowedBlock(mc.level.getBlockState(cand.south()), cfg)) n++;
                if (isAllowedBlock(mc.level.getBlockState(cand.east()), cfg)) n++;
                if (isAllowedBlock(mc.level.getBlockState(cand.west()), cfg)) n++;
                if (isAllowedBlock(mc.level.getBlockState(cand.below()), cfg)) n++;
                if (n > bestNeighbors) {
                    bestNeighbors = n;
                    best = cand;
                }
            }
        }
        return best;
    }

    private double measureWallDistanceAhead(Minecraft mc, BlockPos feet, int dx, int dz) {
        if (mc.level == null) return 6.0;
        double px = mc.player.getX();
        double pz = mc.player.getZ();
        for (int dist = 1; dist <= 5; dist++) {
            int bx = feet.getX() + dx * dist;
            int bz = feet.getZ() + dz * dist;
            BlockPos pFeet = new BlockPos(bx, feet.getY(), bz);
            BlockPos pHead = new BlockPos(bx, feet.getY() + 1, bz);
            boolean hit = !mc.level.getBlockState(pFeet).getCollisionShape(mc.level, pFeet).isEmpty()
                    || !mc.level.getBlockState(pHead).getCollisionShape(mc.level, pHead).isEmpty();
            if (hit) {
                return Math.hypot((bx + 0.5) - px, (bz + 0.5) - pz);
            }
        }
        return 6.0;
    }

    private boolean hasHazardAhead(Minecraft mc, com.macroslop.config.MiningConfig cfg, BlockPos feet, int dx, int dz) {
        if (mc.level == null) return false;
        for (int dist = 1; dist <= 3; dist++) {
            int bx = feet.getX() + dx * dist;
            int bz = feet.getZ() + dz * dist;

            if (cfg.powderAvoidLava) {
                for (int dy = -1; dy <= 2; dy++) {
                    BlockPos p = new BlockPos(bx, feet.getY() + dy, bz);
                    BlockState st = mc.level.getBlockState(p);
                    if (st.is(Blocks.LAVA) || st.is(Blocks.WATER) || !st.getFluidState().isEmpty()) {
                        return true;
                    }
                }
            }

            if (cfg.powderAvoidDrops && dist <= 2) {
                BlockPos p1 = new BlockPos(bx, feet.getY() - 1, bz);
                BlockPos p2 = new BlockPos(bx, feet.getY() - 2, bz);
                if (mc.level.getBlockState(p1).getCollisionShape(mc.level, p1).isEmpty()
                        && mc.level.getBlockState(p2).getCollisionShape(mc.level, p2).isEmpty()) {
                    return true;
                }
            }

            if (dist <= 2) {
                BlockPos pFeet = new BlockPos(bx, feet.getY(), bz);
                BlockPos pHead = new BlockPos(bx, feet.getY() + 1, bz);
                BlockState stFeet = mc.level.getBlockState(pFeet);
                BlockState stHead = mc.level.getBlockState(pHead);
                if (isUnbreakableBarrier(stFeet) || isUnbreakableBarrier(stHead)) return true;
                boolean headSolid = !stHead.getCollisionShape(mc.level, pHead).isEmpty();
                boolean feetSolid = !stFeet.getCollisionShape(mc.level, pFeet).isEmpty();
                if (headSolid && !isAllowedBlock(stHead, cfg)) return true;
                if (feetSolid && !isAllowedBlock(stFeet, cfg)) {
                    BlockPos pAbove = new BlockPos(bx, feet.getY() + 2, bz);
                    boolean canJumpOver = !headSolid
                            && mc.level.getBlockState(pAbove).getCollisionShape(mc.level, pAbove).isEmpty();
                    if (!canJumpOver) return true;
                }
            }
        }
        return false;
    }

    private float pickDensestHeading(Minecraft mc, com.macroslop.config.MiningConfig cfg, BlockPos feet, float currentYaw) {
        float[] cardinals = {0.0f, 90.0f, 180.0f, -90.0f};
        float bestYaw = currentYaw;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < cardinals.length; i++) {
            float cand = cardinals[i];
            int[] step = yawToCardinalStep(cand);
            if (hasHazardAhead(mc, cfg, feet, step[0], step[1])) {
                lastDensityCardinals[i] = -1.0;
                continue;
            }
            double score = scoreDirection(mc, cfg, feet, step[0], step[1]);
            lastDensityCardinals[i] = score;
            if (cand == currentYaw) score *= 1.12;
            if (score > bestScore) {
                bestScore = score;
                bestYaw = cand;
            }
        }
        return bestYaw;
    }

    private double scoreDirection(Minecraft mc, com.macroslop.config.MiningConfig cfg, BlockPos feet, int dx, int dz) {
        if (mc.level == null) return 0.0;
        int maxDist = Math.max(15, Math.min(64, cfg.powderDensityRadius));
        int px = -dz;
        int pz = dx;
        double score = 0.0;

        for (int dist = 1; dist <= maxDist; dist++) {
            int cx = feet.getX() + dx * dist;
            int cz = feet.getZ() + dz * dist;

            BlockPos centerFeet = new BlockPos(cx, feet.getY(), cz);
            BlockPos centerHead = new BlockPos(cx, feet.getY() + 1, cz);
            BlockState stCF = mc.level.getBlockState(centerFeet);
            BlockState stCH = mc.level.getBlockState(centerHead);
            if (isUnbreakableBarrier(stCF) || isUnbreakableBarrier(stCH)) break;
            if (cfg.powderAvoidLava && (!stCF.getFluidState().isEmpty() || !stCH.getFluidState().isEmpty())) break;
            if (cfg.powderAvoidDrops) {
                BlockPos f1 = new BlockPos(cx, feet.getY() - 1, cz);
                BlockPos f2 = new BlockPos(cx, feet.getY() - 2, cz);
                if (mc.level.getBlockState(f1).getCollisionShape(mc.level, f1).isEmpty()
                        && mc.level.getBlockState(f2).getCollisionShape(mc.level, f2).isEmpty()) {
                    break;
                }
            }

            double weight = 1.0 / (1.0 + dist * 0.045);
            for (int side = -1; side <= 1; side++) {
                int bx = cx + px * side;
                int bz = cz + pz * side;
                for (int dy = 0; dy <= 2; dy++) {
                    BlockState st = mc.level.getBlockState(new BlockPos(bx, feet.getY() + dy, bz));
                    if (isAllowedBlock(st, cfg)) {
                        score += 3.0 * weight;
                    } else if (isGemstoneBlock(st) || isMithrilBlock(st)) {
                        score -= 4.5 * weight;
                    }
                }
            }
        }
        return score;
    }

    public static float snapToCardinalYaw(float yaw) {
        float w = Mth.wrapDegrees(yaw);
        if (w >= -45.0f && w < 45.0f) return 0.0f;
        if (w >= 45.0f && w < 135.0f) return 90.0f;
        if (w >= -135.0f && w < -45.0f) return -90.0f;
        return 180.0f;
    }

    public static int[] yawToCardinalStep(float yaw) {
        float w = snapToCardinalYaw(yaw);
        if (w == 0.0f) return new int[]{0, 1};
        if (w == 90.0f) return new int[]{-1, 0};
        if (w == -90.0f) return new int[]{1, 0};
        return new int[]{0, -1};
    }

    public static boolean isAllowedBlock(BlockState st, com.macroslop.config.MiningConfig cfg) {
        if (st == null || st.isAir() || TreasureChestSolver.isTreasureChest(st) || isUnbreakableBarrier(st)) {
            return false;
        }
        if (cfg.powderMineHardstone && isHardstone(st)) return true;
        if (cfg.powderMineStoneOres && isStoneOre(st)) return true;
        if (cfg.powderMineMithril && isMithrilBlock(st)) return true;
        if (cfg.powderMineGemstones && isGemstoneBlock(st)) return true;
        return false;
    }

    public static boolean isGemstoneBlock(BlockState st) {
        if (st == null || st.isAir()) return false;
        Block b = st.getBlock();
        return b instanceof net.minecraft.world.level.block.StainedGlassBlock
                || b instanceof net.minecraft.world.level.block.StainedGlassPaneBlock
                || st.is(Blocks.GLASS)
                || st.is(Blocks.GLASS_PANE);
    }

    public static boolean isMithrilBlock(BlockState st) {
        if (st == null || st.isAir()) return false;
        return st.is(Blocks.PRISMARINE)
                || st.is(Blocks.PRISMARINE_BRICKS)
                || st.is(Blocks.DARK_PRISMARINE)
                || st.is(Blocks.WOOL.lightBlue())
                || st.is(Blocks.WOOL.gray())
                || st.is(Blocks.DYED_TERRACOTTA.cyan())
                || st.is(Blocks.POLISHED_DIORITE);
    }

    public static boolean isStoneOre(BlockState st) {
        if (st == null || st.isAir()) return false;
        return st.is(Blocks.COAL_ORE) || st.is(Blocks.DEEPSLATE_COAL_ORE)
                || st.is(Blocks.IRON_ORE) || st.is(Blocks.DEEPSLATE_IRON_ORE)
                || st.is(Blocks.GOLD_ORE) || st.is(Blocks.DEEPSLATE_GOLD_ORE)
                || st.is(Blocks.REDSTONE_ORE) || st.is(Blocks.DEEPSLATE_REDSTONE_ORE)
                || st.is(Blocks.LAPIS_ORE) || st.is(Blocks.DEEPSLATE_LAPIS_ORE)
                || st.is(Blocks.EMERALD_ORE) || st.is(Blocks.DEEPSLATE_EMERALD_ORE)
                || st.is(Blocks.DIAMOND_ORE) || st.is(Blocks.DEEPSLATE_DIAMOND_ORE)
                || st.is(Blocks.COPPER_ORE) || st.is(Blocks.DEEPSLATE_COPPER_ORE)
                || st.is(Blocks.NETHER_QUARTZ_ORE);
    }

    public static boolean isHardstone(BlockState st) {
        if (st == null || st.isAir()) return false;
        if (isGemstoneBlock(st) || TreasureChestSolver.isTreasureChest(st) || isUnbreakableBarrier(st)) return false;
        return st.is(Blocks.STONE)
                || st.is(Blocks.INFESTED_STONE)
                || st.is(Blocks.COBBLESTONE)
                || st.is(Blocks.MOSSY_COBBLESTONE)
                || st.is(Blocks.ANDESITE)
                || st.is(Blocks.DIORITE)
                || st.is(Blocks.GRANITE)
                || st.is(Blocks.DEEPSLATE)
                || st.is(Blocks.COBBLED_DEEPSLATE)
                || st.is(Blocks.CLAY);
    }

    public static boolean isUnbreakableBarrier(BlockState st) {
        if (st.isAir()) return false;
        return st.is(Blocks.BEDROCK)
                || st.is(Blocks.BARRIER)
                || st.is(Blocks.OBSIDIAN)
                || st.is(Blocks.CRYING_OBSIDIAN)
                || st.is(Blocks.END_PORTAL_FRAME)
                || st.is(Blocks.REINFORCED_DEEPSLATE);
    }
}
