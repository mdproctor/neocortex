package io.casehub.neocortex.cognition.relationship;

import io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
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

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

@ApplicationScoped
@Priority(90)
public class RelationshipStagePhase implements ConsolidationPhase {

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Gives the phase the clock it reads time from. */
    @Override
    @jakarta.inject.Inject
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    public java.time.Clock clock() {
        return clock;
    }

    private static final Logger LOG = Logger.getLogger(RelationshipStagePhase.class.getName());
    private static final double POSITIVE_THRESHOLD = 0.1;
    private static final double NEGATIVE_THRESHOLD = -0.1;

    private final MindMapStore mindMapStore;
    private final CaseMemoryStore memoryStore;
    private final RelationshipStageConfigProvider configProvider;
    private final String peopleSubgraphName;
    private final long consolidationIntervalMs;
    private final @Nullable EffectiveCognitiveDefaults effectiveDefaults;


    @Inject
    public RelationshipStagePhase(
            MindMapStore mindMapStore,
            CaseMemoryStore memoryStore,
            Instance<RelationshipStageConfigProvider> configProvider,
            Instance<EffectiveCognitiveDefaults> effectiveDefaultsInstance,
            @ConfigProperty(name = "casehub.cognition.relationship.subgraph",
                            defaultValue = "person") String peopleSubgraphName,
            @ConfigProperty(name = "casehub.cognition.relationship.interval-ms",
                            defaultValue = "300000") long consolidationIntervalMs) {
        this(mindMapStore, memoryStore,
             configProvider.isResolvable() ? configProvider.get()
                                           : agentId -> RelationshipStageConfig.defaults(),
             effectiveDefaultsInstance.isResolvable() ? effectiveDefaultsInstance.get() : null,
             peopleSubgraphName, consolidationIntervalMs);
    }

    RelationshipStagePhase(
            MindMapStore mindMapStore,
            CaseMemoryStore memoryStore,
            RelationshipStageConfigProvider configProvider,
            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
            String peopleSubgraphName,
            long consolidationIntervalMs) {
        this.mindMapStore            = mindMapStore;
        this.memoryStore             = memoryStore;
        this.configProvider          = configProvider;
        this.effectiveDefaults        = effectiveDefaults;
        this.peopleSubgraphName      = peopleSubgraphName;
        this.consolidationIntervalMs = consolidationIntervalMs;
    }

    @Override
    public String name() {
        return "relationship-stage";
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        var subgraphs = mindMapStore.listSubgraphs(tenantId);
        var peopleSg = subgraphs.stream()
            .filter(sg -> peopleSubgraphName.equals(sg.name()))
            .findFirst();

        if (peopleSg.isEmpty()) {
            LOG.warning("No people subgraph '" + peopleSubgraphName
                + "' found in tenant " + tenantId);
            return;
        }

        var nodes = mindMapStore.nodesIn(peopleSg.get().id(), tenantId);

        var sharedNodes = new HashMap<String, MindMapNode>();
        for (var node : nodes) {
            if (!node.traits().contains("overlay")) {
                node.property("agentId").ifPresent(aid -> sharedNodes.put(node.id(), node));
            }
        }

        for (var overlay : nodes) {
            if (!overlay.traits().contains("overlay")) continue;
            var observerId = overlay.property(OverlayRef.AGENT_ID).orElse(null);
            if (observerId == null) continue;

            var targetNodeId = OverlayRef.sharedNodeId(overlay).orElse(null);
            if (targetNodeId == null) continue;
            var sharedNode = sharedNodes.get(targetNodeId);
            if (sharedNode == null) continue;
            var targetAgentId = sharedNode.property("agentId").orElse(null);
            if (targetAgentId == null) continue;

            updateFamiliarity(overlay, observerId, targetAgentId, tenantId);
        }
    }

    private void updateFamiliarity(MindMapNode overlay, String observerId,
                                    String targetAgentId, String tenantId) {
        // Only what the observer lived with the target: the observer's own relationship memories that name
        // the target. The target's own memories, and the observer's with third parties, are not evidence here.
        var memories = memoryStore.query(
            RelationshipQuery.forAgent(observerId, tenantId)
                .withLimit(500)).stream()
            .filter(m -> RelationshipQuery.isAbout(m, targetAgentId))
            .toList();

        int positive = 0, negative = 0, neutral = 0;
        Instant latestTimestamp = null;

        for (var memory : memories) {
            Double pleasure = memory.pleasure();
            if (pleasure != null && pleasure > POSITIVE_THRESHOLD) positive++;
            else if (pleasure != null && pleasure < NEGATIVE_THRESHOLD) negative++;
            else neutral++;

            if (latestTimestamp == null || (memory.createdAt() != null
                && memory.createdAt().isAfter(latestTimestamp))) {
                latestTimestamp = memory.createdAt();
            }
        }

        long ticksSinceLastInteraction = 0;
        if (latestTimestamp != null && consolidationIntervalMs > 0) {
            long elapsedMs = Duration.between(latestTimestamp, clock.instant()).toMillis();
            ticksSinceLastInteraction = Math.max(0, elapsedMs / consolidationIntervalMs);
        }

        var stageConfig = configProvider.forAgent(observerId);
        double trustRate = 0.5;
        var conflictMode = io.casehub.neocortex.cognitive.index.ConflictInterpretation.NEUTRAL;
        if (effectiveDefaults != null) {
            var profile = effectiveDefaults.restingFor(tenantId, observerId);
            if (profile.trustFormationRate() != null) {
                trustRate = profile.trustFormationRate();
            }
            if (profile.conflictInterpretation() != null) {
                conflictMode = profile.conflictInterpretation();
            }
        }
        double score = UserModelOrchestrator.computeFamiliarity(
            positive, negative, neutral, stageConfig, ticksSinceLastInteraction,
            trustRate, conflictMode);
        // The same familiarity formula as the user model (one path). The stage is read against
        // closeness, as in the user model: no closer than trust allows,
        // when the user model has written the trust.
        var schema = io.casehub.neocortex.cognitive.index.RelationalSchema.fromProperties(overlay.properties());
        double closeness = score;
        if (schema != null && RelationalSchemaWriter.trustFromUserModel(overlay.properties())) {
            closeness = Math.min(score, (schema.trust() + 1.0) / 2.0);
        }
        String stage = stageConfig.resolveStage(closeness);

        mindMapStore.updateNode(overlay.id(),
            NodeUpdate.empty().withPropertiesToSet(Map.of(
                OverlayFamiliarityPropertyModel.FAMILIARITY_SCORE, String.valueOf(score),
                OverlayFamiliarityPropertyModel.FAMILIARITY_STAGE, stage,
                OverlayFamiliarityPropertyModel.FAMILIARITY_INTERACTION_COUNT,
                    String.valueOf(positive + negative + neutral))),
            tenantId);
    }
}
