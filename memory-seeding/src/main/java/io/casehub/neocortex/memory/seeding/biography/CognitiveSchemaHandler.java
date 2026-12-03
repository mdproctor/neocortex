package io.casehub.neocortex.memory.seeding.biography;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.platform.api.identity.PrincipalId;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

@ApplicationScoped
public class CognitiveSchemaHandler implements BiographyHandler {

    private static final Logger LOG = Logger.getLogger(CognitiveSchemaHandler.class.getName());
    private static final String PROVENANCE = "template-import";
    private static final String EDGE_TYPE = "related-schema";

    private final MindMapStore mindMapStore;

    @Inject
    public CognitiveSchemaHandler(MindMapStore mindMapStore) {
        this.mindMapStore = mindMapStore;
    }

    @Override
    public Set<String> handledTypes() {
        return Set.of(BiographyTemplateTypes.COGNITIVE_SCHEMA);
    }

    @Override
    public void handle(BiographyProfile profile, String agentId, String tenantId) {
        var schemas = profile.cognitiveSchemas();
        if (schemas.isEmpty()) return;

        var subgraphId = ensureSubgraph(agentId, tenantId);
        var idMap = new HashMap<String, String>();

        for (var schema : schemas) {
            var existing = findExistingSchema(subgraphId, schema.text(), tenantId);
            if (existing != null) {
                idMap.put(schema.id(), existing.id());
                continue;
            }

            var props = new HashMap<>(schema.properties());
            props.put("schema-type", schema.schemaType());
            if (schema.id() != null) props.put("template-id", schema.id());

            var origin = parseOrigin(schema.origin());
            var confidence = new Confidence(origin, schema.confidence(), null);

            var nodeInput = NodeInput.of(schema.text(), subgraphId)
                    .withProperties(Map.copyOf(props))
                    .withConfidence(confidence)
                    .withProvenance(PROVENANCE)
                    .withPrincipalId(PrincipalId.agent(agentId));
            var nodeId = mindMapStore.addNode(nodeInput, tenantId);
            idMap.put(schema.id(), nodeId);
        }

        for (var schema : schemas) {
            var sourceId = idMap.get(schema.id());
            if (sourceId == null) continue;
            for (var relatedId : schema.relatedSchemas()) {
                var targetId = idMap.get(relatedId);
                if (targetId == null) continue;
                mindMapStore.addEdge(EdgeInput.of(sourceId, targetId, EDGE_TYPE), tenantId);
            }
        }
    }

    private String ensureSubgraph(String agentId, String tenantId) {
        var subgraphs = mindMapStore.listSubgraphs(tenantId);
        for (var sg : subgraphs) {
            if (SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type())) return sg.id();
        }
        return mindMapStore.createSubgraph(
                new SubgraphInput(agentId + "-schemas", SubgraphTypes.COGNITIVE_SCHEMA, null), tenantId);
    }

    private MindMapNode findExistingSchema(String subgraphId, String text, String tenantId) {
        var nodes = mindMapStore.nodesIn(subgraphId, tenantId);
        return nodes.stream().filter(n -> text.equals(n.name())).findFirst().orElse(null);
    }

    private static ConfidenceOrigin parseOrigin(String origin) {
        if (origin == null) return ConfidenceOrigin.INFERRED;
        return switch (origin.toUpperCase()) {
            case "STATED" -> ConfidenceOrigin.STATED;
            case "SPECULATED" -> ConfidenceOrigin.SPECULATED;
            default -> ConfidenceOrigin.INFERRED;
        };
    }
}
