package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.CognitiveCapacityConfig;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.cognitive.index.CognitiveDefaults;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.experience.FormativeScoring;
import io.casehub.neocortex.memory.experience.GraduationContext;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.util.TypeLiteral;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Annotation;
import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

class DefaultGraduationScorerCapacityTest {

    private static final String TENANT = "t1";
    private static final String AGENT  = "agent-1";

    private static final int MENTION = 5;
    private static final int RELATIONSHIP = 3;

    @Test
    void capacityModulatesGraduationScore() {
        var scorer  = scorerWithCapacity(0.55);
        var context = new GraduationContext(5, 0, MENTION, RELATIONSHIP, TENANT, AGENT);
        double evidence = new DefaultGraduationScorer(3).computeEvidence(MENTION, RELATIONSHIP);

        double score = scorer.score(memoryWithConfidence(0.8, AGENT), context);

        assertThat(score).isCloseTo(DefaultGraduationScorer.expected(evidence, 5, 0.55), offset(1e-9));
        assertThat(score).isLessThan(scorerWithCapacity(1.0).score(memoryWithConfidence(0.8, AGENT), context));
    }

    @Test
    void fullCapacityPreservesRawScore() {
        var scorer  = scorerWithCapacity(1.0);
        var context = new GraduationContext(5, 0, MENTION, RELATIONSHIP, TENANT, AGENT);
        double evidence = new DefaultGraduationScorer(3).computeEvidence(MENTION, RELATIONSHIP);

        double score = scorer.score(memoryWithConfidence(0.8, AGENT), context);

        assertThat(score).isCloseTo(DefaultGraduationScorer.expected(evidence, 5, 1.0), offset(1e-9));
    }

    @Test
    void nullAgentIdDefaultsToNoModulation() {
        var scorer  = scorerWithCapacity(0.55);
        var context = new GraduationContext(5, 0, MENTION, RELATIONSHIP, TENANT, null);
        double evidence = new DefaultGraduationScorer(3).computeEvidence(MENTION, RELATIONSHIP);

        double score = scorer.score(memoryWithConfidence(0.8, null), context);

        assertThat(score).isCloseTo(DefaultGraduationScorer.expected(evidence, 5, 1.0), offset(1e-9));
    }

    @Test
    void nullRegistryDefaultsToNoModulation() {
        var scorer  = new DefaultGraduationScorer(3, (jakarta.enterprise.inject.Instance<EffectiveCognitiveDefaults>) null);
        var context = new GraduationContext(5, 0, MENTION, RELATIONSHIP, TENANT, AGENT);
        double evidence = scorer.computeEvidence(MENTION, RELATIONSHIP);

        double score = scorer.score(memoryWithConfidence(0.8, AGENT), context);

        assertThat(score).isCloseTo(DefaultGraduationScorer.expected(evidence, 5, 1.0), offset(1e-9));
    }

    @Test
    void formativeMemoriesExemptFromCapacityModulation() {
        var scorer  = scorerWithCapacity(0.55);
        var memory  = formativeMemory();
        var context = new GraduationContext(5, 0, MENTION, RELATIONSHIP, TENANT, AGENT);

        double score = scorer.score(memory, context);

        assertThat(score).isEqualTo(FormativeScoring.score(memory));
    }

    @Test
    void belowCorroborationGateReturnsZeroRegardlessOfCapacity() {
        var scorer  = scorerWithCapacity(1.0);
        var context = new GraduationContext(1, 0, MENTION, RELATIONSHIP, TENANT, AGENT);

        double score = scorer.score(memoryWithConfidence(0.8, AGENT), context);

        assertThat(score).isEqualTo(0.0);
    }

    // --- Calibration: an ordinary corroborated observation with structural evidence graduates at threshold 0.5 ---

    private static final double THRESHOLD = 0.5; // ExperienceConsolidationCdiConfig.threshold() default

    private static Memory observationWithoutConfidence() {
        return new Memory("m2", new Subject("agent", AGENT), new MemoryDomain("experience"), TENANT, null,
                          "saw the courier again", Map.of(), Instant.now(), null, null, null, null, null, Set.of());
    }

    @Test
    void ordinaryCorroboratedObservationGraduatesAtTheLowestDerivedCapacity() {
        var scorer = scorerWithCapacity(0.55);
        double atGate = scorer.score(observationWithoutConfidence(),
                new GraduationContext(3, 0, MENTION, RELATIONSHIP, TENANT, AGENT));
        assertThat(atGate).isGreaterThanOrEqualTo(THRESHOLD);
    }

