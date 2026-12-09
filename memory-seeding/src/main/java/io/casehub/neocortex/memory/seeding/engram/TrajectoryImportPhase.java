package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;

import java.util.LinkedHashMap;

final class TrajectoryImportPhase {

    private static final MemoryDomain TRAJECTORY_DOMAIN = new MemoryDomain("trajectory");

    private TrajectoryImportPhase() {}

    static void execute(JsonNode trajectories, CaseMemoryStore store,
                        String tenantId, ImportContext ctx, Subject subject) {
        if (trajectories == null || !trajectories.isObject()) return;
        int count = 0;

        count += importArrayTrajectory(trajectories, "habituation", store, tenantId, subject);
        count += importArrayTrajectory(trajectories, "defense_patterns", store, tenantId, subject);
        count += importArrayTrajectory(trajectories, "belief_evolution", store, tenantId, subject);
        count += importArrayTrajectory(trajectories, "relationship_trajectories", store, tenantId, subject);
        count += importArrayTrajectory(trajectories, "theory_of_mind", store, tenantId, subject);

        JsonNode summary = trajectories.get("summary");
        if (summary != null && summary.isObject()) {
            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "summary");
            var fields = summary.fields();
            while (fields.hasNext()) {
                var f = fields.next();
                if (f.getValue().isTextual()) {
                    attrs.put("summary." + f.getKey().replace('_', '-'), f.getValue().asText());
                }
            }
            store.store(MemoryInput.of(subject, new MemoryDomain("reflection"), tenantId,
                    "Trajectory summary: " + summary.toString().substring(0, Math.min(200, summary.toString().length())))
                    .withAttributes(attrs));
            count++;
        }

        ctx.stats().trajectoriesImported = count;
    }

    private static int importArrayTrajectory(JsonNode trajectories, String type,
                                              CaseMemoryStore store, String tenantId,
                                              Subject subject) {
        JsonNode array = trajectories.get(type);
        if (array == null || !array.isArray()) return 0;
        int count = 0;
        String normalizedType = type.replace('_', '-');
        for (JsonNode entry : array) {
            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", normalizedType);
            var fields = entry.fields();
            String text = null;
            while (fields.hasNext()) {
                var f = fields.next();
                if (f.getValue().isTextual()) {
                    attrs.put(f.getKey().replace('_', '-'), f.getValue().asText());
                    if (text == null) text = f.getValue().asText();
                } else if (f.getValue().isNumber()) {
                    attrs.put(f.getKey().replace('_', '-'), String.format("%.2f", f.getValue().asDouble()));
                } else if (f.getValue().isArray()) {
                    var sb = new StringBuilder();
                    for (JsonNode item : f.getValue()) {
                        if (!sb.isEmpty()) sb.append(",");
                        sb.append(item.asText());
                    }
                    attrs.put(f.getKey().replace('_', '-'), sb.toString());
                }
            }
            if (text == null) text = normalizedType + " entry";
            store.store(MemoryInput.of(subject, TRAJECTORY_DOMAIN, tenantId, text)
                    .withAttributes(attrs));
            count++;
        }
        return count;
    }
}
