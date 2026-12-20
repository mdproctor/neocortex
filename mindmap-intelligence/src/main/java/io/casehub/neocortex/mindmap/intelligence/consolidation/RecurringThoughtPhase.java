package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.RecurringThoughtConfig;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.memory.experience.ExperienceAttributeKeys;
import io.casehub.neocortex.memory.experience.ExperienceEvents;
import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.neocortex.mindmap.ContinuumPosition;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.RecurringThoughtAssessment;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.intelligence.RecurringThoughtScorer;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@ApplicationScoped
@Priority(170)
public class RecurringThoughtPhase implements ConsolidationPhase {

    private final CaseMemoryStore memoryStore;
    private final MindMapStore mindMapStore;
    private final EffectiveCognitiveDefaults registry;
    private final CognitiveAttentionAccumulator attention;
    private final List<AttentionSignal> pendingSignals = new ArrayList<>();
    private final List<ConsolidationArtifact> pendingArtifacts = new ArrayList<>();
    private final ConcurrentHashMap<String, List<RecurringThoughtAssessment>> cache = new ConcurrentHashMap<>();

    @jakarta.inject.Inject
    public RecurringThoughtPhase(Instance<CaseMemoryStore> memoryStoreInstance,
                                  Instance<MindMapStore> mindMapStoreInstance,
                                  Instance<EffectiveCognitiveDefaults> registryInstance,
                                  Instance<CognitiveAttentionAccumulator> attentionInstance) {
        this.memoryStore = memoryStoreInstance.isResolvable() ? memoryStoreInstance.get() : null;
        this.mindMapStore = mindMapStoreInstance.isResolvable() ? mindMapStoreInstance.get() : null;
        this.registry = registryInstance.isResolvable() ? registryInstance.get() : null;
        this.attention = attentionInstance.isResolvable() ? attentionInstance.get() : null;
    }

    RecurringThoughtPhase(CaseMemoryStore memoryStore, MindMapStore mindMapStore,
                           EffectiveCognitiveDefaults registry) {
        this(memoryStore, mindMapStore, registry, null);
    }

    RecurringThoughtPhase(CaseMemoryStore memoryStore, MindMapStore mindMapStore,
                           EffectiveCognitiveDefaults registry, CognitiveAttentionAccumulator attention) {
        this.memoryStore = memoryStore;
        this.mindMapStore = mindMapStore;
        this.registry = registry;
        this.attention = attention;
    }

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String name() { return "recurring-thought"; }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return PhaseOutcome.ZERO;
    }

    @Override
    public void beginTick() {
        pendingSignals.clear();
        pendingArtifacts.clear();
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (memoryStore == null || mindMapStore == null) return;

        var scorer = new RecurringThoughtScorer(mindMapStore, memoryStore, clock);

        RecurringThoughtConfig defaultConfig = RecurringThoughtConfig.defaults();

        for (String agentId : discoverAgents(mindMapStore, tenantId)) {
            RecurringThoughtConfig config = resolveConfig(registry, tenantId, agentId, defaultConfig);

            Set<String> topicNodeIds = resolveTopics(memoryStore, mindMapStore, agentId, tenantId, config);

            // Attentional capture needs the agent's pending attention signals; without the briefing
            // that symptom was always 0.
            var briefing = attention != null ? attention.currentBriefing(agentId, tenantId, 100) : null;
            List<RecurringThoughtAssessment> assessments = new ArrayList<>();
            for (String topicNodeId : topicNodeIds) {
                var assessment = scorer.score(topicNodeId, agentId, tenantId, config, briefing, null);
                if (assessment.position() != ContinuumPosition.HEALTHY) {
                    assessments.add(assessment);
                    emitSignal(agentId, tenantId, assessment);
                    emitArtifact(agentId, tenantId, assessment);
                }
            }

            cache.put(agentId + ":" + tenantId, List.copyOf(assessments));
        }
    }

    @Override
    public List<AttentionSignal> signals() {
        var result = List.copyOf(pendingSignals);
        pendingSignals.clear();
        return result;
    }

    @Override
    public List<ConsolidationArtifact> artifacts() {
        var result = List.copyOf(pendingArtifacts);
        pendingArtifacts.clear();
        return result;
    }

    public List<RecurringThoughtAssessment> getAssessments(String agentId, String tenantId) {
        return cache.getOrDefault(agentId + ":" + tenantId, List.of());
    }

    /** Every agent that owns a node, however many nodes the others hold (the store's owner query). */
    private Set<String> discoverAgents(MindMapStore store, String tenantId) {
        return store.ownerIds(io.casehub.neocortex.mindmap.MindMapQuery.of(tenantId, 2000)
                                                                       .withRequiredProperty("agent-id"));
    }

    private Set<String> resolveTopics(CaseMemoryStore memoryStore, MindMapStore mindMapStore,
                                       String agentId, String tenantId,
                                       RecurringThoughtConfig config) {
        // The agent's most recent experiences: a scan without a cursor is oldest-first.
        // Filed under the agent: the limit counts the agent's own records only.
        var memories = memoryStore.scanSubject(new MemoryScanRequest(
                tenantId, ExperienceEvents.DOMAIN.name(), null, null, 200, null,
                io.casehub.platform.api.identity.PrincipalId.agent(agentId),
                MemoryScanRequest.Order.NEWEST_FIRST), agentId);

        Set<String> topicNames = new HashSet<>();
        for (var memory : memories) {
            if (memory.subject() == null || !agentId.equals(memory.subject().id())) continue;
            var subject = memory.attributes().get(ExperienceAttributeKeys.SUBJECT);
            if (subject != null && !subject.isBlank()) {
                topicNames.add(subject);
            }
        }

        Set<String> nodeIds = new HashSet<>();
        for (String name : topicNames) {
            // The first matching node this agent may see: a text match over the whole tenant could
            // return another agent's private node, whose id then seeds this agent's entity knowledge.
            // The owner-aware query: other agents' matching nodes do not use up the limit.
            mindMapStore.searchVisibleTo(io.casehub.neocortex.mindmap.MindMapQuery.of(tenantId, 1).withText(name), agentId)
                        .stream()
                        .findFirst()
                        .ifPresent(n -> nodeIds.add(n.id()));
        }

        return nodeIds;
    }

    private RecurringThoughtConfig resolveConfig(EffectiveCognitiveDefaults registry,
                                                  String tenantId, String agentId,
                                                  RecurringThoughtConfig defaultConfig) {
        if (registry == null) return defaultConfig;
        var profile = registry.restingFor(tenantId, agentId);
        return profile.recurringThoughtConfig() != null ? profile.recurringThoughtConfig() : defaultConfig;
    }

    private void emitSignal(String agentId, String tenantId, RecurringThoughtAssessment assessment) {
        double significance = switch (assessment.position()) {
            case FIXATION -> 0.4;
            case OBSESSION -> 0.7;
            case RUMINATION -> 1.0;
            case HEALTHY -> 0.0;
        };

        pendingSignals.add(new AttentionSignal(
                agentId, tenantId, SignalCategory.THOUGHT_RECURRENCE,
                assessment.topicNodeId(), null, significance,
                assessment.position().name() + " on topic " + assessment.topicNodeId()));
    }

    private void emitArtifact(String agentId, String tenantId, RecurringThoughtAssessment assessment) {
        pendingArtifacts.add(new ConsolidationArtifact.RecurringThoughtDetected(
                tenantId, agentId, assessment, clock.instant()));
    }
}
