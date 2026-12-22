package com.macroslop.nav;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shared world geometry, hazard, and player-capability predicates used across
 * {@code LocalPathfinder}, {@code PathWalker}, and {@code RouteValidator}.
 */
public final class WorldPredicates {
    private WorldPredicates() {}

    public static boolean isHazardBlock(BlockState st) {
        if (st == null) return false;
        return st.getFluidState().is(FluidTags.LAVA)
                || st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)
                || st.is(Blocks.MAGMA_BLOCK) || st.is(Blocks.CACTUS);
    }

    public static boolean hasNearbyHazard(ClientLevel level, BlockPos feet, boolean checkAbove) {
        if (level == null || feet == null) return false;
        if (isHazardBlock(level.getBlockState(feet))
                || isHazardBlock(level.getBlockState(feet.below()))
                || (checkAbove && isHazardBlock(level.getBlockState(feet.above())))) {
            return true;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                if (isHazardBlock(level.getBlockState(feet.offset(dx, 0, dz)))) return true;
            }
        }
        return false;
    }

    public static int computeSafeMaxJump(Minecraft mc) {
        if (mc == null || mc.player == null) return 1;
        MobEffectInstance jb = mc.player.getEffect(MobEffects.JUMP_BOOST);
        if (jb != null && jb.getAmplifier() >= 1) {
            return 2;
        }
        return 1;
    }
}
