package io.casehub.neocortex.memory.seeding.engram;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class ImportContext {

    private final Map<String, String> nodeIds = new HashMap<>();
    private final Map<String, String> subgraphIds = new LinkedHashMap<>();
    private final Set<String> edgeTypes = new LinkedHashSet<>();
    private final ImportStats stats = new ImportStats();

    public void putNodeId(String name, String id) {
        nodeIds.put(name.toLowerCase(), id);
    }

    public String getNodeId(String name) {
        return nodeIds.get(name.toLowerCase());
    }

    public Map<String, String> nodeIds() {
        return Collections.unmodifiableMap(nodeIds);
    }

    public void putSubgraphId(String type, String id) {
        subgraphIds.put(type, id);
    }

    public String getSubgraphId(String type) {
        return subgraphIds.get(type);
    }

    public Map<String, String> subgraphIds() {
        return Collections.unmodifiableMap(subgraphIds);
    }

    public void addEdgeType(String type) {
        edgeTypes.add(type);
    }

    public Set<String> edgeTypes() {
        return Collections.unmodifiableSet(edgeTypes);
    }

    public ImportStats stats() {
        return stats;
    }

    public static final class ImportStats {
        public int nodeCount;
        public int edgeCount;
        public int memoryCount;
        public int traitsAssigned;
        public int nodesWithPad;
        public int domainsSplit;
        public int enrichmentsApplied;
        public int trajectoriesImported;
        public boolean personalityDerived;
    }
}
