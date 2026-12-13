package io.casehub.neocortex.mindmap.intelligence.consolidation;

public record PhaseOutcome(
        int nodesAdded,
        int nodesUpdated,
        int edgesAdded,
        int nodesMerged,
        int nodesRemoved
) {
    public static final PhaseOutcome ZERO = new PhaseOutcome(0, 0, 0, 0, 0);

    public int totalMutations() {
        return nodesAdded + nodesUpdated + edgesAdded + nodesMerged + nodesRemoved;
    }

    public PhaseOutcome plus(PhaseOutcome other) {
        return new PhaseOutcome(
                nodesAdded + other.nodesAdded,
                nodesUpdated + other.nodesUpdated,
                edgesAdded + other.edgesAdded,
                nodesMerged + other.nodesMerged,
                nodesRemoved + other.nodesRemoved);
    }
}