    @Test
    void ordinaryObservationAtTheDefaultGateOfTwoGraduatesAtTheLowestDerivedCapacity() {
        var capacity = new CognitiveCapacityConfig(0.55, null, null);
        var registry = EffectiveCognitiveDefaults.forTesting(CognitiveDefaults.empty(AGENT).withCapacityConfig(capacity));
        var scorer = new DefaultGraduationScorer(2, stubInstance(registry));
        assertThat(scorer.score(observationWithoutConfidence(),
                new GraduationContext(2, 0, MENTION, RELATIONSHIP, TENANT, AGENT)))
                .isGreaterThanOrEqualTo(THRESHOLD);
        assertThat(scorer.score(observationWithoutConfidence(),
                new GraduationContext(1, 0, MENTION, RELATIONSHIP, TENANT, AGENT)))
                .isLessThan(THRESHOLD);
    }

    @Test
    void ordinaryObservationOneShortOfTheGateDoesNotGraduate() {
        var scorer = scorerWithCapacity(1.0);
        double belowGate = scorer.score(observationWithoutConfidence(),
                new GraduationContext(2, 0, MENTION, RELATIONSHIP, TENANT, AGENT));
        assertThat(belowGate).isLessThan(THRESHOLD);
    }

    @Test
    void moreCorroborationNeverLowersTheScore() {
        var scorer = scorerWithCapacity(0.7);
        double previous = 0.0;
        for (int n = 3; n < 10; n++) {
            double s = scorer.score(observationWithoutConfidence(),
                    new GraduationContext(n, 0, MENTION, RELATIONSHIP, TENANT, AGENT));
            assertThat(s).isGreaterThanOrEqualTo(previous).isLessThanOrEqualTo(1.0);
            previous = s;
        }
    }

    @Test
    void gateExemptMemoriesGetNoCorroborationBonus() {
        var scorer = new DefaultGraduationScorer(3, (jakarta.enterprise.inject.Instance<EffectiveCognitiveDefaults>) null);
        double evidence = scorer.computeEvidence(MENTION, RELATIONSHIP);
        assertThat(scorer.score(memoryWithConfidence(0.3, AGENT),
                new GraduationContext(Integer.MAX_VALUE, 0, MENTION, RELATIONSHIP, TENANT, AGENT)))
                .isCloseTo(evidence, offset(1e-9));
    }

    private DefaultGraduationScorer scorerWithCapacity(double relationalComplexity) {
        var capacity = new CognitiveCapacityConfig(relationalComplexity, null, null);
        var defaults = CognitiveDefaults.empty(AGENT).withCapacityConfig(capacity);
        var registry = EffectiveCognitiveDefaults.forTesting(defaults);
        return new DefaultGraduationScorer(3, stubInstance(registry));
    }

    @SuppressWarnings("unchecked")
    private static Instance<EffectiveCognitiveDefaults> stubInstance(EffectiveCognitiveDefaults registry) {
        return new Instance<>() {
            @Override public EffectiveCognitiveDefaults get() { return registry; }
            @Override public boolean isResolvable() { return true; }
            @Override public boolean isAmbiguous() { return false; }
            @Override public boolean isUnsatisfied() { return false; }
            @Override public void destroy(EffectiveCognitiveDefaults instance) {}
            @Override public Handle<EffectiveCognitiveDefaults> getHandle() { return null; }
            @Override public Iterable<? extends Handle<EffectiveCognitiveDefaults>> handles() { return null; }
            @Override public Instance<EffectiveCognitiveDefaults> select(Annotation... qualifiers) { return this; }
            @Override public <U extends EffectiveCognitiveDefaults> Instance<U> select(Class<U> subtype, Annotation... qualifiers) { return null; }
            @Override public <U extends EffectiveCognitiveDefaults> Instance<U> select(TypeLiteral<U> subtype, Annotation... qualifiers) { return null; }
            @Override public Iterator<EffectiveCognitiveDefaults> iterator() { return java.util.List.of(registry).iterator(); }
        };
    }

    private static Memory memoryWithConfidence(double value, String agentId) {
        return new Memory("m1",
                          agentId != null ? new Subject("agent", agentId) : null,
                          new MemoryDomain("experience"), TENANT, null,
                          "some experience", Map.of(), Instant.now(),
                          new Confidence(ConfidenceOrigin.STATED, value, null),
                          null, null, null, null, Set.of());
    }

    private static Memory formativeMemory() {
        return new Memory("m-f",
                          new Subject("agent", AGENT),
                          new MemoryDomain("experience"), TENANT, null,
                          "formative event", Map.of("event-type", "formative"), Instant.now(),
                          new Confidence(ConfidenceOrigin.STATED, 0.8, null),
                          null, null, null, null, Set.of());
    }
}
