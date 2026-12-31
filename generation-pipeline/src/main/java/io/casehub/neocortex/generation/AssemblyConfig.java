package io.casehub.neocortex.generation;

import java.util.Map;

public record AssemblyConfig(boolean enabled, int biomlVersion) implements PipelineConfigNode {

    public static AssemblyConfig defaults() {
        return new AssemblyConfig(true, 1);
    }

    @Override
    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "biomlVersion", biomlVersion);
    }
}
