package io.casehub.neocortex.caps.engine;

import io.casehub.neocortex.caps.StaleCapsStateException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.UnaryOperator;

import com.zaxxer.hikari.HikariDataSource;
import io.casehub.neocortex.caps.AgentCapsState;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.caps.CapsTopology;
import io.casehub.neocortex.caps.ConnectionWeight;
import io.casehub.neocortex.caps.NodeState;
import io.casehub.neocortex.caps.SettlingResult;
import io.casehub.neocortex.caps.WeightUpdateContext;
import io.casehub.neocortex.cognitive.index.CopingDefaults;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.sqlite.SqliteDataSourceFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

public class SqliteCapsEngine implements CapsEngine, AutoCloseable {

    private final CapsTopology topology;
    private final CapsSettler settler;
    private final CapsWeightUpdater weightUpdater;
    private final DispositionWeightMapper dispositionMapper;
    private final HikariDataSource dataSource;
    private final Map<String, ReentrantLock> agentLocks = new ConcurrentHashMap<>();
    private final Map<String, AgentCapsState> stateCache = new ConcurrentHashMap<>();

    public SqliteCapsEngine(String dbPath) {
        this.topology = new CapsTopologyLoader().loadFromClasspath("caps-topology.yaml");
        this.settler = new CapsSettler(topology);
        this.weightUpdater = new CapsWeightUpdater(topology);
        this.dispositionMapper = new DispositionWeightMapper(topology);
        this.dataSource = SqliteDataSourceFactory.create(dbPath, 3, 5000);
        SqliteDataSourceFactory.migrate(dataSource, "classpath:db/caps");
    }

    @Override
    public CapsTopology topology() { return topology; }

    @Override
    public AgentCapsState loadState(String tenantId, String agentId) {
        var cached = stateCache.get(cacheKey(tenantId, agentId));
        if (cached != null) {return cached;}
        try (Connection conn = dataSource.getConnection()) {
            long generation = loadGeneration(conn, tenantId, agentId);
            if (generation < 0) return null;
            Map<String, ConnectionWeight> weights = loadWeights(conn, tenantId, agentId);
            Map<String, NodeState> nodeStates = loadNodeStates(conn, tenantId, agentId);
            var state = new AgentCapsState(agentId, tenantId, generation, weights, nodeStates);
            stateCache.put(cacheKey(tenantId, agentId), state);
            return state;
        } catch (SQLException e) {
            throw new RuntimeException("Failed to load CAPS state", e);
        }
    }

    private static String cacheKey(String tenantId, String agentId) {
        return tenantId + "/" + agentId;
    }

    /**
     * Optimistic compare-and-set on the generation (see {@link CapsEngine}). Writers in this JVM
     * are serialised per agent; the conditional UPDATE also detects writers in other processes.
     */
    @Override
    public void saveState(AgentCapsState state) {
        withAgentLock(state.tenantId(), state.agentId(), () -> {
            write(state, false);
            return null;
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

    /** Load, update and save under the agent's lock, so concurrent writers in this JVM never conflict. */
    @Override
    public AgentCapsState updateAndSave(String tenantId, String agentId,
                                        UnaryOperator<AgentCapsState> update) {
        return withAgentLock(tenantId, agentId, () -> {
            AgentCapsState current = loadState(tenantId, agentId);
            if (current == null) {return null;}
            write(update.apply(current), false);
            return stateCache.get(cacheKey(tenantId, agentId));
        });
    }

    private AgentCapsState reset(AgentCapsState initial) {
        return withAgentLock(initial.tenantId(), initial.agentId(), () -> {
            long generation = write(initial, true);
            return new AgentCapsState(initial.agentId(), initial.tenantId(), generation,
                                      initial.weights(), initial.nodeStates());
        });
    }

    /** Writes the state and returns the stored generation. */
    private long write(AgentCapsState state, boolean force) {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try {
                long stored = loadGeneration(conn, state.tenantId(), state.agentId());
                long next;
                if (stored < 0) {
                    next = force ? 0 : state.generation();
                    insertAgent(conn, state.tenantId(), state.agentId(), next);
                } else {
                    if (force) {
                        next = stored + 1;
                    } else if (state.generation() < stored) {
                        throw new StaleCapsStateException(state.tenantId(), state.agentId(),
                                                          state.generation(), stored);
                    } else {
                        next = state.generation() > stored ? state.generation() : stored + 1;
                    }
                    if (!casGeneration(conn, state.tenantId(), state.agentId(), stored, next)) {
                        throw new StaleCapsStateException(state.tenantId(), state.agentId(),
                                                          state.generation(), loadGeneration(conn, state.tenantId(), state.agentId()));
                    }
                }
                replaceWeights(conn, state.tenantId(), state.agentId(), state.weights());
                replaceNodeStates(conn, state.tenantId(), state.agentId(), state.nodeStates());
                conn.commit();
                stateCache.put(cacheKey(state.tenantId(), state.agentId()),
                               new AgentCapsState(state.agentId(), state.tenantId(), next,
                                                   state.weights(), state.nodeStates()));
                return next;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                stateCache.remove(cacheKey(state.tenantId(), state.agentId()));
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save CAPS state", e);
        }
    }

    private <T> T withAgentLock(String tenantId, String agentId, java.util.function.Supplier<T> action) {
        ReentrantLock lock = agentLocks.computeIfAbsent(tenantId + "/" + agentId, k -> new ReentrantLock());
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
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

    @Override
    public void close() {
        if (dataSource != null) dataSource.close();
    }

    private long loadGeneration(Connection conn, String tenantId, String agentId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
            "SELECT generation FROM caps_agent_state WHERE tenant_id = ? AND agent_id = ?")) {
            ps.setString(1, tenantId);
            ps.setString(2, agentId);
            ResultSet rs = ps.executeQuery();
            return rs.next() ? rs.getLong("generation") : -1;
        }
    }

    private Map<String, ConnectionWeight> loadWeights(Connection conn, String tenantId, String agentId) throws SQLException {
        Map<String, ConnectionWeight> weights = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
            "SELECT connection_id, excitatory, precision_val FROM caps_connection_weights WHERE tenant_id = ? AND agent_id = ?")) {
            ps.setString(1, tenantId);
            ps.setString(2, agentId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                weights.put(rs.getString("connection_id"), new ConnectionWeight(
                    rs.getDouble("excitatory"),
                    rs.getDouble("precision_val")));
            }
        }
        return weights;
    }

