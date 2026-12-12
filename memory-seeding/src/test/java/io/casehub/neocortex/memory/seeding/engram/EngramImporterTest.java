package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EngramImporterTest {

    private static final ImportConfig CONFIG = new ImportConfig(
            "tenant-1", "agent-1", "Test Subject", "test");

    static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "agent-1"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return "tenant-1"; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    private EngramImporter importer() {
        return new EngramImporter(
                new InMemoryMindMapStore(),
                new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(),
                new CognitiveDefaultsRegistry());
    }

    private ImportResult importJson(EngramImporter importer, String json) {
        return importer.importEngram(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), CONFIG);
    }

    @Test
    void emptyEngram_producesZeroCounts() {
        var result = importJson(importer(), """
                {"format":"v2","subject":"test","nodes":[],"edges":[],
                 "memories":[],"entity_enrichments":{},"personality_profile":{},
                 "trajectories":{},"stats":{}}
                """);

        assertThat(result.nodes()).isZero();
        assertThat(result.edges()).isZero();
        assertThat(result.memories()).isZero();
        assertThat(result.enrichments()).isZero();
        assertThat(result.trajectories()).isZero();
        assertThat(result.subjectName()).isEqualTo("Test Subject");
    }

    @Test
    void importConfig_requiresAllFields() {
        assertThat(new ImportConfig("t", "a", "s", "i").tenantId()).isEqualTo("t");
    }

    @Test
    void personNode_registersNamePartAliases() {
        var store = new InMemoryMindMapStore();
        var importer = new EngramImporter(
                store, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importJson(importer, """
                             {"format":"v2","subject":"test","nodes":[
                               {"name":"Charles Robert Darwin","subgraph_type":"person","confidence":{"origin":"STATED","value":0.9}},
                               {"name":"Alice","subgraph_type":"person","confidence":{"origin":"STATED","value":0.9}}
                             ],"edges":[],"memories":[],"entity_enrichments":{},
                              "personality_profile":{},"trajectories":{},"stats":{}}
                             """);

        var darwin = store.resolveNode("Charles Robert Darwin", null, "tenant-1");
        assertThat(darwin).isNotNull();
        var aliases = store.getAliases(darwin.id(), "tenant-1");
        assertThat(aliases).contains("darwin", "charles darwin");

        var alice = store.resolveNode("Alice", null, "tenant-1");
        assertThat(alice).isNotNull();
        assertThat(store.getAliases(alice.id(), "tenant-1"))
                .as("Single-word names should not get aliases")
                .isEmpty();
    }

    @Test
    void personNode_sharedSurnameDoesNotOverwriteAlias() {
        var store = new InMemoryMindMapStore();
        var importer = new EngramImporter(
                store, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importJson(importer, """
                             {"format":"v2","subject":"test","nodes":[
                               {"name":"Charles Darwin","subgraph_type":"person","confidence":{"origin":"STATED","value":0.9}},
                               {"name":"Emma Darwin","subgraph_type":"person","confidence":{"origin":"STATED","value":0.9}}
                             ],"edges":[],"memories":[],"entity_enrichments":{},
                              "personality_profile":{},"trajectories":{},"stats":{}}
                             """);

        var charles = store.resolveNode("Charles Darwin", null, "tenant-1");
        assertThat(charles).isNotNull();
        var charlesAliases = store.getAliases(charles.id(), "tenant-1");
        assertThat(charlesAliases)
                .as("Charles should keep his Darwin alias since he was imported first")
                .contains("darwin");
    }


}
