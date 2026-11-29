package io.casehub.neocortex.cognition.relationship;

import io.casehub.neocortex.cognition.usermodel.RelationalTrust;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.RelationalSchema;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.OverlayRef;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes the observer's relational schema for one other person (the overlay node in the person
 * subgraph that {@link RelationalSchemaResolver} reads) from the user model's trust in them.
 *
 * <p>Trust has one source, {@code UserModelOrchestrator}; the schema's {@code trust} is that value on
 * the schema's [-1, 1] scale ({@link RelationalTrust#signed()}), marked with
 * {@link #TRUST_SOURCE}{@code =}{@link #USER_MODEL} so the consolidation phases leave it alone. The role
 * follows the trust by the schema's own role rules; intimacy, utility and description are kept as they
 * are. Creates the person subgraph, the shared node and the overlay when they do not exist yet.
 */
public final class RelationalSchemaWriter {

    /** Schema property naming what wrote the schema's trust. */
    public static final String TRUST_SOURCE = RelationalSchema.PREFIX + "trust-source";
    /** {@link #TRUST_SOURCE} value: the trust is the user model's. */
    public static final String USER_MODEL = "user-model";

    private RelationalSchemaWriter() {}

    /** Whether this overlay's trust is the user model's (and must not be recomputed elsewhere). */
    public static boolean trustFromUserModel(Map<String, String> overlayProperties) {
        return USER_MODEL.equals(overlayProperties.get(TRUST_SOURCE));
    }

    public static void write(MindMapStore store, String observerId, String targetId, String tenantId,
                             RelationalTrust trust, @Nullable List<PersonalityFacet> facets) {
        String sgId = personSubgraph(store, tenantId);
        var nodes = store.nodesIn(sgId, tenantId);
        String sharedId = null;
        for (var n : nodes) {
            if (!n.traits().contains("overlay") && targetId.equals(n.property("agentId").orElse(null))) {
                sharedId = n.id();
                break;
            }
        }
        if (sharedId == null) {
            sharedId = store.addNode(NodeInput.of(targetId, sgId).withProperties(Map.of("agentId", targetId)), tenantId);
        }
        MindMapNode overlay = null;
        for (var n : nodes) {
            if (n.traits().contains("overlay") && observerId.equals(n.property(OverlayRef.AGENT_ID).orElse(null))
                && sharedId.equals(OverlayRef.sharedNodeId(n).orElse(null))) {
                overlay = n;
                break;
            }
        }
        var existing = overlay != null ? RelationalSchema.fromProperties(overlay.properties()) : null;
        double signed = trust.signed();
        String role = existing != null ? existing.role() : "stranger";
        double utility = existing != null ? existing.utility() : 0.0;
        String newRole = RelationalSchemaEvolutionPhase.resolveRole(role, signed, facets, utility);
        if (existing != null && trustFromUserModel(overlay.properties())
            && existing.trust() == signed && existing.role().equals(newRole)) {
            return;
        }
        var schema = new RelationalSchema(targetId, newRole, signed,
                                          existing != null ? existing.intimacy() : 0.0, utility,
                                          existing != null ? existing.powerAsymmetry() : 0.0,
                                          existing != null ? existing.description() : null);
        var props = new HashMap<>(schema.toProperties());
        props.put(TRUST_SOURCE, USER_MODEL);
        if (overlay == null) {
            props.put(OverlayRef.AGENT_ID, observerId);
            store.addNode(NodeInput.of("overlay-" + observerId + "-" + targetId, sgId)
                                   .withTraits(Set.of("overlay"))
                                   .withProperties(Map.copyOf(props))
                                   .withRefs(Set.of(OverlayRef.of(sharedId))), tenantId);
        } else {
            store.updateNode(overlay.id(), NodeUpdate.empty().withPropertiesToSet(Map.copyOf(props)), tenantId);
        }
    }

    private static String personSubgraph(MindMapStore store, String tenantId) {
        return store.listSubgraphs(tenantId).stream()
                    .filter(sg -> SubgraphTypes.PERSON.equals(sg.type()) || SubgraphTypes.PERSON.equals(sg.name()))
                    .findFirst()
                    .map(sg -> sg.id())
                    .orElseGet(() -> store.createSubgraph(new SubgraphInput(SubgraphTypes.PERSON, SubgraphTypes.PERSON, null),
                                                          tenantId));
    }
}
