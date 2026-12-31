package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record RetokenisationConfig(boolean enabled, int maxPerPass) {

    public RetokenisationConfig(int maxPerPass) {
        this(true, maxPerPass);
    }

    public static RetokenisationConfig defaults() {
        return new RetokenisationConfig(true, 50);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "maxPerPass", maxPerPass);
    }
}
