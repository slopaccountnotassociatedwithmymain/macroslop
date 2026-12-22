package com.macroslop;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Farm-building Block ESP (strictly block-only, never players/entities).
 * Highlights:
 *  1. Dirt blocks that have at least 1 Farmland block within a 4-block horizontal radius.
 *  2. Flowing water blocks (specifically excluding water source blocks).
 */
public class FarmBlockEspController {
    private static final int MAX_BLOCKS_PER_TYPE = 2500;
    private static final int SCAN_INTERVAL_TICKS = 8;
    private static final int FARMLAND_CHECK_RADIUS = 4;

    private final List<BlockPos> dirtTargets = new ArrayList<>();
    private final List<BlockPos> flowingWaterTargets = new ArrayList<>();

    private int tickCounter = 0;
    private boolean forceRescan = true;
    private int lastScanX = Integer.MIN_VALUE;
    private int lastScanY = Integer.MIN_VALUE;
    private int lastScanZ = Integer.MIN_VALUE;

    public void requestImmediateScan() {
        forceRescan = true;
    }

    public void onClientTick(Minecraft mc, MacroslopConfig config) {
        if (config == null || !config.espEnabled || mc == null || mc.player == null || mc.level == null) {
            if (!dirtTargets.isEmpty()) dirtTargets.clear();
            if (!flowingWaterTargets.isEmpty()) flowingWaterTargets.clear();
            return;
        }

        BlockPos center = mc.player.blockPosition();
        int moved = Math.abs(center.getX() - lastScanX)
                + Math.abs(center.getY() - lastScanY)
                + Math.abs(center.getZ() - lastScanZ);

        int rx = Math.max(8, Math.min(48, config.espRadius));
        int dynamicInterval = Math.max(SCAN_INTERVAL_TICKS, rx / 2);

        tickCounter++;
        if (forceRescan || tickCounter >= dynamicInterval || moved >= 3) {
            forceRescan = false;
            tickCounter = 0;
            scan(mc.level, center, config);
        }
    }

    private void scan(ClientLevel level, BlockPos center, MacroslopConfig config) {
        dirtTargets.clear();
        flowingWaterTargets.clear();

        lastScanX = center.getX();
        lastScanY = center.getY();
        lastScanZ = center.getZ();

        boolean findDirt = config.espDirtNearFarmland;
        boolean findWater = config.espFlowingWater;
        if (!findDirt && !findWater) return;

        int rx = Math.max(8, Math.min(48, config.espRadius));
        int ry = Math.max(4, Math.min(10, rx / 2));

        int minX = center.getX() - rx;
        int maxX = center.getX() + rx;
        int minY = Math.max(level.getMinY(), center.getY() - ry);
        int maxY = Math.min(level.getMaxY() - 1, center.getY() + ry);
        int minZ = center.getZ() - rx;
        int maxZ = center.getZ() + rx;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Set<Long> farmlandSlice = findDirt ? new HashSet<>() : null;
        List<BlockPos> dirtSlice = findDirt ? new ArrayList<>() : null;

        for (int y = minY; y <= maxY; y++) {
            if (findDirt) {
                farmlandSlice.clear();
                dirtSlice.clear();
            }

            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;

                    if (findDirt && state.is(Blocks.FARMLAND)) {
                        farmlandSlice.add(packXZ(x, z));
                    } else if (findDirt && dirtTargets.size() + dirtSlice.size() < MAX_BLOCKS_PER_TYPE && state.is(Blocks.DIRT)) {
                        dirtSlice.add(pos.immutable());
                    } else if (findWater && flowingWaterTargets.size() < MAX_BLOCKS_PER_TYPE) {
                        FluidState fluid = state.getFluidState();
                        if (!fluid.isEmpty() && fluid.is(FluidTags.WATER) && !fluid.isSource()) {
                            flowingWaterTargets.add(pos.immutable());
                        }
                    }
                }
            }

            if (findDirt && !dirtSlice.isEmpty() && dirtTargets.size() < MAX_BLOCKS_PER_TYPE) {
                // Include farmland just outside the horizontal scan margin (within 4 blocks of edge dirt)
                for (int x = minX - FARMLAND_CHECK_RADIUS; x <= maxX + FARMLAND_CHECK_RADIUS; x++) {
                    for (int z = minZ - FARMLAND_CHECK_RADIUS; z <= maxZ + FARMLAND_CHECK_RADIUS; z++) {
                        if (x >= minX && x <= maxX && z >= minZ && z <= maxZ) continue;
                        pos.set(x, y, z);
                        if (level.getBlockState(pos).is(Blocks.FARMLAND)) {
                            farmlandSlice.add(packXZ(x, z));
                        }
                    }
                }
                if (!farmlandSlice.isEmpty()) {
                    for (BlockPos dp : dirtSlice) {
                        if (dirtTargets.size() >= MAX_BLOCKS_PER_TYPE) break;
                        if (hasFarmlandInSlice(farmlandSlice, dp.getX(), dp.getZ())) {
                            dirtTargets.add(dp);
                        }
                    }
                }
            }
        }
    }

    private static long packXZ(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static boolean hasFarmlandInSlice(Set<Long> farmlandSlice, int cx, int cz) {
        for (int dx = -FARMLAND_CHECK_RADIUS; dx <= FARMLAND_CHECK_RADIUS; dx++) {
            for (int dz = -FARMLAND_CHECK_RADIUS; dz <= FARMLAND_CHECK_RADIUS; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (farmlandSlice.contains(packXZ(cx + dx, cz + dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    public void emitGizmos(MacroslopConfig config) {
        if (config == null || !config.espEnabled) return;
        if (dirtTargets.isEmpty() && flowingWaterTargets.isEmpty()) return;

        boolean alwaysOnTop = config.espThroughWalls;

        if (config.espDirtNearFarmland && !dirtTargets.isEmpty()) {
            int stroke = ModernUi.withAlpha(config.espDirtColor, 240);
            int fill = ModernUi.withAlpha(config.espDirtColor, 62);
            GizmoStyle style = GizmoStyle.strokeAndFill(stroke, 2.0f, fill);
            for (BlockPos pos : dirtTargets) {
                GizmoProperties props = Gizmos.cuboid(pos, 0.002f, style);
                if (alwaysOnTop) props.setAlwaysOnTop();
            }
        }

        if (config.espFlowingWater && !flowingWaterTargets.isEmpty()) {
            int stroke = ModernUi.withAlpha(config.espWaterColor, 240);
            int fill = ModernUi.withAlpha(config.espWaterColor, 62);
            GizmoStyle style = GizmoStyle.strokeAndFill(stroke, 2.0f, fill);
            for (BlockPos pos : flowingWaterTargets) {
                GizmoProperties props = Gizmos.cuboid(pos, 0.002f, style);
                if (alwaysOnTop) props.setAlwaysOnTop();
            }
        }
    }
}
