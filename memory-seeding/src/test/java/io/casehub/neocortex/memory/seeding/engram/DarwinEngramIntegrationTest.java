package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryQuery;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DarwinEngramIntegrationTest {

    private static final String TENANT = "tenant-1";
    private static final String AGENT = "darwin-agent";
    private static final Subject SUBJECT = new Subject("person", "unknown");
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, AGENT, "Charles Darwin", "darwin");
    private static final Path ENGRAM_PATH = resolveEngramPath();

    private static Path resolveEngramPath() {
        var fromRoot = Path.of("biographies/darwin/engram.json");
        if (Files.exists(fromRoot)) return fromRoot;
        var fromModule = Path.of("../biographies/darwin/engram.json");
        return Files.exists(fromModule) ? fromModule : fromRoot;
    }

    private InMemoryMindMapStore mindMap;
    private InMemoryMemoryStore memory;
    private CognitiveDefaultsRegistry registry;
    private ImportResult result;

    @BeforeAll
    void importDarwin() throws IOException {
        assumeTrue(Files.exists(ENGRAM_PATH), "Darwin engram not found at " + ENGRAM_PATH);

        mindMap = new InMemoryMindMapStore();
        memory = new InMemoryMemoryStore(PRINCIPAL);
        var caps = new InMemoryCapsEngine();
        registry = new CognitiveDefaultsRegistry();
        var importer = new EngramImporter(mindMap, memory, caps, registry);

        try (var is = Files.newInputStream(ENGRAM_PATH)) {
            result = importer.importEngram(is, CONFIG);
        }
    }

    @Test
    void nodesImported() {
        assertThat(result.nodes()).isEqualTo(234);
    }

    @Test
    void edgesImported() {
        assertThat(result.edges()).isGreaterThan(618);
    }

    @Test
    void memoriesImported() {
        assertThat(result.memories()).isEqualTo(438);
    }

    @Test
    void enrichmentsApplied() {
        assertThat(result.enrichments()).isGreaterThan(0);
    }

    @Test
    void personalityDerived() {
        assertThat(result.personalityDerived()).isTrue();
        var defaults = registry.forAgent(AGENT);
        assertThat(defaults).isPresent();
    }

    @Test
    void personalityHasFacets() {
        var defaults = registry.forAgent(AGENT).orElseThrow();
        assertThat(defaults.descriptor().personalityFacets()).isNotEmpty();
    }

    @Test
    void trajectoriesImported() {
        assertThat(result.trajectories()).isGreaterThan(0);
    }

    @Test
    void subgraphsCreated() {
        var subgraphs = mindMap.listSubgraphs(TENANT);
        assertThat(subgraphs.stream().map(s -> s.type()).toList())
                .contains("person", "concept", "goal", "behavioral");
    }

    @Test
    void darwinNodeHasPad() {
        var darwin = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Charles Darwin"));
        assertThat(darwin).isNotEmpty();
        var node = darwin.getFirst();
        assertThat(node.pleasure()).isNotNull();
    }

    @Test
    void experienceMemoriesStored() {
        var experiences = memory.query(
                MemoryQuery.forSubject(SUBJECT, new MemoryDomain("experience"), TENANT).withLimit(500));
        assertThat(experiences).hasSizeGreaterThan(100);
    }

    @Test
    void trajectoryMemoriesStored() {
        var trajectories = memory.query(
                MemoryQuery.forSubject(SUBJECT, new MemoryDomain("trajectory"), TENANT).withLimit(200));
        assertThat(trajectories).isNotEmpty();
    }

    @Test
    void moodBaselineStored() {
        var moods = memory.query(
                MemoryQuery.forSubject(new Subject("person", AGENT), new MemoryDomain("mood"), TENANT).withLimit(5));
        assertThat(moods).isNotEmpty();
    }
}
