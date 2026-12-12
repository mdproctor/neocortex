package io.casehub.neocortex.cognition;

import io.casehub.neocortex.cognition.habit.HabitConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The habit producer honours casehub.cognition.habit.enabled; it used to ignore it. */
class HabitConfigPropertyTest {

    @Test
    void habitIsOffUnlessTheHostOptsIn() {
        assertThat(new CognitionDefaultBeans().habitConfig(false)).isEqualTo(HabitConfig.defaults());
        assertThat(HabitConfig.defaults().enabled()).isFalse();
    }

    @Test
    void optingInEnablesHabitWithTheSameParameters() {
        var on = new CognitionDefaultBeans().habitConfig(true);
        var d = HabitConfig.defaults();
        assertThat(on.enabled()).isTrue();
        assertThat(on.habitThreshold()).isEqualTo(d.habitThreshold());
        assertThat(on.maxOnsetReduction()).isEqualTo(d.maxOnsetReduction());
    }

    @Test
    void defaultCapsEngineIsTheVolatileEngine() {
        assertThat(new CognitionDefaultBeans().capsEngine())
                .isInstanceOf(io.casehub.neocortex.caps.engine.VolatileCapsEngine.class);
    }
}
