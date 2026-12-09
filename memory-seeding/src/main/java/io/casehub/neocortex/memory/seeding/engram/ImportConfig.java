package io.casehub.neocortex.memory.seeding.engram;

import java.util.Objects;

public record ImportConfig(
        String tenantId,
        String agentId,
        String subjectName,
        String instanceName
) {
    public ImportConfig {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(agentId, "agentId");
        Objects.requireNonNull(subjectName, "subjectName");
        Objects.requireNonNull(instanceName, "instanceName");
    }
}