    private Map<String, NodeState> loadNodeStates(Connection conn, String tenantId, String agentId) throws SQLException {
        Map<String, NodeState> nodeStates = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
            "SELECT node_name, activation_threshold, resting_activation FROM caps_node_states WHERE tenant_id = ? AND agent_id = ?")) {
            ps.setString(1, tenantId);
            ps.setString(2, agentId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                nodeStates.put(rs.getString("node_name"), new NodeState(
                    rs.getDouble("activation_threshold"),
                    rs.getDouble("resting_activation")));
            }
        }
        return nodeStates;
    }

    private void insertAgent(Connection conn, String tenantId, String agentId, long generation) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
            "INSERT INTO caps_agent_state (tenant_id, agent_id, generation) VALUES (?, ?, ?)")) {
            ps.setString(1, tenantId);
            ps.setString(2, agentId);
            ps.setLong(3, generation);
            ps.executeUpdate();
        }
    }

    private boolean casGeneration(Connection conn, String tenantId, String agentId,
                                  long expected, long next) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
            "UPDATE caps_agent_state SET generation = ? WHERE tenant_id = ? AND agent_id = ? AND generation = ?")) {
            ps.setLong(1, next);
            ps.setString(2, tenantId);
            ps.setString(3, agentId);
            ps.setLong(4, expected);
            return ps.executeUpdate() == 1;
        }
    }

    private void replaceWeights(Connection conn, String tenantId, String agentId,
                                 Map<String, ConnectionWeight> weights) throws SQLException {
        try (PreparedStatement del = conn.prepareStatement(
            "DELETE FROM caps_connection_weights WHERE tenant_id = ? AND agent_id = ?")) {
            del.setString(1, tenantId);
            del.setString(2, agentId);
            del.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
            "INSERT INTO caps_connection_weights (tenant_id, agent_id, connection_id, excitatory, precision_val) VALUES (?, ?, ?, ?, ?)")) {
            for (var entry : weights.entrySet()) {
                ps.setString(1, tenantId);
                ps.setString(2, agentId);
                ps.setString(3, entry.getKey());
                ps.setDouble(4, entry.getValue().excitatory());
                ps.setDouble(5, entry.getValue().precision());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void replaceNodeStates(Connection conn, String tenantId, String agentId,
                                    Map<String, NodeState> nodeStates) throws SQLException {
        try (PreparedStatement del = conn.prepareStatement(
            "DELETE FROM caps_node_states WHERE tenant_id = ? AND agent_id = ?")) {
            del.setString(1, tenantId);
            del.setString(2, agentId);
            del.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
            "INSERT INTO caps_node_states (tenant_id, agent_id, node_name, activation_threshold, resting_activation) VALUES (?, ?, ?, ?, ?)")) {
            for (var entry : nodeStates.entrySet()) {
                ps.setString(1, tenantId);
                ps.setString(2, agentId);
                ps.setString(3, entry.getKey());
                ps.setDouble(4, entry.getValue().activationThreshold());
                ps.setDouble(5, entry.getValue().restingActivation());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
