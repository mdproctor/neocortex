package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.LinkedHashMap;
import java.util.Map;

public record BehavioralSynthesisConfig(
    boolean enabled,
    double emaRetention,
    double reinforcementBoostCap,
    int reinforcementScale,
    int maxPerPass,
    int promptTopK,
    double displacementDecay,
    boolean outcomeFeedbackEnabled,
    double outcomeEmaRetention,
    double cautionFloor
) {
    public BehavioralSynthesisConfig(
            double emaRetention, double reinforcementBoostCap, int reinforcementScale,
            int maxPerPass, int promptTopK, double displacementDecay,
            boolean outcomeFeedbackEnabled, double outcomeEmaRetention, double cautionFloor) {
        this(true, emaRetention, reinforcementBoostCap, reinforcementScale,
             maxPerPass, promptTopK, displacementDecay,
             outcomeFeedbackEnabled, outcomeEmaRetention, cautionFloor);
    }

    public static BehavioralSynthesisConfig defaults() {
        return new BehavioralSynthesisConfig(true, 0.5, 0.5, 20, 50, 5, 0.95, false, 0.8, 0.5);
    }

    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("emaRetention", emaRetention);
        map.put("reinforcementBoostCap", reinforcementBoostCap);
        map.put("reinforcementScale", reinforcementScale);
        map.put("maxPerPass", maxPerPass);
        map.put("promptTopK", promptTopK);
        map.put("displacementDecay", displacementDecay);
        map.put("outcomeFeedbackEnabled", outcomeFeedbackEnabled);
        map.put("outcomeEmaRetention", outcomeEmaRetention);
        map.put("cautionFloor", cautionFloor);
        return map;
    }
}
