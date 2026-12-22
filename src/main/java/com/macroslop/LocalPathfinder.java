package com.macroslop;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Lightweight, fast local A* pathfinder for Minecraft caves & Dwarven Mines.
 *
 * Baritone-inspired upgrades:
 * - Typed movement edges (WALK / STEP_UP / JUMP / DROP / GAP_JUMP / AOTE / CLIMB) so the walker
 *   never has to guess jumps or teleports from geometry.
 * - Direction-aware search state with turn + recent-trail penalties: the planner resists
 *   immediate reversals and the classic left/right oscillation.
 * - Incremental/time-sliced Search API for the client thread (2-4 ms slices per tick).
 * - Hazard-aware costs: lava/fire adjacency, narrow platforms, water, deep falls, and jump-arc
 *   clearance checks for gap jumps.
 * - Flat string-pulling only crosses WALK edges, so step/drop/teleport nodes are never smoothed away.
 */
public final class LocalPathfinder {
    // Direction-aware states multiply the search space by ~8, so the raw expansion cap is higher.
    // Time-slicing (see Search.step) keeps each tick's slice small regardless of this cap.
    private static final int MAX_EXPANSIONS = 2400;
    private static final int ROUGH_MAX_EXPANSIONS = 6400;
    private static final int[][] CARDINALS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] DIAGONALS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int[][] ALL_DIRECTIONS = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };
    // Normalized direction vectors, indexed the same as CARDINALS then DIAGONALS.
    private static final double[] DIR_X = new double[8];
    private static final double[] DIR_Z = new double[8];

    static {
        for (int i = 0; i < 8; i++) {
            double len = Math.hypot(ALL_DIRECTIONS[i][0], ALL_DIRECTIONS[i][1]);
            DIR_X[i] = ALL_DIRECTIONS[i][0] / len;
            DIR_Z[i] = ALL_DIRECTIONS[i][1] / len;
        }
    }

    private LocalPathfinder() {}

    // ---------------------------------------------------------------------
    // Public planning API
    // ---------------------------------------------------------------------

    public static List<BlockPos> findPath(ClientLevel level, BlockPos start, BlockPos goal,
                                          int maxJumpHeight, int arrivalRadiusBlocks) {
        return findPath(level, start, goal, maxJumpHeight, arrivalRadiusBlocks, false, false, false);
    }

    public static List<BlockPos> findPath(ClientLevel level, BlockPos start, BlockPos goal,
                                          int maxJumpHeight, int arrivalRadiusBlocks, boolean roughTerrain) {
        return findPath(level, start, goal, maxJumpHeight, arrivalRadiusBlocks, roughTerrain, false, false);
    }

    public static List<BlockPos> findPath(ClientLevel level, BlockPos start, BlockPos goal,
                                          int maxJumpHeight, int arrivalRadiusBlocks,
                                          boolean roughTerrain, boolean autoStep, boolean allowAote) {
        return plan(level, start, goal, maxJumpHeight, arrivalRadiusBlocks, roughTerrain, autoStep, allowAote)
                .positions();
    }

    public static PathPlan plan(ClientLevel level, BlockPos start, BlockPos goal,
                                int maxJumpHeight, int arrivalRadiusBlocks,
                                boolean roughTerrain, boolean autoStep, boolean allowAote) {
        return plan(level, start, goal, maxJumpHeight, arrivalRadiusBlocks, roughTerrain, autoStep, allowAote,
                Collections.emptySet());
    }

    public static PathPlan plan(ClientLevel level, BlockPos start, BlockPos goal,
                                int maxJumpHeight, int arrivalRadiusBlocks,
                                boolean roughTerrain, boolean autoStep, boolean allowAote,
                                Set<BlockPos> recentTrail) {
        Search search = search(level, start, goal, maxJumpHeight, arrivalRadiusBlocks,
                roughTerrain, autoStep, allowAote, recentTrail);
        PathPlan result;
        do {
            result = search.step(0L, 0);
        } while (result == null);
        return result;
    }

    public static Search search(ClientLevel level, BlockPos start, BlockPos goal,
                                int maxJumpHeight, int arrivalRadiusBlocks,
                                boolean roughTerrain, boolean autoStep, boolean allowAote,
                                Set<BlockPos> recentTrail) {
        return search(level, start, goal, maxJumpHeight, arrivalRadiusBlocks,
                roughTerrain, autoStep, allowAote, recentTrail, Collections.emptySet());
    }

    public static Search search(ClientLevel level, BlockPos start, BlockPos goal,
                                int maxJumpHeight, int arrivalRadiusBlocks,
                                boolean roughTerrain, boolean autoStep, boolean allowAote,
                                Set<BlockPos> recentTrail, Set<Long> failedEdges) {
        return new Search(level, start, goal, maxJumpHeight, arrivalRadiusBlocks,
                roughTerrain, autoStep, allowAote, recentTrail, failedEdges);
    }

    /**
     * Key identifying a directed edge between two path nodes for the failed-edge blacklist.
     */
    public static long edgeKey(BlockPos from, BlockPos to) {
        return from.asLong() * 0x9E3779B97F4A7C15L ^ Long.rotateLeft(to.asLong(), 17);
    }

    /**
     * Incremental A* search. Call {@link #step(long, int)} from the client tick with a small
     * time/expansion budget; it returns null while still running.
     */
    public static final class Search {
        private final ClientLevel level;
        private final BlockPos goal;
        private final int maxJump;
        private final int maxDrop;
        private final int maxExp;
        private final int yTol;
        private final boolean roughTerrain;
        private final boolean autoStep;
        private final boolean allowAote;
        private final Set<BlockPos> recentTrail;
        private final Set<Long> failedEdges;
        private final BlockPos normStart;
        private final double startDistSq;
        private final double arrSq;

        private final Map<State, Double> gScore = new HashMap<>();
        private final Map<State, State> cameFrom = new HashMap<>();
        private final Map<State, PathMove> edgeType = new HashMap<>();
        private final PriorityQueue<OpenNode> open = new PriorityQueue<>(Comparator.comparingDouble(OpenNode::f));
        // Per-search caches: the same blocks are probed from many directions / neighbours.
        private final Map<BlockPos, Boolean> standableCache = new HashMap<>();
        private final Map<BlockPos, Boolean> passableFeetCache = new HashMap<>();
        private final Map<BlockPos, Boolean> passableHeadCache = new HashMap<>();
        private final Map<BlockPos, Boolean> floorCache = new HashMap<>();
        private final Map<BlockPos, Boolean> climbableCache = new HashMap<>();
        private final Map<BlockPos, Double> hazardCache = new HashMap<>();

        private int expansions = 0;
        private boolean done = false;
        private PathPlan result;
        private BlockPos bestVisited;
        private double bestDistSq;
        private State bestState;

        private Search(ClientLevel level, BlockPos start, BlockPos goal, int maxJumpHeight,
                       int arrivalRadiusBlocks, boolean roughTerrain, boolean autoStep,
                       boolean allowAote, Set<BlockPos> recentTrail, Set<Long> failedEdges) {
            this.level = level;
            this.goal = goal;
            this.maxJump = Math.max(1, Math.min(2, maxJumpHeight));
            this.maxDrop = roughTerrain ? 9 : 3;
            this.maxExp = roughTerrain ? ROUGH_MAX_EXPANSIONS : MAX_EXPANSIONS;
            this.yTol = roughTerrain ? 4 : 2;
            this.roughTerrain = roughTerrain;
            this.autoStep = autoStep;
            this.allowAote = allowAote;
            this.recentTrail = recentTrail == null ? Collections.emptySet() : new HashSet<>(recentTrail);
            this.failedEdges = failedEdges == null ? Collections.emptySet() : new HashSet<>(failedEdges);
            this.arrSq = arrivalRadiusBlocks * arrivalRadiusBlocks;

            BlockPos snapped = snapToStandable(level, start);
            this.normStart = snapped != null ? snapped : start;
            this.startDistSq = normStart.distSqr(goal);
            this.bestVisited = normStart;
            this.bestDistSq = startDistSq;
            this.bestState = new State(normStart, -1);

            gScore.put(bestState, 0.0);
            open.add(new OpenNode(bestState, heuristic(normStart, goal), 0.0));
        }

        public PathPlan result() {
            return result;
        }

        /**
         * Runs one bounded slice. Returns a finished plan, or null if more ticks are needed.
         * {@code budgetNanos <= 0} or {@code maxExpansionsThisStep <= 0} means "no limit".
         */
        public PathPlan step(long budgetNanos, int maxExpansionsThisStep) {
            if (done) return result;
            long startNs = System.nanoTime();
            int processed = 0;

            while (!open.isEmpty() && expansions < maxExp) {
                if (maxExpansionsThisStep > 0 && processed >= maxExpansionsThisStep) break;
                if (budgetNanos > 0 && (processed & 7) == 0
                        && System.nanoTime() - startNs >= budgetNanos) break;

                OpenNode cur = open.poll();
                Double knownG = gScore.get(cur.state);
                if (knownG == null || cur.g > knownG + 1e-6) continue;
                expansions++;
                processed++;

                double dSq = cur.state.pos.distSqr(goal);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    bestVisited = cur.state.pos;
                    bestState = cur.state;
                }
                if (dSq <= arrSq && Math.abs(cur.state.pos.getY() - goal.getY()) <= yTol) {
                    result = buildPlan(cur.state, true);
                    done = true;
                    return result;
                }

                expand(cur.state, cur.g);
            }

            if (open.isEmpty() || expansions >= maxExp) {
                if (!bestVisited.equals(normStart) && bestDistSq < startDistSq - 0.01) {
                    result = buildPlan(bestState, false);
                } else {
                    result = PathPlan.empty();
                }
                done = true;
                return result;
            }
            return null;
        }

        private void expand(State state, double curG) {
            BlockPos pos = state.pos();
            int cy = pos.getY();

            // 1. Cardinal moves: flat, step/jump up, drop down, and rough-terrain gap jumps.
            for (int i = 0; i < CARDINALS.length; i++) {
                int nx = pos.getX() + CARDINALS[i][0];
                int nz = pos.getZ() + CARDINALS[i][1];
                BlockPos flat = new BlockPos(nx, cy, nz);

                if (cachedStandable(flat)) {
                    relax(state, flat, i, PathMove.WALK, 1.0);
                } else {
                    // Ascend 1..maxJump (Auto-Step Talisman makes 1-block steps nearly free).
                    for (int up = 1; up <= maxJump; up++) {
                        BlockPos upPos = new BlockPos(nx, cy + up, nz);
                        boolean headroomOk = (up == 1 && autoStep)
                                ? cachedHeadroom(pos, 2)
                                : cachedHeadroom(pos, up + 1);
                        if (headroomOk && cachedStandable(upPos)) {
                            double cost = (up == 1) ? (autoStep ? 1.08 : 1.45) : 2.35;
                            relax(state, upPos, i, up == 1 ? PathMove.STEP_UP : PathMove.JUMP, cost);
                            break;
                        }
                    }

                    // Descend 1..maxDrop (handles deep Mines of Divan craters).
                    if (cachedBodyClear(flat)) {
                        for (int down = 1; down <= maxDrop; down++) {
                            BlockPos downPos = new BlockPos(nx, cy - down, nz);
                            if (cachedStandable(downPos)) {
                                relax(state, downPos, i, PathMove.DROP,
                                        1.2 + down * 0.28 + fallPenalty(down));
                                break;
                            }
                            if (!cachedBodyClear(downPos)) break;
                        }
                    }

                    // Rough-terrain gap jumps, validated against a real jump arc.
                    if (roughTerrain && cachedHeadroom(pos, 2)
                            && cachedBodyClear(flat)) {
                        for (int gap = 2; gap <= 3; gap++) {
                            BlockPos land = new BlockPos(pos.getX() + CARDINALS[i][0] * gap, cy,
                                    pos.getZ() + CARDINALS[i][1] * gap);
                            if (cachedStandable(land) && isJumpArcClear(pos, land)) {
                                relax(state, land, i, PathMove.GAP_JUMP, gap * 1.45);
                                break;
                            } else if (cachedStandable(land.above())
                                    && cachedHeadroom(pos, 3)
                                    && isJumpArcClear(pos, land.above())) {
                                relax(state, land.above(), i, PathMove.GAP_JUMP, gap * 1.65);
                                break;
                            } else if (!cachedBodyClear(land)) {
                                break;
                            }
                        }
                    }
                }
            }

            // 1b. First-class AOTE/AOTV hops only when truly needed (climbing out of deep pits / crossing chasms).
            if (roughTerrain && allowAote && pos.getY() < goal.getY() - 2) {
                for (int i = 0; i < ALL_DIRECTIONS.length; i++) {
                    for (int dist = 5; dist <= 7; dist++) {
                        int tx = pos.getX() + ALL_DIRECTIONS[i][0] * dist;
                        int tz = pos.getZ() + ALL_DIRECTIONS[i][1] * dist;
                        int[] yOffsets = {2, 4, 6};
                        for (int dy : yOffsets) {
                            // Real AOTE range is ~8 blocks in 3D; stay safely inside it.
                            double hopDist = Math.sqrt(dist * dist + dy * dy);
                            if (hopDist > 7.2) continue;
                            BlockPos land = new BlockPos(tx, pos.getY() + dy, tz);
                            if (cachedStandable(land) && hasClearLine(pos.above(), land.above())) {
                                double hopCost = 18.0 + hopDist * 0.4;
                                relax(state, land, i, PathMove.AOTE, hopCost);
                                break;
                            }
                        }
                    }
                }
            }

            // 2. Diagonal moves (both adjacent cardinal corners must be passable so the player doesn't snag).
            for (int i = 0; i < DIAGONALS.length; i++) {
                int dirIndex = 4 + i;
                int nx = pos.getX() + DIAGONALS[i][0];
                int nz = pos.getZ() + DIAGONALS[i][1];
                BlockPos diag = new BlockPos(nx, cy, nz);
                BlockPos cornerA = new BlockPos(pos.getX() + DIAGONALS[i][0], cy, pos.getZ());
                BlockPos cornerB = new BlockPos(pos.getX(), cy, pos.getZ() + DIAGONALS[i][1]);
                boolean cornersClear = cachedBodyClear(cornerA) && cachedBodyClear(cornerB);
                if (!cornersClear) continue;

                if (cachedStandable(diag)) {
                    relax(state, diag, dirIndex, PathMove.WALK, 1.414);
                    continue;
                }

                // Diagonal step-up / jump.
                for (int up = 1; up <= maxJump; up++) {
                    BlockPos upPos = new BlockPos(nx, cy + up, nz);
                    boolean headroomOk = (up == 1 && autoStep)
                            ? cachedHeadroom(pos, 2)
                            : cachedHeadroom(pos, up + 1);
                    headroomOk = headroomOk && cachedPassableHead(cornerA.above())
                            && cachedPassableHead(cornerB.above());
                    if (headroomOk && cachedStandable(upPos)) {
                        double cost = (up == 1) ? (autoStep ? 1.62 : 2.05) : 2.75;
                        relax(state, upPos, dirIndex, up == 1 ? PathMove.STEP_UP : PathMove.JUMP, cost);
                        break;
                    }
                }

                // Diagonal step-down.
                if (cachedBodyClear(diag)) {
                    for (int down = 1; down <= maxDrop; down++) {
                        BlockPos downPos = new BlockPos(nx, cy - down, nz);
                        if (cachedStandable(downPos)) {
                            relax(state, downPos, dirIndex, PathMove.DROP,
                                    1.414 + 1.1 + down * 0.28 + fallPenalty(down));
                            break;
                        }
                        if (!cachedBodyClear(downPos)) break;
                    }
                }
            }

            // 3. Ladders / vines: explicit climb edges (executed by PathWalker as jump/sneak).
            if (cachedClimbable(pos) || cachedClimbable(pos.above())) {
                BlockPos up = pos.above();
                if (cachedClimbable(up) && cachedBodyClear(up)) {
                    relax(state, up, -1, PathMove.CLIMB, 0.85);
                }
                BlockPos down = pos.below();
                if (cachedClimbable(down) && cachedBodyClear(down)) {
                    relax(state, down, -1, PathMove.CLIMB, 0.85);
                }
            }
        }

        private void relax(State from, BlockPos to, int dir, PathMove move, double baseCost) {
            double tentative = gScore.getOrDefault(from, Double.POSITIVE_INFINITY)
                    + baseCost
                    + turnPenalty(from.dir(), dir)
                    + hazardCost(to)
                    + ((recentTrail.contains(to) && !to.equals(goal)) ? 0.35 : 0.0)
                    // Recent failed edges are heavily penalised (effectively blacklisted) so a
                    // repath picks a different route, but stay usable as a last resort.
                    + (failedEdges.contains(edgeKey(from.pos(), to)) ? 25.0 : 0.0);

            State next = new State(to, dir);
            if (tentative < gScore.getOrDefault(next, Double.POSITIVE_INFINITY) - 1e-9) {
                cameFrom.put(next, from);
                edgeType.put(next, move);
                gScore.put(next, tentative);
                open.add(new OpenNode(next, tentative + heuristic(to, goal), tentative));
            }
        }

        private PathPlan buildPlan(State end, boolean complete) {
            List<State> states = new ArrayList<>();
            State cur = end;
            while (cur != null) {
                states.add(cur);
                cur = cameFrom.get(cur);
            }
            Collections.reverse(states);

            List<PathNode> raw = new ArrayList<>(states.size());
            for (int i = 0; i < states.size(); i++) {
                State s = states.get(i);
                PathMove move = i == 0 ? PathMove.WALK : edgeType.getOrDefault(s, PathMove.WALK);
                raw.add(new PathNode(s.pos(), move, gScore.getOrDefault(s, 0.0)));
            }
            return smoothPath(raw, complete, gScore.getOrDefault(end, 0.0));
        }

        private PathPlan smoothPath(List<PathNode> raw, boolean complete, double totalCost) {
            if (raw.isEmpty()) return PathPlan.empty();

            List<PathNode> deduped = new ArrayList<>(raw.size());
            for (PathNode node : raw) {
                if (deduped.isEmpty() || !deduped.get(deduped.size() - 1).pos().equals(node.pos())) {
                    deduped.add(node);
                }
            }
            if (deduped.size() <= 1) {
                return new PathPlan(deduped, raw, totalCost, expansions, complete);
            }

            List<PathNode> out = new ArrayList<>();
            int i = 0;
            out.add(deduped.get(0));
            while (i < deduped.size() - 1) {
                int furthest = i + 1;
                BlockPos from = deduped.get(i).pos();
                for (int j = deduped.size() - 1; j > i + 1; j--) {
                    PathNode candidate = deduped.get(j);
                    if (from.getY() != candidate.pos().getY()) continue;
                    if (from.distSqr(candidate.pos()) > 26 * 26) continue;
                    if (!allWalkBetween(deduped, i + 1, j)) continue;
                    if (cachedFlatLineWalkable(from, candidate.pos())) {
                        furthest = j;
                        break;
                    }
                }
                if (furthest == i + 1) {
                    out.add(deduped.get(furthest));
                } else {
                    PathNode chosen = deduped.get(furthest);
                    out.add(new PathNode(chosen.pos(), PathMove.WALK, chosen.cost()));
                }
                i = furthest;
            }
            return new PathPlan(out, raw, totalCost, expansions, complete);
        }

        private static boolean allWalkBetween(List<PathNode> nodes, int fromExclusive, int toInclusive) {
            for (int k = fromExclusive; k <= toInclusive; k++) {
                if (nodes.get(k).move() != PathMove.WALK) return false;
            }
            return true;
        }

        // -----------------------------------------------------------------
        // Per-search cached block predicates (each block is probed once)
        // -----------------------------------------------------------------

        private boolean cachedStandable(BlockPos pos) {
            Boolean v = standableCache.get(pos);
            if (v == null) {
                v = isStandable(level, pos);
                standableCache.put(pos, v);
            }
            return v;
        }

        private boolean cachedPassableFeet(BlockPos pos) {
            Boolean v = passableFeetCache.get(pos);
            if (v == null) {
                v = isPassableFeet(level, pos);
                passableFeetCache.put(pos, v);
            }
            return v;
        }

        private boolean cachedPassableHead(BlockPos pos) {
            Boolean v = passableHeadCache.get(pos);
            if (v == null) {
                v = isPassableHead(level, pos);
                passableHeadCache.put(pos, v);
            }
            return v;
        }

        private boolean cachedBodyClear(BlockPos feet) {
            return cachedPassableFeet(feet) && cachedPassableHead(feet.above());
        }

        private boolean cachedHeadroom(BlockPos feet, int extraHeight) {
            for (int i = 1; i <= extraHeight; i++) {
                if (!cachedPassableHead(feet.above(i))) return false;
            }
            return true;
        }

        private boolean cachedClimbable(BlockPos pos) {
            Boolean v = climbableCache.get(pos);
            if (v == null) {
                v = isClimbable(level, pos);
                climbableCache.put(pos, v);
            }
            return v;
        }

        private boolean cachedFloor(BlockPos pos, BlockState st) {
            Boolean v = floorCache.get(pos);
            if (v == null) {
                v = isSolidFloor(level, pos, st);
                floorCache.put(pos, v);
            }
            return v;
        }

        private boolean cachedFlatLineWalkable(BlockPos a, BlockPos b) {
            return sampleFlatLine(a, b,
                    this::cachedStandable,
                    this::cachedBodyClear,
                    p -> cachedFloor(p, level.getBlockState(p)));
        }

        private double hazardCost(BlockPos feet) {
            Double cached = hazardCache.get(feet);
            if (cached != null) return cached;
            double value = computeHazardCost(feet);
            hazardCache.put(feet, value);
            return value;
        }

        private double computeHazardCost(BlockPos feet) {
            double cost = 0.0;
            if (hasDangerNear(feet)) cost += 4.5;

            BlockState feetState = level.getBlockState(feet);
            if (feetState.getFluidState().is(FluidTags.WATER)) cost += 0.35;

            int solidNeighbours = 0;
            BlockPos below = feet.below();
            for (int[] d : CARDINALS) {
                BlockPos floor = below.offset(d[0], 0, d[1]);
                if (cachedFloor(floor, level.getBlockState(floor))) solidNeighbours++;
            }
            if (solidNeighbours <= 1) cost += 1.1;
            else if (solidNeighbours == 2) cost += 0.2;
            return cost;
        }

        private boolean hasDangerNear(BlockPos feet) {
            return com.macroslop.nav.WorldPredicates.hasNearbyHazard(level, feet, true);
        }

        private boolean isJumpArcClear(BlockPos from, BlockPos to) {
            int dx = to.getX() - from.getX();
            int dz = to.getZ() - from.getZ();
            double horiz = Math.hypot(dx, dz);
            if (horiz < 1.0) return true;

            int samples = Math.max(5, (int) Math.ceil(horiz * 4.0));
            double apex = maxJump >= 2 ? 1.65 : 1.1;
            int dy = to.getY() - from.getY();
            for (int s = 1; s < samples; s++) {
                double t = (double) s / samples;
                double x = from.getX() + 0.5 + dx * t;
                double z = from.getZ() + 0.5 + dz * t;
                double y = from.getY() + dy * t + apex * 4.0 * t * (1.0 - t);
                BlockPos feet = BlockPos.containing(x, y, z);
                // In mid-air / arc samples use the strict collision rule at both levels.
                if (!cachedPassableHead(feet) || !cachedPassableHead(feet.above())) return false;
            }
            return true;
        }

        private boolean hasClearLine(BlockPos from, BlockPos to) {
            int steps = Math.max(1, (int) Math.ceil(Math.sqrt(from.distSqr(to)) * 2.0));
            for (int i = 1; i < steps; i++) {
                double t = (double) i / steps;
                int bx = (int) Math.floor(from.getX() + 0.5 + (to.getX() - from.getX()) * t);
                int by = (int) Math.floor(from.getY() + 0.5 + (to.getY() - from.getY()) * t);
                int bz = (int) Math.floor(from.getZ() + 0.5 + (to.getZ() - from.getZ()) * t);
                if (!cachedPassableHead(new BlockPos(bx, by, bz))) return false;
            }
            return true;
        }

        private double turnPenalty(int fromDir, int toDir) {
            if (fromDir < 0 || toDir < 0 || fromDir == toDir) return 0.0;
            double dot = DIR_X[fromDir] * DIR_X[toDir] + DIR_Z[fromDir] * DIR_Z[toDir];
            double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
            // Small turn cost plus an explicit reversal penalty: no ping-pong U-turns.
            return 0.0035 * angle + (angle >= 170.0 ? 0.35 : 0.0);
        }
    }

    // ---------------------------------------------------------------------
    // Block / movement predicates
    // ---------------------------------------------------------------------

    private static double heuristic(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        // Admissible lower bound: cheapest vertical move is a 1.08 Auto-Step climb.
        return Math.sqrt(dx * dx + dz * dz) + Math.abs(dy) * 1.02;
    }

    private static double fallPenalty(int drop) {
        return drop > 3 ? (drop - 3) * 0.45 : 0.0;
    }

    private static boolean isClimbable(ClientLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(BlockTags.CLIMBABLE);
    }

    /**
     * Finds a standable position near {@code targetBlock} (within ~3.5 blocks) so the player can walk
     * close enough to mine it.
     */
    public static BlockPos findStandableNear(ClientLevel level, BlockPos playerPos, BlockPos targetBlock) {
        if (level == null || targetBlock == null) return null;
        BlockPos best = null;
        double bestScore = Double.POSITIVE_INFINITY;

        for (int dy = -3; dy <= 2; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    double dSq = dx * dx + dy * dy + dz * dz;
                    if (dSq < 1.0 || dSq > 12.25) continue; // between 1 and 3.5 blocks from vein block
                    BlockPos p = targetBlock.offset(dx, dy, dz);
                    if (!isStandable(level, p)) continue;
                    double score = p.distSqr(playerPos) + dSq * 0.35;
                    if (score < bestScore) {
                        bestScore = score;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Public helper used by PathWalker for safe Baritone-style corner cutting across flat spans.
     */
    public static boolean isFlatLineWalkable(ClientLevel level, BlockPos a, BlockPos b) {
        if (level == null) return false;
        return sampleFlatLine(a, b,
                p -> isStandable(level, p),
                p -> isBodyClear(level, p),
                p -> isSolidFloor(level, p, level.getBlockState(p)));
    }

    @FunctionalInterface
    private interface PosTest {
        boolean test(BlockPos pos);
    }

    private static boolean sampleFlatLine(BlockPos a, BlockPos b, PosTest standable,
                                          PosTest bodyClear, PosTest solidFloor) {
        if (a == null || b == null || a.getY() != b.getY()) return false;
        Vec3 start = new Vec3(a.getX() + 0.5, a.getY(), a.getZ() + 0.5);
        Vec3 end = new Vec3(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
        double dist = start.distanceTo(end);
        if (dist < 0.05) return true;
        int steps = Math.max(3, (int) Math.ceil(dist * 3.0));
        double ux = (end.x - start.x) / dist;
        double uz = (end.z - start.z) / dist;
        double px = -uz * 0.29;
        double pz = ux * 0.29;
        for (int s = 0; s <= steps; s++) {
            double t = (double) s / steps;
            double x = start.x + (end.x - start.x) * t;
            double z = start.z + (end.z - start.z) * t;
            BlockPos center = new BlockPos((int) Math.floor(x), a.getY(), (int) Math.floor(z));
            if (!standable.test(center)) return false;
            // Body-width clearance: reject lines that clip walls or hang over platform edges.
            if (!bodyClear.test(new BlockPos((int) Math.floor(x + px), a.getY(), (int) Math.floor(z + pz)))) return false;
            if (!bodyClear.test(new BlockPos((int) Math.floor(x - px), a.getY(), (int) Math.floor(z - pz)))) return false;
            BlockPos floorL = new BlockPos((int) Math.floor(x + px), a.getY() - 1, (int) Math.floor(z + pz));
            BlockPos floorR = new BlockPos((int) Math.floor(x - px), a.getY() - 1, (int) Math.floor(z - pz));
            if (!solidFloor.test(floorL) || !solidFloor.test(floorR)) return false;
        }
        return true;
    }

    private static BlockPos snapToStandable(ClientLevel level, BlockPos pos) {
        if (isStandable(level, pos)) return pos;
        if (isStandable(level, pos.below())) return pos.below();
        if (isStandable(level, pos.above())) return pos.above();
        return null;
    }

    public static boolean isStandable(ClientLevel level, BlockPos feetPos) {
        BlockState below = level.getBlockState(feetPos.below());
        if (!isSolidFloor(level, feetPos.below(), below)) return false;
        return isBodyClear(level, feetPos);
    }

    private static boolean isBodyClear(ClientLevel level, BlockPos feetPos) {
        return isPassableFeet(level, feetPos) && isPassableHead(level, feetPos.above());
    }

    public static boolean isSolidFloor(ClientLevel level, BlockPos pos, BlockState st) {
        if (st.isAir()) return false;
        if (st.getFluidState().is(FluidTags.LAVA) || st.is(Blocks.MAGMA_BLOCK) || st.is(Blocks.CACTUS)) return false;
        return !st.getCollisionShape(level, pos).isEmpty();
    }

    /**
     * Low walk-through shapes are only bottom slabs and bottom-half stairs, and only at feet level.
     * Top slabs, top-half stairs and upside-down stairs keep their normal collision shape.
     */
    private static boolean isWalkThroughLowBlock(BlockState st) {
        if (st.getBlock() instanceof StairBlock) {
            return st.hasProperty(StairBlock.HALF) && st.getValue(StairBlock.HALF) == Half.BOTTOM;
        }
        if (st.getBlock() instanceof SlabBlock && st.hasProperty(SlabBlock.TYPE)
                && st.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) return true;
        return false;
    }

    /** Feet-level passability: allows bottom slabs / bottom-half stairs to be stepped through. */
    private static boolean isPassableFeet(ClientLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (st.getFluidState().is(FluidTags.LAVA) || st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) return false;
        if (isWalkThroughLowBlock(st)) return true;
        return st.getCollisionShape(level, pos).isEmpty();
    }

    /** Head-level (and strict) passability: always uses the real collision shape. */
    public static boolean isPassableHead(ClientLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (st.getFluidState().is(FluidTags.LAVA) || st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) return false;
        return st.getCollisionShape(level, pos).isEmpty();
    }

    private record State(BlockPos pos, int dir) {}
    private record OpenNode(State state, double f, double g) {}
}
