package io.casehub.neocortex.caps.engine;

import io.casehub.neocortex.caps.StaleCapsStateException;
import java.util.function.UnaryOperator;

import io.casehub.neocortex.caps.AgentCapsState;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.caps.CapsTopology;
import io.casehub.neocortex.caps.SettlingResult;
import io.casehub.neocortex.caps.WeightUpdateContext;
import io.casehub.neocortex.cognitive.index.CopingDefaults;
import io.casehub.neocortex.cognitive.index.DispositionAxes;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A CAPS engine that keeps every agent's state in memory: nothing survives a restart, and a world
 * save point ({@code CognitiveWorld}) captures and restores it exactly. It is the default engine of
 * the cognition pipeline when the host produces none, so per-tick settlement, the regulation cascade
 * and CAPS learning run out of the box; a host that needs the state to persist produces a
 * {@link SqliteCapsEngine} (or another engine) instead. Same generation compare-and-set as
 * {@link SqliteCapsEngine}.
 */
public class VolatileCapsEngine implements CapsEngine,
        io.casehub.neocortex.cognitive.world.Snapshottable<io.casehub.neocortex.caps.CapsEngineSnapshot> {

    private final CapsTopology topology;
    private final CapsSettler settler;
    private final CapsWeightUpdater weightUpdater;
    private final DispositionWeightMapper dispositionMapper;
    private final Map<String, AgentCapsState> states = new java.util.concurrent.ConcurrentSkipListMap<>();

    public VolatileCapsEngine() {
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

    /** Optimistic compare-and-set on the generation, as specified by {@link CapsEngine}. */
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

    /** Atomic per agent: the update is applied to the current state inside the map's compute. */
    @Override
    public AgentCapsState updateAndSave(String tenantId, String agentId,
                                        UnaryOperator<AgentCapsState> update) {
        return states.computeIfPresent(key(tenantId, agentId),
                                       (k, stored) -> withGeneration(update.apply(stored), stored.generation() + 1));
    }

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

    @Override
    public SettlingResult settle(AgentCapsState state,
                                 Map<String, Double> inputActivations) {
        return settler.settle(state, inputActivations);
    }

    @Override
    public AgentCapsState updateWeights(AgentCapsState state, WeightUpdateContext context) {
        return weightUpdater.update(state, context);
    }

    public void clear() { states.clear(); }

    // --- save point ---

    @Override
    public Class<io.casehub.neocortex.caps.CapsEngineSnapshot> snapshotType() {
        return io.casehub.neocortex.caps.CapsEngineSnapshot.class;
    }

    /** Every agent's state for the tenant (states are immutable values), ordered by agent id. */
    @Override
    public io.casehub.neocortex.caps.CapsEngineSnapshot snapshot(String tenantId) {
        var agents = new java.util.ArrayList<AgentCapsState>();
        for (var s : states.values()) {
            if (s.tenantId().equals(tenantId)) {agents.add(s);}
        }
        agents.sort(java.util.Comparator.comparing(AgentCapsState::agentId));
        return new io.casehub.neocortex.caps.CapsEngineSnapshot(tenantId, agents);
    }

    /** Replaces the tenant's agent states with the snapshot's, generations included. */
    @Override
    public void restore(io.casehub.neocortex.caps.CapsEngineSnapshot snapshot) {
        for (var s : snapshot.agents()) {
            if (!s.tenantId().equals(snapshot.tenantId())) {
                throw new IllegalArgumentException("CAPS state of " + s.agentId() + " is for tenant " + s.tenantId()
                                                   + ", not " + snapshot.tenantId());
            }
        }
        states.values().removeIf(s -> s.tenantId().equals(snapshot.tenantId()));
        for (var s : snapshot.agents()) {states.put(key(s.tenantId(), s.agentId()), s);}
    }
}
