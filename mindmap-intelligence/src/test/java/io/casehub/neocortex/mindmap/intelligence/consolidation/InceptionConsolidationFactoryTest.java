package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class InceptionConsolidationFactoryTest {

    private final CurrentPrincipal principal = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return "test"; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    @Test
    void experienceConsolidationCreatesPhaseWithDefaults() {
        var memory = new InMemoryMemoryStore(principal);
        var mindMap = new InMemoryMindMapStore();

        var phase = InceptionConsolidationFactory.experienceConsolidation(memory, mindMap);

        assertNotNull(phase);
    }

    @Test
    void contradictionResolutionCreatesPhase() {
        var mindMap = new InMemoryMindMapStore();

        var phase = InceptionConsolidationFactory.contradictionResolution(mindMap);

        assertNotNull(phase);
        assertEquals("contradiction-resolution", phase.name());
    }

    @Test
    void confidenceCalibrationCreatesPhase() {
        var store  = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(principal);
        var phase  = InceptionConsolidationFactory.confidenceCalibration(store, memory);
        assertNotNull(phase);
        assertEquals("confidence-calibration", phase.name());
    }

    @Test
    void qualityInspectionFactory() {
        var store  = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(principal);
        var phase  = InceptionConsolidationFactory.qualityInspection(store, memory);
        assertNotNull(phase);
        assertEquals("quality-inspection", phase.name());
    }


}
