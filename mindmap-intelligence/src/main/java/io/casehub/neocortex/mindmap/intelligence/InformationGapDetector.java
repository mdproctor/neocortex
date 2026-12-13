package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.SchemaField;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import jakarta.enterprise.context.Dependent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Detects information gaps in the MindMap knowledge graph using
 * Loewenstein's (1994) information-gap theory: curiosity arises when one knows something
 * about a thing but not everything, and is absent at both extremes.
 *
 * <p>Gap intensity = partial knowledge × salience × goal boost:
 * <ul>
 *   <li><b>Partial knowledge</b> is the larger of two terms. The structural term is the
 *       binary entropy of the share of the node's expected structure that is known: the
 *       name plus the expected fields of its type that are filled, against those that are
 *       missing and the node's open questions. Expected fields are the type's required
 *       fields (weight 1) and fields that schema discovery found on peers of the same type
 *       (weight 0.5); optional Java trait accessors are not expectations. The uncertainty term
 *       is the binary entropy of the node's confidence, scaled by 0.5, because confidence
 *       mostly reflects provenance (stated / inferred / speculated defaults), not a felt gap.
 *       Both weights are design heuristics.</li>
 *   <li><b>Salience</b> is the attention weight of Golman &amp; Loewenstein (2016), here from
 *       connectivity: {@code 0.3 + 0.7 · min(1, ln(1+edges)/ln 11)} (0.3 is a heuristic floor). A gap the agent has no
 *       context for is not felt (Loewenstein 1994: one must know what one does not know).</li>
 *   <li><b>Goal boost</b> {@code 1 + goalRelevance}: gaps on the way to a goal matter more.</li>
 * </ul>
 */
@Dependent
public class InformationGapDetector {

    static final double LOW_CONFIDENCE_FLOOR = 0.1;
    static final double HIGH_CONFIDENCE_CEILING = 0.85;
    static final double TIP_OF_TONGUE_CONFIDENCE = 0.6;
    static final int TIP_OF_TONGUE_MIN_EDGES = 4;
    static final int MAX_GOAL_DEPTH = 3;
    private static final double MIN_GAP_INTENSITY = 0.1;
    /** Heuristic: confidence entropy counts half, since confidence is mostly provenance. */
    static final double CONFIDENCE_ENTROPY_WEIGHT = 0.5;
    /** Heuristic: salience of a gap with no connections to the rest of the graph. */
    static final double SALIENCE_FLOOR = 0.3;
    /** Heuristic weights of expected fields. */
    static final double REQUIRED_FIELD_WEIGHT = 1.0;
    static final double DISCOVERED_FIELD_WEIGHT = 0.5;
    /** Property values that mark an open question. */
    static final Set<String> OPEN_QUESTION_VALUES = Set.of("?", "unknown", "tbd", "unclear");
    /** Comma-separated list of open questions about the node. */
    public static final String OPEN_QUESTIONS_PROPERTY = "open-questions";
    private static final Set<String> ENTITY_TYPES = Set.of(
            SubgraphTypes.PERSON,
            SubgraphTypes.PROJECT,
            SubgraphTypes.RESEARCH_AREA,
            SubgraphTypes.ORGANISATION,
            SubgraphTypes.CONCEPT,
            SubgraphTypes.GENERAL,
            SubgraphTypes.GOAL,
            SubgraphTypes.ACTIVITY,
            SubgraphTypes.PLACE,
            SubgraphTypes.CULTURAL);

    private final MindMapStore store;
    private final @Nullable TypeRegistry typeRegistry;

    public InformationGapDetector(MindMapStore store) {
        this(store, (TypeRegistry) null);
    }

    public InformationGapDetector(MindMapStore store, @Nullable TypeRegistry typeRegistry) {
        this.store = store;
        this.typeRegistry = typeRegistry;
    }

    @jakarta.inject.Inject
    InformationGapDetector(MindMapStore store, jakarta.enterprise.inject.Instance<TypeRegistry> typeRegistry) {
        this(store, typeRegistry.isResolvable() ? typeRegistry.get() : null);
    }

