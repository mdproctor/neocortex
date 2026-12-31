package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.quarkus.arc.properties.IfBuildProperty;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A build switch whose key sits under a config mapping's prefix must be declared by that mapping: an
 * undeclared key under a mapped prefix fails configuration validation at start-up, so a host that set the
 * switch could not boot.
 */
class BuildSwitchDeclaredTest {

    @Test
    void theEdgeInferenceSwitchIsDeclaredByItsMappingAndIsOffByDefault() throws Exception {
        var buildSwitch = EdgeInferencePhase.class.getAnnotation(IfBuildProperty.class);
        assertThat(buildSwitch).as("EdgeInferencePhase is behind a build switch").isNotNull();
        String prefix = EdgeInferenceCdiConfig.class.getAnnotation(ConfigMapping.class).prefix() + ".";
        assertThat(buildSwitch.name()).as("the switch sits under the mapping's prefix").startsWith(prefix);
        String key = buildSwitch.name().substring(prefix.length());
        assertThat(key).as("a single-word key, so the method has the same name").matches("[a-z]+");

        assertThat(EdgeInferenceCdiConfig.class.getMethods()).as("methods of the mapping")
                .extracting(java.lang.reflect.Method::getName).contains(key);
        var method = EdgeInferenceCdiConfig.class.getMethod(key);
        assertThat(method.getReturnType()).isEqualTo(boolean.class);
        assertThat(method.getAnnotation(WithDefault.class).value())
                .as("the phase is off unless switched on, as enableIfMissing=false says")
                .isEqualTo(String.valueOf(buildSwitch.enableIfMissing()));
    }
}
