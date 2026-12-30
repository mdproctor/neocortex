package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TrajectorySynthesisPhaseTest {

    private InMemoryMemoryStore memoryStore;
    private InMemoryMindMapStore mindMapStore;
    private static final String TENANT = "t1";
    private static final Subject SUBJECT = Subject.of("person", "darwin");

    private final CurrentPrincipal principal = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    @BeforeEach
    void setUp() {
        memoryStore = new InMemoryMemoryStore(principal);
        mindMapStore = new InMemoryMindMapStore();
    }

    @Test
    void nameIsTrajectory() {
        var phase = makePhase(TrajectorySynthesisConfig.defaults());
        assertThat(phase.name()).isEqualTo("trajectory-synthesis");
    }

    @Test
    void noMemoriesProducesNoTrajectories() {
        var phase = makePhase(TrajectorySynthesisConfig.defaults());
        phase.beginTick();
        phase.run(TENANT, List.of());
        assertThat(phase.lastStoredCount()).isZero();
        assertThat(trajectoryMemories()).isEmpty();
    }

    @Test
    void affectPadExtractsFromPadFields() {
        storeExperience("Observation about Darwin in 1830s", Map.of("period", "1830s", "subject", "darwin"),
                0.3, 0.5, 0.4);
        storeExperience("Observation about Darwin in 1840s", Map.of("period", "1840s", "subject", "darwin"),
                0.6, 0.7, 0.6);
        storeExperience("Observation about Darwin in 1850s", Map.of("period", "1850s", "subject", "darwin"),
                0.8, 0.9, 0.8);

        var phase = makePhase(singleType("affect-pad"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isEqualTo(1);
        var trajectories = trajectoryMemories();
        assertThat(trajectories).hasSize(1);
        assertThat(trajectories.getFirst().attributes().get("trajectory-type")).isEqualTo("affect-pad");
        assertThat(trajectories.getFirst().attributes().get("pleasure-trend")).isEqualTo("increasing");
    }

    @Test
    void habituationExtractsFromAttributes() {
        storeExperience("Novelty observation 1830s", Map.of(
                "period", "1830s", "subject", "barnacles",
                "habituation-novelty", "0.9", "habituation-score", "0.1"));
        storeExperience("Novelty observation 1850s", Map.of(
                "period", "1850s", "subject", "barnacles",
                "habituation-novelty", "0.3", "habituation-score", "0.7"));

        var phase = makePhase(singleType("habituation"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isEqualTo(1);
        var traj = trajectoryMemories().getFirst();
        assertThat(traj.attributes().get("trajectory-type")).isEqualTo("habituation");
        assertThat(traj.attributes().get("trend")).isEqualTo("decreasing");
    }

    @Test
    void driveExtractsFromDriveImpact() {
        storeExperience("Drive observation 1830s", Map.of(
                "period", "1830s", "drive-impact", "curiosity:0.3,achievement:0.2"));
        storeExperience("Drive observation 1850s", Map.of(
                "period", "1850s", "drive-impact", "curiosity:0.8,achievement:0.7"));

        var phase = makePhase(singleType("drive"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isEqualTo(2);
        var trajectories = trajectoryMemories();
        assertThat(trajectories).extracting(m -> m.attributes().get("drive-name"))
                .containsExactlyInAnyOrder("curiosity", "achievement");
    }

    @Test
    void defensePatternsExtractsFromKeywords() {
        storeExperience("Darwin used sublimation to channel his anxiety in the 1830s",
                Map.of("period", "1830s"));
        storeExperience("Further sublimation observed during the 1850s",
                Map.of("period", "1850s"));

        var phase = makePhase(singleType("defense-patterns"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isEqualTo(1);
        var traj = trajectoryMemories().getFirst();
        assertThat(traj.attributes().get("trajectory-type")).isEqualTo("defense-patterns");
        assertThat(traj.attributes().get("mechanism")).isEqualTo("sublimation");
    }

    @Test
    void beliefEvolutionExtractsFromAttributes() {
        storeExperience("Belief about species", Map.of(
                "period", "1830s", "belief-text", "Species are mutable",
                "belief-confidence", "0.3", "belief-direction", "revised"));
        storeExperience("Belief about species later", Map.of(
                "period", "1850s", "belief-text", "Species are mutable",
                "belief-confidence", "0.9", "belief-direction", "reinforced"));

        var phase = makePhase(singleType("belief-evolution"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isEqualTo(1);
        var traj = trajectoryMemories().getFirst();
        assertThat(traj.attributes().get("trajectory-type")).isEqualTo("belief-evolution");
        assertThat(traj.attributes().get("trend")).isEqualTo("increasing");
    }

    @Test
    void relationshipExtractsFromQualitySignal() {
        storeExperience("Interaction with Hooker", Map.of(
                "period", "1840s", "subject", "Hooker",
                "quality-signal", "0.3", "trust-trajectory", "0.2"));
        storeExperience("Later interaction with Hooker", Map.of(
                "period", "1860s", "subject", "Hooker",
                "quality-signal", "0.8", "trust-trajectory", "0.9"));

        var phase = makePhase(singleType("relationship-trajectories"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isEqualTo(1);
        var traj = trajectoryMemories().getFirst();
        assertThat(traj.attributes().get("trajectory-type")).isEqualTo("relationship-trajectories");
        assertThat(traj.attributes().get("other-agent")).isEqualTo("Hooker");
    }

    @Test
    void goalProgressExtractsFromGoalImpacts() {
        storeExperience("Goal progress early", Map.of(
                "period", "1830s", "goal-impacts", "publish origin:0.1"));
        storeExperience("Goal progress later", Map.of(
                "period", "1859", "goal-impacts", "publish origin:0.9"));

        var phase = makePhase(singleType("goal-progress"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isEqualTo(1);
        var traj = trajectoryMemories().getFirst();
        assertThat(traj.attributes().get("trajectory-type")).isEqualTo("goal-progress");
        assertThat(traj.attributes().get("goal-name")).isEqualTo("publish origin");
    }

    @Test
    void configRecordedInOutput() {
        storeExperience("Observation 1830s", Map.of("period", "1830s", "subject", "darwin"),
                0.3, 0.5, 0.4);
        storeExperience("Observation 1850s", Map.of("period", "1850s", "subject", "darwin"),
                0.8, 0.9, 0.8);

        var phase = makePhase(singleType("affect-pad"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        var traj = trajectoryMemories().getFirst();
        assertThat(traj.attributes().get("trajectory-config-min-points")).isEqualTo("2");
        assertThat(traj.attributes().get("trajectory-config-trend-threshold")).isEqualTo("0.10");
        assertThat(traj.attributes().get("trajectory-config-grouping")).isEqualTo("PER_ENTITY");
    }

    @Test
    void disabledTypeIsSkipped() {
        storeExperience("Observation", Map.of("period", "1830s", "subject", "darwin"),
                0.3, 0.5, 0.4);
        storeExperience("Observation 2", Map.of("period", "1850s", "subject", "darwin"),
                0.8, 0.9, 0.8);

        var config = new TrajectorySynthesisConfig(Set.of("habituation"), 2, 0.1, Map.of());
        var phase = makePhase(config);
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isZero();
    }

    @Test
    void insufficientPointsSkipped() {
        storeExperience("Single observation", Map.of("period", "1830s", "subject", "darwin"),
                0.3, 0.5, 0.4);

        var phase = makePhase(singleType("affect-pad"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isZero();
    }

    @Test
    void runWithOutcomeReportsNodesAdded() {
        storeExperience("Observation 1830s", Map.of("period", "1830s", "subject", "darwin"),
                0.3, 0.5, 0.4);
        storeExperience("Observation 1850s", Map.of("period", "1850s", "subject", "darwin"),
                0.8, 0.9, 0.8);

        var phase = makePhase(singleType("affect-pad"));
        phase.beginTick();
        var outcome = phase.runWithOutcome(TENANT, List.of());

        assertThat(outcome.nodesAdded()).isEqualTo(1);
        assertThat(outcome.totalMutations()).isEqualTo(1);
    }

    @Test
    void allExtractorsRunWithDefaults() {
        storeExperience("Darwin used sublimation during the 1830s", attrs(
                "period", "1830s", "subject", "darwin",
                "habituation-novelty", "0.9", "habituation-score", "0.1",
                "drive-impact", "curiosity:0.3",
                "belief-text", "Species are mutable", "belief-confidence", "0.3", "belief-direction", "revised",
                "quality-signal", "0.5", "trust-trajectory", "0.3",
                "goal-impacts", "publish:0.1"), 0.3, 0.5, 0.4);
        storeExperience("Further sublimation during the 1850s", attrs(
                "period", "1850s", "subject", "darwin",
                "habituation-novelty", "0.3", "habituation-score", "0.7",
                "drive-impact", "curiosity:0.8",
                "belief-text", "Species are mutable", "belief-confidence", "0.9", "belief-direction", "reinforced",
                "quality-signal", "0.8", "trust-trajectory", "0.9",
                "goal-impacts", "publish:0.9"), 0.8, 0.9, 0.8);

        var phase = makePhase(TrajectorySynthesisConfig.defaults());
        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.lastStoredCount()).isGreaterThanOrEqualTo(6);
        var types = trajectoryMemories().stream()
                .map(m -> m.attributes().get("trajectory-type"))
                .distinct()
                .toList();
        assertThat(types).contains("affect-pad", "habituation", "drive",
                "defense-patterns", "belief-evolution", "relationship-trajectories", "goal-progress");
    }

    @Test
    void trajectoriesStoredInTrajectoryDomain() {
        storeExperience("Observation 1830s", Map.of("period", "1830s", "subject", "darwin"),
                0.3, 0.5, 0.4);
        storeExperience("Observation 1850s", Map.of("period", "1850s", "subject", "darwin"),
                0.8, 0.9, 0.8);

        var phase = makePhase(singleType("affect-pad"));
        phase.beginTick();
        phase.run(TENANT, List.of());

        var trajectories = trajectoryMemories();
        assertThat(trajectories).allMatch(m -> m.domain().equals(new MemoryDomain("trajectory")));
    }

    private TrajectorySynthesisPhase makePhase(TrajectorySynthesisConfig config) {
        return new TrajectorySynthesisPhase(memoryStore, mindMapStore, config, SUBJECT);
    }

    private TrajectorySynthesisConfig singleType(String type) {
        return new TrajectorySynthesisConfig(Set.of(type), 2, 0.1, Map.of());
    }

    private void storeExperience(String text, Map<String, String> attrs) {
        memoryStore.store(MemoryInput.of(SUBJECT, new MemoryDomain("experience"), TENANT, text)
                .withAttributes(attrs));
    }

    private void storeExperience(String text, Map<String, String> attrs,
                                  double pleasure, double arousal, double dominance) {
        memoryStore.store(MemoryInput.of(SUBJECT, new MemoryDomain("experience"), TENANT, text)
                .withAttributes(attrs)
                .withPad(pleasure, arousal, dominance));
    }

    private List<Memory> trajectoryMemories() {
        return memoryStore.scan(new MemoryScanRequest(TENANT, "trajectory", null, null, 500, null));
    }

    private static Map<String, String> attrs(String... kvs) {
        var map = new HashMap<String, String>();
        for (int i = 0; i < kvs.length; i += 2) {
            map.put(kvs[i], kvs[i + 1]);
        }
        return map;
    }
}