    /**
     * Scan the knowledge graph for information gaps, sorted by intensity descending.
     *
     * @param tenantId         tenant scope
     * @param activeGoalNodeIds node IDs of active goals (edges to these boost gap score), or null
     * @return gap scores sorted by intensity descending, filtered to >= 0.1
     */
    public List<InformationGapScore> detectGaps(String tenantId,
                                                 @Nullable Set<String> activeGoalNodeIds) {
        var subgraphs = store.listSubgraphs(tenantId);
        if (subgraphs.isEmpty()) return List.of();

        var gaps = new ArrayList<InformationGapScore>();
        var schemaCache = new java.util.HashMap<String, Map<String, Double>>();

        for (MindMapSubgraph sg : subgraphs) {
            if (!ENTITY_TYPES.contains(sg.type())) continue;

            var nodes = store.search(MindMapQuery.of(tenantId, 2000)
                    .withSubgraphId(sg.id()));

            for (MindMapNode node : nodes) {
                var score = scoreNode(node, tenantId, activeGoalNodeIds, schemaCache);
                if (score != null && score.gapIntensity() >= MIN_GAP_INTENSITY) {
                    gaps.add(score);
                }
            }
        }

        gaps.sort(Comparator.comparingDouble(InformationGapScore::gapIntensity).reversed());
        return List.copyOf(gaps);
    }

    @Nullable
    private InformationGapScore scoreNode(MindMapNode node, String tenantId,
                                           @Nullable Set<String> goalNodeIds,
                                           Map<String, Map<String, Double>> schemaCache) {
        double confidence = node.confidence() != null ? node.confidence().value() : 0.5;

        Structure structure = structureOf(node, tenantId, schemaCache);
        boolean structurallyOpen = structure.unknownMass() > 0.0;
        if (confidence >= HIGH_CONFIDENCE_CEILING && !structurallyOpen) return null;

        List<MindMapEdge> edges = store.neighbors(node.id(), tenantId);
        int edgeCount = edges.size();

        // Loewenstein: no curiosity when you don't know what you don't know
        if (confidence < LOW_CONFIDENCE_FLOOR && edgeCount == 0) return null;

        double completeness = structure.schemaKnown()
                ? structure.knownMass() / (structure.knownMass() + structure.unknownMass())
                : Math.max(0.0, Math.min(1.0, confidence));
        double structuralTerm = structurallyOpen ? computeEntropy(completeness) : 0.0;
        double uncertaintyTerm = confidence < HIGH_CONFIDENCE_CEILING
                ? CONFIDENCE_ENTROPY_WEIGHT * computeEntropy(confidence) : 0.0;
        double partialKnowledge = Math.max(structuralTerm, uncertaintyTerm);

        double attentionWeight = Math.min(1.0, Math.log1p(edgeCount) / Math.log1p(10));
        double salience = SALIENCE_FLOOR + (1.0 - SALIENCE_FLOOR) * attentionWeight;
        double gapIntensity = Math.min(1.0, partialKnowledge * salience);

        InformationGapScore.GapType gapType = classifyGap(confidence, completeness, edgeCount);
        double goalRelevance = computeGoalRelevance(node, tenantId, goalNodeIds);

        if (goalRelevance > 0.0) {
            gapIntensity = Math.min(1.0, gapIntensity * (1 + goalRelevance));
        }

        return new InformationGapScore(
                node.id(), node.name(),
                node.subgraphType() != null ? node.subgraphType() : "unknown",
                gapIntensity, partialKnowledge, edgeCount, confidence, gapType, goalRelevance,
                completeness, structure.unanswered());
    }

    /**
     * @param knownMass    weight of what is known: the name plus filled expected fields
     * @param unknownMass  weight of what is expected but missing, plus open questions
     * @param unanswered   count of missing expected fields and open questions
     * @param schemaKnown  whether the node has any expectations (schema fields or questions)
     */
    private record Structure(double knownMass, double unknownMass, int unanswered, boolean schemaKnown) {}

    private Structure structureOf(MindMapNode node, String tenantId,
                                  Map<String, Map<String, Double>> expectationCache) {
        Map<String, String> props = node.properties();
        double known = 1.0; // the node's name: something is known about it
        double unknown = 0.0;
        int unanswered = 0;
        boolean expectations = false;

        Map<String, Double> expected = expectationsFor(node, tenantId, expectationCache);
        for (var field : expected.entrySet()) {
            expectations = true;
            String value = props.get(field.getKey());
            if (value == null || value.isBlank() || isOpenQuestion(value)) {
                unknown += field.getValue();
                unanswered++;
            } else {
                known += field.getValue();
            }
        }

        for (var entry : props.entrySet()) {
            if (expected.containsKey(entry.getKey())) continue;
            if (OPEN_QUESTIONS_PROPERTY.equals(entry.getKey())) {
                for (String q : entry.getValue().split(",")) {
                    if (!q.isBlank()) {unknown += REQUIRED_FIELD_WEIGHT; unanswered++; expectations = true;}
                }
            } else if (isOpenQuestion(entry.getValue())) {
                unknown += REQUIRED_FIELD_WEIGHT;
                unanswered++;
                expectations = true;
            }
        }
        return new Structure(known, unknown, unanswered, expectations);
    }

