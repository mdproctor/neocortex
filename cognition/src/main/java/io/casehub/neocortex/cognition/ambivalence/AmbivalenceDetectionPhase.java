package io.casehub.neocortex.cognition.ambivalence;

import io.casehub.neocortex.cognition.dissonance.TensionSnapshot;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationPhase;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class AmbivalenceDetectionPhase implements ConsolidationPhase {
    record AffectSignal(String sourceNodeId, double pleasure, double arousal,
                        double dominance, double confidenceValue) {}


    private final MindMapStore store;
    private final AmbivalenceDetectionConfig config;
    private final ConcurrentHashMap<String, List<TensionSnapshot>> cache = new ConcurrentHashMap<>();

    public AmbivalenceDetectionPhase(MindMapStore store, AmbivalenceDetectionConfig config) {
        this.store = store;
        this.config = config;
    }

    @Override
    public String name() { return "ambivalence-detection"; }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (!config.enabled()) {return;}

        cache.clear();

        var subgraphs = store.listSubgraphs(tenantId);
        var cognitiveSubgraphs = subgraphs.stream()
                                          .filter(sg -> SubgraphTypes.COGNITIVE.equals(sg.type()))
                                          .toList();
        if (cognitiveSubgraphs.isEmpty()) {return;}

        var stancesByAgent = new LinkedHashMap<String, List<MindMapNode>>();

        for (var sg : cognitiveSubgraphs) {
            for (var node : store.nodesIn(sg.id(), tenantId)) {
                if (!node.traits().contains(StanceConstants.STANCE_TRAIT)) continue;
                if (StanceConstants.SOURCE_EMERGENT.equals(
                        node.property(StanceConstants.AMBIVALENCE_SOURCE_PROP).orElse(null))) continue;
                var agentId = node.property("agent-id").orElse(null);
                if (agentId == null) continue;
                stancesByAgent.computeIfAbsent(agentId, k -> new ArrayList<>()).add(node);
            }
        }

        var authoredSubjectIds = new HashSet<String>();
        for (var entry : stancesByAgent.entrySet()) {
            var agentId = entry.getKey();
            var stances = entry.getValue();
            for (var stance : stances) {
                var subjectId = stance.property(StanceConstants.SUBJECT_ID_PROP).orElse(null);
                if (subjectId != null
                    && StanceConstants.SOURCE_AUTHORED.equals(
                        stance.property(StanceConstants.AMBIVALENCE_SOURCE_PROP).orElse(null))) {
                    authoredSubjectIds.add(subjectId + ":" + agentId);
                }
            }
            var snapshots = detectAmbivalence(stances);
            var cacheKey  = agentId + ":" + tenantId;
            if (!snapshots.isEmpty()) {
                cache.put(cacheKey, snapshots);
            }
        }

        var activeEmergentKeys = detectEmergentAmbivalence(tenantId, cognitiveSubgraphs, authoredSubjectIds);
        decayConvergedEmergentStances(tenantId, activeEmergentKeys, authoredSubjectIds);
    }

    public List<TensionSnapshot> cachedAmbivalenceSnapshots(String agentId, String tenantId) {
        return cache.getOrDefault(agentId + ":" + tenantId, List.of());
    }

    public AmbivalenceDetectionConfig config() { return config; }

    private List<TensionSnapshot> detectAmbivalence(List<MindMapNode> stances) {
        var bySubject = new LinkedHashMap<String, Map<String, MindMapNode>>();
        for (var stance : stances) {
            var subjectId = stance.property(StanceConstants.SUBJECT_ID_PROP).orElse(null);
            if (subjectId == null) continue;

            String direction = stance.traits().contains(StanceConstants.APPROACH_TRAIT)
                    ? StanceConstants.APPROACH_TRAIT
                    : stance.traits().contains(StanceConstants.AVOIDANCE_TRAIT)
                        ? StanceConstants.AVOIDANCE_TRAIT
                        : null;
            if (direction == null) continue;

            bySubject.computeIfAbsent(subjectId, k -> new LinkedHashMap<>())
                     .put(direction, stance);
        }

        var snapshots = new ArrayList<TensionSnapshot>();
        for (var subjectEntry : bySubject.entrySet()) {
            var directions = subjectEntry.getValue();
            var approach = directions.get(StanceConstants.APPROACH_TRAIT);
            var avoidance = directions.get(StanceConstants.AVOIDANCE_TRAIT);
            if (approach == null || avoidance == null) continue;

            double approachIntensity = AmbivalenceComputation.intensity(
                    approach.pleasure(), approach.arousal(), approach.dominance());
            double avoidanceIntensity = AmbivalenceComputation.intensity(
                    avoidance.pleasure(), avoidance.arousal(), avoidance.dominance());
            double strength = AmbivalenceComputation.griffinAmbivalence(
                    approachIntensity, avoidanceIntensity);

            if (strength < config.minimumSignalThreshold()) continue;

            String subjectName = approach.property(StanceConstants.SUBJECT_NAME_PROP)
                    .orElse(subjectEntry.getKey());

            snapshots.add(new TensionSnapshot(
                null,
                AmbivalencePromptSection.TENSION_TYPE,
                approach.id(), avoidance.id(),
                approach.property("description").orElse(approach.name()),
                avoidance.property("description").orElse(avoidance.name()),
                strength,
                "Approach/avoidance ambivalence toward " + subjectName,
                Map.of(), Map.of()
            ));
        }

        return snapshots;
    }

    Set<String> detectEmergentAmbivalence(String tenantId,
                                   List<MindMapSubgraph> cognitiveSubgraphs,
                                   Set<String> authoredSubjectIds) {
        var entitySignals = new LinkedHashMap<String, List<AffectSignal>>();
        var entityNames   = new LinkedHashMap<String, String>();

        for (var sg : cognitiveSubgraphs) {
            for (var node : store.nodesIn(sg.id(), tenantId)) {
                if (node.traits().contains(StanceConstants.STANCE_TRAIT)) {continue;}
                if (node.pleasure() == null) {continue;}
                var agentId = node.property("agent-id").orElse(null);
                if (agentId == null) {continue;}

                for (var edge : store.neighbors(node.id(), tenantId)) {
                    String entityId = edge.sourceNodeId().equals(node.id())
                                      ? edge.targetNodeId() : edge.sourceNodeId();
                    String entityKey = entityId + ":" + agentId;
                    if (authoredSubjectIds.contains(entityKey)) {continue;}

                    entitySignals.computeIfAbsent(entityKey, k -> new ArrayList<>())
                                 .add(new AffectSignal(node.id(), node.pleasure(),
                                                       node.arousal() != null ? node.arousal() : 0,
                                                       node.dominance() != null ? node.dominance() : 0,
                                                       node.confidence() != null ? node.confidence().value() : 0.5));

                    if (!entityNames.containsKey(entityKey)) {
                        var entity = store.getNode(entityId, tenantId);
                        if (entity != null) {entityNames.put(entityKey, entity.name());}
                    }
                }
            }
        }

        var activeEmergentKeys = new HashSet<String>();

        for (var entry : entitySignals.entrySet()) {
            var parts      = entry.getKey().split(":", 2);
            var entityId   = parts[0];
            var agentId    = parts[1];
            var signals    = entry.getValue();
            var entityName = entityNames.getOrDefault(entry.getKey(), entityId);

            var approach  = signals.stream().filter(s -> s.pleasure() > 0).toList();
            var avoidance = signals.stream().filter(s -> s.pleasure() < 0).toList();
            if (approach.isEmpty() || avoidance.isEmpty()) {continue;}

            double[] approachPad  = aggregatePad(approach);
            double[] avoidancePad = aggregatePad(avoidance);
            double approachIntensity = AmbivalenceComputation.intensity(
                    approachPad[0], approachPad[1], approachPad[2]);
            double avoidanceIntensity = AmbivalenceComputation.intensity(
                    avoidancePad[0], avoidancePad[1], avoidancePad[2]);

            if (approachIntensity < config.minimumSignalThreshold()
                || avoidanceIntensity < config.minimumSignalThreshold()) {continue;}

            activeEmergentKeys.add(entry.getKey());

            createOrUpdateEmergentStances(tenantId, entityId, agentId, entityName,
                                          approachPad, avoidancePad, approach, avoidance, cognitiveSubgraphs.getFirst().id());

            double strength = AmbivalenceComputation.griffinAmbivalence(
                    approachIntensity, avoidanceIntensity);
            if (strength < config.minimumSignalThreshold()) {continue;}

            var cacheKey = agentId + ":" + tenantId;
            cache.computeIfAbsent(cacheKey, k -> new ArrayList<>()).add(new TensionSnapshot(
                    null, AmbivalencePromptSection.TENSION_TYPE,
                    entityId, entityId,
                    "Emergent approach evaluation of " + entityName,
                    "Emergent avoidance evaluation of " + entityName,
                    strength,
                    "Approach/avoidance ambivalence toward " + entityName,
                    Map.of(), Map.of()));
        }

        return activeEmergentKeys;
    }

    private void decayConvergedEmergentStances(String tenantId,
                                               Set<String> activeEmergentKeys, Set<String> authoredSubjectIds) {
        var allEmergent = store.search(MindMapQuery.of(tenantId, 500)
                                                   .withTraits(Set.of(StanceConstants.STANCE_TRAIT))
                                                   .withPropertyFilter(StanceConstants.AMBIVALENCE_SOURCE_PROP,
                                                                       StanceConstants.SOURCE_EMERGENT));

        for (var stance : allEmergent) {
            var subjectId = stance.property(StanceConstants.SUBJECT_ID_PROP).orElse(null);
            var agentId   = stance.property("agent-id").orElse(null);
            if (subjectId == null || agentId == null) {continue;}

            String entityKey = subjectId + ":" + agentId;
            if (authoredSubjectIds.contains(entityKey)) {
                String direction = stance.traits().contains(StanceConstants.APPROACH_TRAIT)
                                   ? "approach" : "avoidance";
                store.supersede(stance.id(), stance.id(),
                                "Authored stance takes precedence over emergent " + direction, tenantId);
                continue;
            }
            if (activeEmergentKeys.contains(entityKey)) {continue;}

            String direction = stance.traits().contains(StanceConstants.APPROACH_TRAIT)
                               ? "approach" : "avoidance";
            store.supersede(stance.id(), stance.id(),
                            "Emergent " + direction + " signals converged", tenantId);
        }
    }


    private double[] aggregatePad(List<AffectSignal> signals) {
        double totalWeight = 0;
        double p           = 0, a = 0, d = 0;
        for (var s : signals) {
            totalWeight += s.confidenceValue();
            p += s.pleasure() * s.confidenceValue();
            a += s.arousal() * s.confidenceValue();
            d += s.dominance() * s.confidenceValue();
        }
        if (totalWeight == 0) {return new double[]{0, 0, 0};}
        return new double[]{p / totalWeight, a / totalWeight, d / totalWeight};
    }

    private void createOrUpdateEmergentStances(String tenantId, String entityId,
                                               String agentId, String entityName, double[] approachPad, double[] avoidancePad,
                                               List<AffectSignal> approachSignals, List<AffectSignal> avoidanceSignals,
                                               String subgraphId) {
        var existing = store.search(MindMapQuery.of(tenantId, 10)
                                                .withTraits(Set.of(StanceConstants.STANCE_TRAIT))
                                                .withPropertyFilter(StanceConstants.AMBIVALENCE_SOURCE_PROP, StanceConstants.SOURCE_EMERGENT)
                                                .withPropertyFilter(StanceConstants.SUBJECT_ID_PROP, entityId)
                                                .withPropertyFilter("agent-id", agentId)
                                                .withIncludeSuperseded(true));

        MindMapNode existingApproach = null, existingAvoidance = null;
        for (var node : existing) {
            if (node.traits().contains(StanceConstants.APPROACH_TRAIT)) {existingApproach = node;}
            if (node.traits().contains(StanceConstants.AVOIDANCE_TRAIT)) {existingAvoidance = node;}
        }

        if (existingApproach != null) {
            var status = store.getSupersessionStatus(existingApproach.id(), tenantId);
            if (status.superseded()) {store.reinstate(existingApproach.id(), tenantId);}
            store.updateNode(existingApproach.id(), NodeUpdate.empty()
                                                              .withPad(approachPad[0], approachPad[1], approachPad[2])
                                                              .withPropertiesToSet(Map.of("source-node-ids",
                                                                                          approachSignals.stream().map(AffectSignal::sourceNodeId)
                                                                                                         .collect(Collectors.joining(",")))),
                             tenantId);
        } else {
            createEmergentStance(tenantId, subgraphId, entityId, agentId, entityName,
                                 StanceConstants.APPROACH_TRAIT, "Emergent approach evaluation of " + entityName,
                                 approachPad, approachSignals);
        }

        if (existingAvoidance != null) {
            var status = store.getSupersessionStatus(existingAvoidance.id(), tenantId);
            if (status.superseded()) {store.reinstate(existingAvoidance.id(), tenantId);}
            store.updateNode(existingAvoidance.id(), NodeUpdate.empty()
                                                               .withPad(avoidancePad[0], avoidancePad[1], avoidancePad[2])
                                                               .withPropertiesToSet(Map.of("source-node-ids",
                                                                                           avoidanceSignals.stream().map(AffectSignal::sourceNodeId)
                                                                                                           .collect(Collectors.joining(",")))),
                             tenantId);
        } else {
            createEmergentStance(tenantId, subgraphId, entityId, agentId, entityName,
                                 StanceConstants.AVOIDANCE_TRAIT, "Emergent avoidance evaluation of " + entityName,
                                 avoidancePad, avoidanceSignals);
        }
    }


    private void createEmergentStance(String tenantId, String subgraphId,
                                      String entityId, String agentId, String entityName,
                                      String directionTrait, String description,
                                      double[] pad, List<AffectSignal> signals) {
        double minConfidence = signals.stream()
                                      .mapToDouble(AffectSignal::confidenceValue).min().orElse(0.5);
        var props = Map.of(
                StanceConstants.SUBJECT_ID_PROP, entityId,
                StanceConstants.SUBJECT_NAME_PROP, entityName,
                "description", description,
                "agent-id", agentId,
                StanceConstants.AMBIVALENCE_SOURCE_PROP, StanceConstants.SOURCE_EMERGENT,
                "source-node-ids", signals.stream().map(AffectSignal::sourceNodeId)
                                          .collect(Collectors.joining(",")));
        String stanceId = store.addNode(
                NodeInput.of(description, subgraphId)
                         .withTraits(Set.of(StanceConstants.STANCE_TRAIT, directionTrait))
                         .withPad(pad[0], pad[1], pad[2])
                         .withConfidence(Confidence.inferred(minConfidence, Instant.now()))
                         .withProvenance("emergent-detection")
                         .withProperties(props),
                tenantId);
        store.addEdge(EdgeInput.of(stanceId, entityId, StanceConstants.EVALUATES_EDGE)
                               .withProvenance("emergent-detection"), tenantId);
    }


}
