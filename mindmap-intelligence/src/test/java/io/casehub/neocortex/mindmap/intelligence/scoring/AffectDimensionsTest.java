package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AffectDimensionsTest {

    private static final String TENANT = "test-tenant";
    private static final Subject SUBJECT = new Subject("agent", "test-agent");
    private static final MemoryDomain EXPERIENCE = new MemoryDomain("experience");
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    private InMemoryMemoryStore memoryStore;
    private ScoringContext ctx;

    @BeforeEach
    void setUp() {
        memoryStore = new InMemoryMemoryStore(PRINCIPAL);
        var mindMapStore = new InMemoryMindMapStore();
        ctx = new ScoringContext(mindMapStore, memoryStore, TENANT);
    }

    private void storeExperience(String text, Map<String, String> attrs,
                                  Double pleasure, Double arousal, Double dominance) {
        var input = MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, text)
                .withAttributes(attrs);
        if (pleasure != null) {
            input = input.withPad(pleasure, arousal, dominance);
        }
        memoryStore.store(input);
    }

    // --- Affect ---

    @Test
    void affectNoneWhenNoMemories() {
        var score = new AffectDimension().score(ctx);
        assertEquals(RichnessGrade.NONE, score.grade());
        assertEquals(0, score.evidenceCount());
    }

    @Test
    void affectRichWhenHighCoverage() {
        for (int i = 0; i < 10; i++) {
            storeExperience("memory " + i, Map.of(), 0.5, 0.3, 0.2);
        }
        var score = new AffectDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
        assertEquals(10, score.evidenceCount());
    }

    @Test
    void affectThinWhenLowCoverage() {
        storeExperience("with PAD", Map.of(), 0.5, 0.3, 0.2);
        for (int i = 0; i < 9; i++) {
            storeExperience("no PAD " + i, Map.of(), 0.0, 0.0, 0.0);
        }
        var score = new AffectDimension().score(ctx);
        assertEquals(RichnessGrade.THIN, score.grade());
    }

    @Test
    void affectAdequateAtBoundary() {
        for (int i = 0; i < 4; i++) {
            storeExperience("with PAD " + i, Map.of(), 0.5, 0.3, 0.2);
        }
        for (int i = 0; i < 6; i++) {
            storeExperience("no PAD " + i, Map.of(), 0.0, 0.0, 0.0);
        }
        var score = new AffectDimension().score(ctx);
        assertEquals(RichnessGrade.ADEQUATE, score.grade());
    }

    // --- OCC ---

    @Test
    void occNoneWhenNoAnnotations() {
        storeExperience("plain memory", Map.of(), 0.1, 0.0, 0.0);
        var score = new OccEmotionsDimension().score(ctx);
        assertEquals(RichnessGrade.NONE, score.grade());
    }

    @Test
    void occRichWhenManyTypes() {
        String[] types = {"joy", "distress", "hope", "fear", "pride", "shame",
                "gratitude", "anger", "satisfaction", "disappointment"};
        for (int i = 0; i < 20; i++) {
            String occ = types[i % types.length] + ":0.80";
            storeExperience("memory " + i, Map.of("occ-emotions", occ), 0.1, 0.0, 0.0);
        }
        var score = new OccEmotionsDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
        assertEquals(10, score.evidenceCount());
    }

    @Test
    void occThinWhenFewTypes() {
        for (int i = 0; i < 10; i++) {
            storeExperience("memory " + i, Map.of("occ-emotions", "joy:0.80"), 0.1, 0.0, 0.0);
        }
        var score = new OccEmotionsDimension().score(ctx);
        assertEquals(RichnessGrade.THIN, score.grade());
    }

    // --- SEC ---

    @Test
    void secNoneWhenNoAnnotations() {
        storeExperience("plain memory", Map.of(), 0.1, 0.0, 0.0);
        var score = new SecAppraisalDimension().score(ctx);
        assertEquals(RichnessGrade.NONE, score.grade());
    }

    @Test
    void secRichWhenHighCoverage() {
        for (int i = 0; i < 10; i++) {
            storeExperience("memory " + i, Map.of(
                    "sec-relevance", "0.80",
                    "sec-novelty", "0.60",
                    "sec-urgency", "0.40"
            ), 0.1, 0.0, 0.0);
        }
        var score = new SecAppraisalDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
        assertEquals(10, score.evidenceCount());
    }

    @Test
    void secThinWhenTooFewFields() {
        for (int i = 0; i < 10; i++) {
            storeExperience("memory " + i, Map.of(
                    "sec-relevance", "0.80",
                    "sec-novelty", "0.60"
            ), 0.1, 0.0, 0.0);
        }
        var score = new SecAppraisalDimension().score(ctx);
        assertEquals(RichnessGrade.NONE, score.grade());
    }
}
