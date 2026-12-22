package com.macroslop;

/**
 * Typed movement primitive for a single path edge. The walker executes these
 * deterministically instead of guessing jumps / AOTE from geometry.
 */
public enum PathMove {
    WALK,
    STEP_UP,
    JUMP,
    DROP,
    GAP_JUMP,
    AOTE,
    CLIMB
}
