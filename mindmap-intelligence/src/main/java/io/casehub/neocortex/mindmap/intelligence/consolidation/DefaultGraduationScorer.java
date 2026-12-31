package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.experience.FormativeScoring;
import io.casehub.neocortex.memory.experience.GraduationContext;
import io.casehub.neocortex.memory.experience.GraduationScorer;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

@DefaultBean
@ApplicationScoped
public class DefaultGraduationScorer implements GraduationScorer {

    private final int minCorroboration;
    private final Instance<EffectiveCognitiveDefaults> registryInstance;
    private final double edgeWeight;
    private final double mentionWeight;
    private final int edgeSaturation;
    private final int mentionSaturation;

    @Inject
    DefaultGraduationScorer(Instance<ExperienceConsolidationCdiConfig> config,
                             Instance<EffectiveCognitiveDefaults> registryInstance) {
        var c = config.isResolvable() ? config.get() : null;
        this.minCorroboration  = c != null ? c.minCorroboration()          : 2;
        this.edgeWeight        = c != null ? c.evidenceEdgeWeight()        : 0.5;
        this.mentionWeight     = c != null ? c.evidenceMentionWeight()     : 0.5;
        this.edgeSaturation    = c != null ? c.evidenceEdgeSaturation()    : 5;
        this.mentionSaturation = c != null ? c.evidenceMentionSaturation() : 10;
        this.registryInstance  = registryInstance;
    }

    DefaultGraduationScorer(int minCorroboration, Instance<EffectiveCognitiveDefaults> registryInstance,
                             double edgeWeight, double mentionWeight,
                             int edgeSaturation, int mentionSaturation) {
        this.minCorroboration  = minCorroboration;
        this.registryInstance  = registryInstance;
        this.edgeWeight        = edgeWeight;
        this.mentionWeight     = mentionWeight;
        this.edgeSaturation    = edgeSaturation;
        this.mentionSaturation = mentionSaturation;
    }

    DefaultGraduationScorer(int minCorroboration, Instance<EffectiveCognitiveDefaults> registryInstance) {
        this(minCorroboration, registryInstance, 0.5, 0.5, 5, 10);
    }

    DefaultGraduationScorer(int minCorroboration, double edgeWeight, double mentionWeight,
                             int edgeSaturation, int mentionSaturation) {
        this(minCorroboration, null, edgeWeight, mentionWeight, edgeSaturation, mentionSaturation);
    }

    DefaultGraduationScorer(int minCorroboration) {
        this(minCorroboration, (Instance<EffectiveCognitiveDefaults>) null);
    }

    DefaultGraduationScorer() {
        this(3, (Instance<EffectiveCognitiveDefaults>) null);
    }

    /** Fraction of doubt left after one corroborating observation (heuristic). */
    static final double DOUBT_RETAINED = 0.75;

    // Provenance: engineering choice — structural evidence replaces LLM self-calibration (F12).
    double computeEvidence(int mentionCount, int relationshipCount) {
        double edgeScore = Math.min(1.0, (double) relationshipCount / edgeSaturation);
        double mentionScore = Math.min(1.0, (double) mentionCount / mentionSaturation);
        return edgeWeight * edgeScore + mentionWeight * mentionScore;
    }

    /** Reliability assumed for a memory that carries no confidence: uninformative (0.5). */
    static final double NEUTRAL_CONFIDENCE = 0.5;

    private static double ownConfidence(Memory memory) {
        return memory.confidence() != null ? memory.confidence().value() : NEUTRAL_CONFIDENCE;
    }

    static double expected(double evidence, int n, double rc) {
        return (1.0 - (1.0 - evidence) * Math.pow(DOUBT_RETAINED, n)) * (0.5 + 0.5 * rc);
    }

    /**
     * Scores experience graduation worthiness. Formative memories are exempt from corroboration
     * and capacity modulation: they represent seeded developmental history.
     *
     * <p><b>Evidence.</b> Below {@code minCorroboration} the score is 0 (the corroboration gate).
     * At or above it, structural evidence from entity mention breadth and graph connectivity
     * is combined with corroborating observations via a noisy-OR (Pearl 1988):
     * {@code p = 1 - (1 - evidence) * DOUBT_RETAINED^n}, where {@code evidence} is a weighted
     * combination of normalised mention count and relationship count, and {@code n} is the number
     * of corroborating observations. Each corroboration removes a quarter of remaining doubt.
     * A context count of {@link Integer#MAX_VALUE} marks a memory with no entity to corroborate;
     * it is exempt from the gate and gets no corroboration boost ({@code p = evidence}). When nothing
     * could be counted for it either (no mentions, no relationships), its own confidence stands in, 0.5
     * when it has none: absent evidence is not evidence against it.
     *
     * <p><b>Capacity.</b> Cattell's (1971) investment theory: {@code relationalComplexity} (Halford
     * 1998) scales the quality of what is abstracted from experience by
     * {@code 0.5 + 0.5 * relationalComplexity}.
     *
     * <p>Note: this score flows into BehavioralSynthesisPhase as outcomeIntensity (beta).
     */
    @Override
    public double score(Memory memory, GraduationContext context) {
        if (FormativeScoring.isFormative(memory)) {
            return FormativeScoring.score(memory);
        }

        double evidence = computeEvidence(context.mentionCount(), context.relationshipCount());
        double support;
        if (context.corroboratingCount() == Integer.MAX_VALUE) {
            // No entity: nothing was counted, which is not a count of zero.
            boolean counted = context.mentionCount() > 0 || context.relationshipCount() > 0;
            support = counted ? evidence : ownConfidence(memory);
        } else {
            int effectiveCorroboration = Math.max(context.corroboratingCount(), context.textSimilarityCount());
            if (effectiveCorroboration < minCorroboration) { return 0.0; }
            support = 1.0 - (1.0 - evidence) * Math.pow(DOUBT_RETAINED, effectiveCorroboration);
        }
        double rc = Math.max(0.0, Math.min(1.0, resolveRelationalComplexity(context.tenantId(), context.agentId())));
        return Math.max(0.0, Math.min(1.0, support * (0.5 + 0.5 * rc)));
    }

    private double resolveRelationalComplexity(String tenantId, String agentId) {
        if (agentId == null || registryInstance == null || !registryInstance.isResolvable()) {
            return 1.0;
        }
        var cap = registryInstance.get().restingFor(tenantId, agentId).capacityConfig();
        return cap != null ? cap.relationalComplexityOrDefault() : 1.0;
    }
}
