package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.mindmap.intelligence.CuriositySignal;
import io.casehub.neocortex.mindmap.intelligence.CuriositySignalGenerator;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@ApplicationScoped
@Priority(290)
public class CuriosityRefreshPhase implements ConsolidationPhase {

    private final CuriositySignalGenerator generator;
    private final List<AttentionSignal> pendingSignals = new ArrayList<>();

    @Inject
    public CuriosityRefreshPhase(CuriositySignalGenerator generator) {
        this.generator = generator;
    }

    @Override
    public String name() {
        return "curiosity-refresh";
    }

    @Override
    public void beginTick() {
        pendingSignals.clear();
    }

    @Override
    public List<AttentionSignal> signals() {
        var result = List.copyOf(pendingSignals);
        pendingSignals.clear();
        return result;
    }

    /**
     * One signal set per profiled agent, ranked by that agent's derived curiosity category weights
     * and temporal-focus subgraph weights, addressed to that agent. Without profiles the signals are
     * built from public-marked nodes only, with the configured weights, and addressed to every agent
     * ({@link AttentionSignal#PUBLIC}). Each agent's own set is computed over what that agent may see.
     */
    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        Set<String> agents = generator.profiledAgents(tenantId);
        if (agents.isEmpty()) {
            addSignals(AttentionSignal.PUBLIC, tenantId, generator.computePublicSignals(tenantId, Set.of()));
            return;
        }
        for (String agentId : agents) {
            addSignals(agentId, tenantId, generator.computeSignals(tenantId, agentId, Set.of()));
        }
    }

    private void addSignals(String principalId, String tenantId, List<CuriositySignal> computed) {
        for (CuriositySignal cs : computed) {
            pendingSignals.add(new AttentionSignal(
                    principalId, tenantId, SignalCategory.DRIVE_SHIFT,
                    cs.targetNodeId(), cs.targetSubgraphType(),
                    cs.score(), cs.question()));
        }
    }
}
