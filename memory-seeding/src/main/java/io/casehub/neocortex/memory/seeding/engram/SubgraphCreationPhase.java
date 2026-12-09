package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;

final class SubgraphCreationPhase {

    private static final String[] SUBGRAPH_TYPES = {
            SubgraphTypes.PERSON, SubgraphTypes.PLACE, SubgraphTypes.ACTIVITY,
            SubgraphTypes.GOAL, SubgraphTypes.PROJECT, SubgraphTypes.CONCEPT,
            SubgraphTypes.ORGANISATION, SubgraphTypes.BEHAVIORAL,
            SubgraphTypes.COGNITIVE_SCHEMA, SubgraphTypes.COGNITIVE
    };

    private SubgraphCreationPhase() {}

    static void execute(MindMapStore store, String tenantId, ImportContext ctx) {
        for (var type : SUBGRAPH_TYPES) {
            String label = type.substring(0, 1).toUpperCase() + type.substring(1);
            String name = label.endsWith("y")
                    ? label.substring(0, label.length() - 1) + "ies"
                    : label.endsWith("s") ? label : label + "s";
            String id = store.createSubgraph(new SubgraphInput(name, type, null), tenantId);
            ctx.putSubgraphId(type, id);
        }
    }
}
