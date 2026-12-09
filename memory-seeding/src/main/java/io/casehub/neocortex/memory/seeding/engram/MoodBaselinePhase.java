package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.mood.MoodEvents;
import io.casehub.neocortex.memory.mood.MoodState;

import java.time.Instant;
import java.util.Map;

final class MoodBaselinePhase {

    private MoodBaselinePhase() {}

    static void execute(JsonNode memoriesArray, CaseMemoryStore store,
                        String tenantId, String agentId) {
        if (memoriesArray == null || !memoriesArray.isArray()) return;
        double sumP = 0, sumA = 0, sumD = 0;
        int count = 0;
        for (JsonNode mem : memoriesArray) {
            JsonNode pad = mem.path("pad");
            if (pad.isMissingNode()) pad = mem.path("cognitive").path("pad");
            if (!pad.isMissingNode() && pad.isObject()) {
                sumP += pad.path("pleasure").asDouble(0);
                sumA += pad.path("arousal").asDouble(0);
                sumD += pad.path("dominance").asDouble(0);
                count++;
            }
        }
        if (count > 0) {
            var mood = new MoodState(agentId, tenantId, Instant.now(),
                    sumP / count, sumA / count, sumD / count,
                    "baseline from biography", null, null, Map.of());
            store.store(MoodEvents.toMemoryInput(mood));
        }
    }
}
