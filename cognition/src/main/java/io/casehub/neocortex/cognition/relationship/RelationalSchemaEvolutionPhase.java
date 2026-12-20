package io.casehub.neocortex.cognition.relationship;

import io.casehub.neocortex.cognition.mentalmodel.IntentValence;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelLookup;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelSnapshot;
import io.casehub.neocortex.cognitive.index.ConflictInterpretation;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.PersonalityRoleModifier;
import io.casehub.neocortex.cognitive.index.RelationalSchema;
import io.casehub.neocortex.cognitive.index.RoleClassifier;
import io.casehub.neocortex.cognitive.index.RoleHierarchy;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.relationship.RelationshipQuery;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.OverlayRef;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationPhase;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.logging.Logger;

@ApplicationScoped
@Priority(110)
public class RelationalSchemaEvolutionPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(RelationalSchemaEvolutionPhase.class.getName());
    private static final double POSITIVE_THRESHOLD = 0.1;
    private static final double NEGATIVE_THRESHOLD = -0.1;

    private static final double INTENT_CONFIDENCE_THRESHOLD = 0.5;
    private static final double HOSTILE_BIAS_FACTOR = -0.15;
    private static final double COOPERATIVE_BIAS_FACTOR = 0.05;

    private final MindMapStore mindMapStore;
    private final CaseMemoryStore memoryStore;
    private final @Nullable EffectiveCognitiveDefaults effectiveDefaults;
    private final @Nullable MentalModelLookup mentalModelLookup;
    private final String peopleSubgraphName;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    @Inject
    public RelationalSchemaEvolutionPhase(
            MindMapStore mindMapStore,
            CaseMemoryStore memoryStore,
            Instance<EffectiveCognitiveDefaults> effectiveDefaultsInstance,
            @ConfigProperty(name = "casehub.cognition.relationship.subgraph",
                            defaultValue = "person") String peopleSubgraphName) {
        this(mindMapStore, memoryStore,
             effectiveDefaultsInstance.isResolvable() ? effectiveDefaultsInstance.get() : null,
             null, peopleSubgraphName);
    }

    RelationalSchemaEvolutionPhase(
            MindMapStore mindMapStore,
            CaseMemoryStore memoryStore,
            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
            String peopleSubgraphName) {
        this(mindMapStore, memoryStore, effectiveDefaults, null, peopleSubgraphName);
    }

    RelationalSchemaEvolutionPhase(
            MindMapStore mindMapStore,
            CaseMemoryStore memoryStore,
            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
            @Nullable MentalModelLookup mentalModelLookup,
            String peopleSubgraphName) {
        this.mindMapStore = mindMapStore;
        this.memoryStore = memoryStore;
        this.effectiveDefaults = effectiveDefaults;
        this.mentalModelLookup = mentalModelLookup;
        this.peopleSubgraphName = peopleSubgraphName;
    }

    @Override
    public String name() {
        return "relational-schema-evolution";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        var subgraphs = mindMapStore.listSubgraphs(tenantId);
        var peopleSg = subgraphs.stream()
            .filter(sg -> peopleSubgraphName.equals(sg.name()))
            .findFirst();

        if (peopleSg.isEmpty()) { return; }

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        var nodes = mindMapStore.nodesIn(peopleSg.get().id(), tenantId);

        var sharedNodes = new HashMap<String, MindMapNode>();
        var overlays = new java.util.ArrayList<MindMapNode>();
        for (var node : nodes) {
            if (!node.traits().contains("overlay")) {
                node.property("agentId").ifPresent(aid -> sharedNodes.put(node.id(), node));
            } else {
                overlays.add(node);
            }
        }

        try (var evolve = scope.beginSubStage("evolve", "Evolving relational schemas", overlays.size())) {
            int processed = 0;
            int updated = 0;
            for (var overlay : overlays) {
                var observerId = overlay.property(OverlayRef.AGENT_ID).orElse(null);
                if (observerId == null) { processed++; continue; }

                var targetNodeId = OverlayRef.sharedNodeId(overlay).orElse(null);
                if (targetNodeId == null) { processed++; continue; }
                var sharedNode = sharedNodes.get(targetNodeId);
                if (sharedNode == null) { processed++; continue; }
                var targetAgentId = sharedNode.property("agentId").orElse(null);
                if (targetAgentId == null) { processed++; continue; }

                updateSchema(overlay, observerId, targetAgentId, tenantId);
                processed++;
                updated++;
                evolve.item(processed, updated, 0, observerId + " → " + targetAgentId);
            }
        }
    }

    private void updateSchema(MindMapNode overlay, String observerId,
                               String targetAgentId, String tenantId) {
        // Only what the observer lived with the target: the observer's own relationship memories that name
        // the target. The target's own memories, and the observer's with third parties, are not evidence here.
        var memories = memoryStore.query(
            RelationshipQuery.forAgent(observerId, tenantId)
                .withLimit(500)).stream()
            .filter(m -> RelationshipQuery.isAbout(m, targetAgentId))
            .toList();

        int positive = 0, negative = 0, neutral = 0;
        for (var memory : memories) {
            Double pleasure = memory.pleasure();
            if (pleasure != null && pleasure > POSITIVE_THRESHOLD) positive++;
            else if (pleasure != null && pleasure < NEGATIVE_THRESHOLD) negative++;
            else neutral++;
        }

        int total = positive + negative + neutral;
        if (total == 0) { return; }

        var existingSchema = RelationalSchema.fromProperties(overlay.properties());
        double currentTrust = existingSchema != null ? existingSchema.trust() : 0.0;
        double currentIntimacy = existingSchema != null ? existingSchema.intimacy() : 0.0;
        String currentRole = existingSchema != null ? existingSchema.role() : "stranger";
        double currentUtility = existingSchema != null ? existingSchema.utility() : 0.0;
        String currentDescription = existingSchema != null ? existingSchema.description() : null;

        double trustFormationRate = 0.5;
        var conflictMode = ConflictInterpretation.NEUTRAL;
        double callousness = 0.0;
        double avoidance = 0.0;
        double anxiety = 0.0;

        if (effectiveDefaults != null) {
            var profile = effectiveDefaults.restingFor(tenantId, observerId);
            if (profile.trustFormationRate() != null) {
                trustFormationRate = profile.trustFormationRate();
            }
            if (profile.conflictInterpretation() != null) {
                conflictMode = profile.conflictInterpretation();
            }
            if (profile.attachment() != null) {
                avoidance = profile.attachment().avoidance();
                anxiety = profile.attachment().anxiety();
            }
            callousness = facetScore(profile.facets(), PersonalityFacet.CALLOUSNESS);
        }

        double valence = (double) (positive - negative) / total;
        valence = clamp(valence, -1.0, 1.0);

        double conflictMultiplier = switch (conflictMode) {
            case REPAIR -> 0.6;
            case INFORMATION -> 0.9;
            case NEUTRAL -> 1.0;
            case DISENGAGE -> 1.4;
        };

        double trustDelta;
        if (valence >= 0) {
            trustDelta = trustFormationRate * valence * (1.0 - callousness);
        } else {
            trustDelta = trustFormationRate * valence * conflictMultiplier;
        }

        trustDelta += computeIntentBias(observerId, targetAgentId, tenantId);

        double trustCeiling = 1.0 - avoidance;
        // Trust has one source: when the user model wrote it, this phase evolves intimacy and role
        // around it and leaves the value alone.
        double newTrust = RelationalSchemaWriter.trustFromUserModel(overlay.properties())
                          ? currentTrust
                          : clamp(currentTrust + trustDelta, -1.0, trustCeiling);

        double intimacyDelta = trustFormationRate * Math.max(0, valence) * (1.0 - avoidance);
        intimacyDelta *= (1.0 + 0.5 * anxiety);
        double newIntimacy = clamp(currentIntimacy + intimacyDelta, 0.0, 1.0);

        var facets = (effectiveDefaults != null)
            ? effectiveDefaults.restingFor(tenantId, observerId).facets()
            : null;
        var roleClassifier = new RoleClassifier(RoleHierarchy.instance());
        var conditionOverrides = PersonalityRoleModifier.adjust(RoleHierarchy.instance(), facets);
        String newRole = roleClassifier.classify(currentRole, newTrust, newIntimacy, currentUtility,
            existingSchema != null ? existingSchema.powerAsymmetry() : 0.0, conditionOverrides);

        double currentPower = existingSchema != null ? existingSchema.powerAsymmetry() : 0.0;
        double newPower = computePowerAsymmetry(memories, currentPower, trustFormationRate);
        var newSchema = new RelationalSchema(
            targetAgentId, newRole, newTrust, newIntimacy, currentUtility, newPower, currentDescription);

        mindMapStore.updateNode(overlay.id(),
            NodeUpdate.empty().withPropertiesToSet(newSchema.toProperties()), tenantId);
    }

    private double computeIntentBias(String observerId, String targetAgentId, String tenantId) {
        if (mentalModelLookup == null) {return 0.0;}
        var snapshot = mentalModelLookup.lookup(observerId, targetAgentId, tenantId).orElse(null);
        if (snapshot == null) {return 0.0;}
        return classifyIntentBias(snapshot);
    }

    static double classifyIntentBias(MentalModelSnapshot snapshot) {
        double hostileWeight     = 0.0;
        double cooperativeWeight = 0.0;

        for (var intention : snapshot.intentions()) {
            if (intention.confidence() < INTENT_CONFIDENCE_THRESHOLD) {continue;}
            if (intention.valence() == IntentValence.HOSTILE) {
                hostileWeight += intention.confidence();
            } else if (intention.valence() == IntentValence.COOPERATIVE) {
                cooperativeWeight += intention.confidence();
            }
        }
        for (var desire : snapshot.desires()) {
            if (desire.confidence() < INTENT_CONFIDENCE_THRESHOLD) {continue;}
            if (desire.valence() == IntentValence.HOSTILE) {
                hostileWeight += desire.confidence() * 0.5;
            } else if (desire.valence() == IntentValence.COOPERATIVE) {
                cooperativeWeight += desire.confidence() * 0.5;
            }
        }

        if (hostileWeight <= 0 && cooperativeWeight <= 0) {return 0.0;}
        return hostileWeight * HOSTILE_BIAS_FACTOR + cooperativeWeight * COOPERATIVE_BIAS_FACTOR;
    }


    static double computePowerAsymmetry(java.util.List<? extends io.casehub.neocortex.memory.Memory> memories,
                                        double currentPower, double alpha) {
        double dominanceSum = 0;
        int    count        = 0;
        for (var memory : memories) {
            Double dominance = memory.dominance();
            if (dominance == null) {continue;}
            dominanceSum += dominance;
            count++;
        }
        if (count == 0) {return currentPower;}
        double signal = clamp(-dominanceSum / count, -1.0, 1.0);
        return clamp(alpha * signal + (1.0 - alpha) * currentPower, -1.0, 1.0);
    }

    private static double facetScore(List<PersonalityFacet> facets, String name) {
        if (facets == null) return 0.0;
        return facets.stream()
            .filter(f -> name.equals(f.facet()))
            .findFirst()
            .map(PersonalityFacet::score)
            .orElse(0.0);
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
