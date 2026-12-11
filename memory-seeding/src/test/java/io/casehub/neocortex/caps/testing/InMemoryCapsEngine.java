package io.casehub.neocortex.caps.testing;

import io.casehub.neocortex.caps.AgentCapsState;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.caps.CapsEngineSnapshot;
import io.casehub.neocortex.caps.CapsTopology;
import io.casehub.neocortex.caps.SettlingResult;
import io.casehub.neocortex.caps.StaleCapsStateException;
import io.casehub.neocortex.caps.WeightUpdateContext;
import io.casehub.neocortex.caps.engine.CapsSettler;
import io.casehub.neocortex.caps.engine.CapsTopologyLoader;
import io.casehub.neocortex.caps.engine.CapsWeightUpdater;
import io.casehub.neocortex.caps.engine.DispositionWeightMapper;
import io.casehub.neocortex.cognitive.index.CopingDefaults;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.cognitive.world.Snapshottable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

public class InMemoryCapsEngine implements CapsEngine, Snapshottable<CapsEngineSnapshot> {

    private final CapsTopology topology;
    private final CapsSettler settler;
    private final CapsWeightUpdater weightUpdater;
    private final DispositionWeightMapper dispositionMapper;
    private final Map<String, AgentCapsState> states = new ConcurrentHashMap<>();

    public InMemoryCapsEngine() {
        this.topology = new CapsTopologyLoader().loadFromClasspath("caps-topology.yaml");
        this.settler = new CapsSettler(topology);
        this.weightUpdater = new CapsWeightUpdater(topology);
        this.dispositionMapper = new DispositionWeightMapper(topology);
    }

    @Override
    public CapsTopology topology() { return topology; }

    @Override
    public AgentCapsState loadState(String tenantId, String agentId) {
        return states.get(key(tenantId, agentId));
    }

    @Override
    public void saveState(AgentCapsState state) {
        states.compute(key(state.tenantId(), state.agentId()), (k, stored) -> {
            if (stored == null) {return state;}
            if (state.generation() < stored.generation()) {
                throw new StaleCapsStateException(state.tenantId(), state.agentId(),
                                                  state.generation(), stored.generation());
            }
            long next = state.generation() > stored.generation() ? state.generation() : stored.generation() + 1;
            return withGeneration(state, next);
        });
    }

    @Override
    public AgentCapsState initializeAgent(String tenantId, String agentId,
                                           DispositionAxes disposition) {
        return reset(dispositionMapper.initializeWeights(tenantId, agentId, disposition));
    }

    @Override
    public AgentCapsState initializeAgent(String tenantId, String agentId,
                                          DispositionAxes disposition,
                                          CopingDefaults copingDefaults) {
        return reset(dispositionMapper.initializeWeights(tenantId, agentId, disposition, copingDefaults));
    }

    @Override
    public AgentCapsState updateAndSave(String tenantId, String agentId,
                                        UnaryOperator<AgentCapsState> update) {
        return states.computeIfPresent(key(tenantId, agentId),
                                       (k, stored) -> withGeneration(update.apply(stored), stored.generation() + 1));
    }

    @Override
    public SettlingResult settle(AgentCapsState state,
                                 Map<String, Double> inputActivations) {
        return settler.settle(state, inputActivations);
    }

    @Override
    public AgentCapsState updateWeights(AgentCapsState state, WeightUpdateContext context) {
        return weightUpdater.update(state, context);
    }

    // --- Snapshottable ---

    @Override
    public Class<CapsEngineSnapshot> snapshotType() { return CapsEngineSnapshot.class; }

    @Override
    public CapsEngineSnapshot snapshot(String tenantId) {
        var agents = states.entrySet().stream()
                .filter(e -> e.getKey().startsWith(tenantId + "/"))
                .map(Map.Entry::getValue)
                .sorted(java.util.Comparator.comparing(AgentCapsState::agentId))
                .toList();
        return new CapsEngineSnapshot(tenantId, agents);
    }

    @Override
    public void restore(CapsEngineSnapshot snapshot) {
        states.entrySet().removeIf(e -> e.getKey().startsWith(snapshot.tenantId() + "/"));
        for (var agent : snapshot.agents()) {
            states.put(key(agent.tenantId(), agent.agentId()), agent);
        }
    }

    public void clear() { states.clear(); }

    private AgentCapsState reset(AgentCapsState initial) {
        return states.compute(key(initial.tenantId(), initial.agentId()),
                              (k, stored) -> stored == null ? initial : withGeneration(initial, stored.generation() + 1));
    }

    private static String key(String tenantId, String agentId) {
        return tenantId + "/" + agentId;
    }

    private static AgentCapsState withGeneration(AgentCapsState s, long generation) {
        return new AgentCapsState(s.agentId(), s.tenantId(), generation, s.weights(), s.nodeStates());
    }
}
