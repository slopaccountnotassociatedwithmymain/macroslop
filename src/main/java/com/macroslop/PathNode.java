package com.macroslop;

import net.minecraft.core.BlockPos;

/**
 * One node in a typed path. {@code move} describes the edge that ARRIVES at this node.
 * {@code cost} is the cumulative path cost at this node (debug / telemetry only).
 */
public record PathNode(BlockPos pos, PathMove move, double cost) {}
