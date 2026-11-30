package io.casehub.neocortex.caps.engine;

import io.casehub.neocortex.caps.AgentCapsState;
import io.casehub.neocortex.caps.WeightUpdateContext;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SqliteCapsEngineCacheTest {

    private static final DispositionAxes NEUTRAL =
            new DispositionAxes("collaborative", "principled", "measured", "semi-autonomous", "compromising");

    @TempDir Path tmp;
    private SqliteCapsEngine engine;

    @BeforeEach
    void setUp() {
        engine = new SqliteCapsEngine(tmp.resolve("caps.db").toString());
    }

    @AfterEach
    void tearDown() {
        engine.close();
    }

    @Test
    void loadStateCachesResult() {
        engine.initializeAgent("t1", "a1", NEUTRAL);
        var first  = engine.loadState("t1", "a1");
        var second = engine.loadState("t1", "a1");

        assertThat(first).isNotNull();
        assertThat(second).isSameAs(first);
    }

    @Test
    void saveStateUpdatesCache() {
        engine.initializeAgent("t1", "a1", NEUTRAL);
        var before = engine.loadState("t1", "a1");
        assertThat(before).isNotNull();

        engine.saveState(before);
        var after = engine.loadState("t1", "a1");

        assertThat(after).isNotSameAs(before);
        assertThat(after.generation()).isGreaterThan(before.generation());
    }

    @Test
    void updateAndSaveRefreshesCache() {
        engine.initializeAgent("t1", "a1", NEUTRAL);
        var before = engine.loadState("t1", "a1");
        assertThat(before).isNotNull();

        engine.updateAndSave("t1", "a1", s ->
                engine.updateWeights(s, WeightUpdateContext.forTargets(
                        engine.settle(s, Map.of()).activations(), Map.of(), 0.5, 0.5, "fixed_ratio", 1.0)));
        var after = engine.loadState("t1", "a1");

        assertThat(after).isNotNull();
        assertThat(after.generation()).isGreaterThan(before.generation());
    }

    @Test
    void differentAgentsDontShareCache() {
        engine.initializeAgent("t1", "a1", NEUTRAL);
        engine.initializeAgent("t1", "a2", NEUTRAL);

        var s1 = engine.loadState("t1", "a1");
        var s2 = engine.loadState("t1", "a2");

        assertThat(s1.agentId()).isEqualTo("a1");
        assertThat(s2.agentId()).isEqualTo("a2");
        assertThat(s1).isNotSameAs(s2);
    }

    @Test
    void loadStateReturnsNullForUnknownAgent() {
        assertThat(engine.loadState("t1", "unknown")).isNull();
    }
}
