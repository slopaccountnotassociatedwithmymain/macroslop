package com.macroslop;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * A typed path plan. Node 0 is the start block; each later node carries the move type used
 * to arrive there. {@code complete} is false when the planner returned the best partial path.
 *
 * <p>{@code nodes} is the simplified (string-pulled) path used for steering, while
 * {@code rawNodes} keeps the unsmoothed single-block A* chain so the walker can map a stuck
 * spot back to a real planner edge (e.g. for the failed-edge blacklist).</p>
 */
public record PathPlan(List<PathNode> nodes, List<PathNode> rawNodes, double cost,
                       int expansions, boolean complete) {
    public PathPlan {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        rawNodes = rawNodes == null ? List.of() : List.copyOf(rawNodes);
    }

    /**
     * Convenience constructor for callers that do not have a separate unsmoothed list.
     */
    public PathPlan(List<PathNode> nodes, double cost, int expansions, boolean complete) {
        this(nodes, nodes, cost, expansions, complete);
    }

    public boolean isEmpty() {
        return nodes.isEmpty();
    }

    public int size() {
        return nodes.size();
    }

    public PathNode get(int index) {
        return nodes.get(index);
    }

    public PathNode last() {
        return nodes.get(nodes.size() - 1);
    }

    public List<BlockPos> positions() {
        List<BlockPos> out = new ArrayList<>(nodes.size());
        for (PathNode n : nodes) out.add(n.pos());
        return out;
    }

    public static PathPlan empty() {
        return new PathPlan(List.of(), List.of(), 0.0, 0, false);
    }
}