    /**
     * Expected fields of the node's type with their weights: required fields, and fields that
     * schema discovery observed on peers of the same type. Optional Java trait accessors are
     * capabilities, not expectations, and weigh nothing.
     */
    private Map<String, Double> expectationsFor(MindMapNode node, String tenantId,
                                                Map<String, Map<String, Double>> cache) {
        if (typeRegistry == null) return Map.of();
        String type = node.property("cognitiveKind").orElse(node.subgraphType());
        if (type == null) return Map.of();
        return cache.computeIfAbsent(type, t -> {
            try {
                Map<String, SchemaField> schema = typeRegistry.schemaFor(t, tenantId);
                Map<String, String> sources = typeRegistry.schemaSources(t, tenantId);
                var weights = new java.util.LinkedHashMap<String, Double>();
                schema.forEach((name, f) -> {
                    if (f.required()) {
                        weights.put(name, REQUIRED_FIELD_WEIGHT);
                    } else if ("discovered".equals(sources.get(name))) {
                        weights.put(name, DISCOVERED_FIELD_WEIGHT);
                    }
                });
                return weights;
            } catch (Exception e) {
                return Map.of();
            }
        });
    }

    private static boolean isOpenQuestion(String value) {
        return OPEN_QUESTION_VALUES.contains(value.strip().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Binary entropy H(p) = -p*log2(p) - (1-p)*log2(1-p).
     * Maximum at p=0.5, zero at p=0 and p=1.
     */
    public static double computeEntropy(double confidence) {
        if (confidence <= 0.0 || confidence >= 1.0) return 0.0;
        return -(confidence * log2(confidence) + (1 - confidence) * log2(1 - confidence));
    }

    private InformationGapScore.GapType classifyGap(double confidence, double completeness, int edgeCount) {
        // Knowledge is the structural completeness (equal to confidence when there is no schema).
        if (completeness >= TIP_OF_TONGUE_CONFIDENCE
            && edgeCount >= TIP_OF_TONGUE_MIN_EDGES) {
            return InformationGapScore.GapType.TIP_OF_TONGUE;
        }
        if (confidence < LOW_CONFIDENCE_FLOOR && edgeCount > 0) {
            return InformationGapScore.GapType.CONNECTED_UNKNOWN;
        }
        return InformationGapScore.GapType.PARTIAL_KNOWLEDGE;
    }

    private double computeGoalRelevance(MindMapNode node, String tenantId,
                                         @Nullable Set<String> goalNodeIds) {
        if (goalNodeIds == null || goalNodeIds.isEmpty()) return 0.0;
        if (goalNodeIds.contains(node.id())) return 1.0;

        Set<String> visited = new HashSet<>();
        visited.add(node.id());
        Set<String> currentLevel = Set.of(node.id());

        for (int depth = 1; depth <= MAX_GOAL_DEPTH; depth++) {
            Set<String> nextLevel = new HashSet<>();
            for (String nodeId : currentLevel) {
                List<MindMapEdge> edges = store.neighbors(nodeId, tenantId);
                for (MindMapEdge edge : edges) {
                    String neighbor = edge.sourceNodeId().equals(nodeId)
                            ? edge.targetNodeId() : edge.sourceNodeId();
                    if (goalNodeIds.contains(neighbor)) {
                        return switch (depth) {
                            case 1 -> 1.0;
                            case 2 -> 0.7;
                            case 3 -> 0.4;
                            default -> 0.0;
                        };
                    }
                    if (visited.add(neighbor)) nextLevel.add(neighbor);
                }
            }
            currentLevel = nextLevel;
            if (currentLevel.isEmpty()) break;
        }
        return 0.0;
    }

    private static double log2(double x) {
        return Math.log(x) / Math.log(2);
    }
}
