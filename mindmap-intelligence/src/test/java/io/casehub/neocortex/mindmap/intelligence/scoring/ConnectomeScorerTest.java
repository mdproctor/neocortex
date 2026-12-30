package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.experience.SubThoughtAttributeKeys;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ConnectomeScorerTest {

    private static final String TENANT = "test-tenant";
    private static final Subject SUBJECT = new Subject("agent", "test-agent");
    private static final MemoryDomain EXPERIENCE = new MemoryDomain("experience");
    private static final MemoryDomain RELATIONSHIP = new MemoryDomain("relationship");
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    private InMemoryMemoryStore memoryStore;
    private InMemoryMindMapStore mindMapStore;
    private ScoringContext ctx;
    private ConnectomeScorer scorer;

    @BeforeEach
    void setUp() {
        memoryStore = new InMemoryMemoryStore(PRINCIPAL);
        mindMapStore = new InMemoryMindMapStore();
        ctx = new ScoringContext(mindMapStore, memoryStore, TENANT);
        scorer = new ConnectomeScorer();
    }

    @Test
    void emptyStoresAllNone() {
        var report = scorer.score(ctx, "test");
        assertEquals(15, report.dimensions().size());
        assertEquals(15, report.summary().none());
        assertEquals(0, report.summary().rich());
        assertEquals(0, report.summary().adequate());
        assertEquals(0, report.summary().thin());
        assertEquals(0, report.totalMemories());
        assertEquals(0, report.totalNodes());
    }

    @Test
    void scorerReturnsReportWith15Dimensions() {
        memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "test memory")
                .withPad(0.5, 0.3, 0.2).withAttributes(Map.of("occ-emotions", "joy:0.80")));

        var report = scorer.score(ctx, "test");
        assertEquals(15, report.dimensions().size());
        assertEquals(15, report.summary().total());
        assertEquals(1, report.totalMemories());
    }

    @Test
    void actionTendenciesScoring() {
        for (int i = 0; i < 10; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "mem " + i)
                    .withAttributes(Map.of("action-tendencies",
                            "approach:0.50,avoidance:0.30,agonistic:0.40,being-with:0.60"))
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new ActionTendenciesDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void driveImpactScoring() {
        for (int i = 0; i < 10; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "mem " + i)
                    .withAttributes(Map.of("drive-impact",
                            "curiosity:0.50,competence:0.30,affiliation:0.20"))
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new DriveImpactDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void capsInputsScoring() {
        for (int i = 0; i < 10; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "mem " + i)
                    .withAttributes(Map.of("caps-inputs",
                            "threat:0.50,reward:0.40,social:0.60,novelty:0.35,control:0.45"))
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new CapsInputsDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void goalSystemScoring() {
        var subgraphId = mindMapStore.createSubgraph(new SubgraphInput("Goals", "goal", null), TENANT);
        for (int i = 0; i < 20; i++) {
            mindMapStore.addNode(NodeInput.of("Goal " + i, subgraphId)
                    .withProperties(Map.of("goal_status", i % 2 == 0 ? "active" : "completed")), TENANT);
        }
        for (int i = 0; i < 10; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "mem " + i)
                    .withAttributes(Map.of("goal-impacts", "Goal " + i + ":enables"))
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new GoalSystemDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void relationshipsScoring() {
        var personSubgraphId = mindMapStore.createSubgraph(new SubgraphInput("People", "person", null), TENANT);
        for (int i = 0; i < 6; i++) {
            mindMapStore.addNode(NodeInput.of("Person " + i, personSubgraphId), TENANT);
        }
        for (int i = 0; i < 12; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, RELATIONSHIP, TENANT, "relationship " + i)
                    .withAttributes(Map.of("quality-signal", "POSITIVE")));
        }
        for (int i = 0; i < 4; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, new MemoryDomain("reflection"), TENANT,
                    "Person " + i + " believes X desires Y")
                    .withAttributes(Map.of("relationship_bdi", "true")));
        }
        var score = new RelationshipsDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void cognitiveDistortionsScoring() {
        String[] types = {"all-or-nothing", "catastrophizing", "overgeneralization",
                "mind-reading", "emotional-reasoning"};
        for (int i = 0; i < 10; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "mem " + i)
                    .withAttributes(Map.of("cognitive-distortions",
                            types[i % types.length] + ":0.60"))
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new CognitiveDistortionsDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void subThoughtsScoring() {
        String[][] typeGroups = {
                {"affect-observation", "causal-inference", "evaluative", "self-reflection"},
                {"affect-observation", "causal-inference", "intention", "association"},
                {"evaluative", "self-reflection", "concern", "affect-observation"}
        };
        for (int i = 0; i < 10; i++) {
            String[] types = typeGroups[i % typeGroups.length];
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "mem " + i)
                    .withAttributes(Map.of(
                            SubThoughtAttributeKeys.COUNT, "4",
                            SubThoughtAttributeKeys.type(0), types[0],
                            SubThoughtAttributeKeys.type(1), types[1],
                            SubThoughtAttributeKeys.type(2), types[2],
                            SubThoughtAttributeKeys.type(3), types[3]
                    )).withPad(0.1, 0.0, 0.0));
        }
        var score = new SubThoughtsDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void habituationScoring() {
        for (int i = 0; i < 10; i++) {
            String novelty = i < 3 ? "novel" : i < 6 ? "familiar" : "habituated";
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "mem " + i)
                    .withAttributes(Map.of("habituation-novelty", novelty))
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new HabituationDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void moralReasoningKeywordDetection() {
        for (int i = 0; i < 12; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT,
                    "She felt a deep sense of moral obligation and duty to justice")
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new MoralReasoningDimension().score(ctx);
        assertTrue(score.grade() == RichnessGrade.RICH || score.grade() == RichnessGrade.ADEQUATE);
    }

    @Test
    void defenseMechanismsKeywordDetection() {
        for (int i = 0; i < 5; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT,
                    "She suppressed her anger and channeled it into work through sublimation")
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new DefenseMechanismsDimension().score(ctx);
        assertTrue(score.grade() == RichnessGrade.RICH || score.grade() == RichnessGrade.ADEQUATE);
    }

    @Test
    void theoryOfMindKeywordDetection() {
        for (int i = 0; i < 6; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT,
                    "She believed that he suspected that she misread his intentions")
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new TheoryOfMindDimension().score(ctx);
        assertTrue(score.grade() == RichnessGrade.ADEQUATE || score.grade() == RichnessGrade.RICH);
    }

    @Test
    void culturalContextWithNodes() {
        var conceptSubgraphId = mindMapStore.createSubgraph(new SubgraphInput("Concepts", "concept", null), TENANT);
        for (int i = 0; i < 6; i++) {
            mindMapStore.addNode(NodeInput.of("Concept " + i, conceptSubgraphId), TENANT);
        }
        for (int i = 0; i < 20; i++) {
            memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT,
                    "The cultural tradition and social norm of the era shaped her political movement")
                    .withPad(0.1, 0.0, 0.0));
        }
        var score = new CulturalContextDimension().score(ctx);
        assertEquals(RichnessGrade.RICH, score.grade());
    }

    @Test
    void noneGradeForAllDimensionsWhenNoData() {
        memoryStore.store(MemoryInput.of(SUBJECT, EXPERIENCE, TENANT, "plain text only")
                .withPad(0.0, 0.0, 0.0));

        var report = scorer.score(ctx, "test");
        for (var dim : report.dimensions()) {
            assertEquals(RichnessGrade.NONE, dim.grade(),
                    "Expected NONE for " + dim.dimension() + " but got " + dim.grade());
        }
    }
}
