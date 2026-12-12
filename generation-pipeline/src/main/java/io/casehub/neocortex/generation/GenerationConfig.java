package io.casehub.neocortex.generation;

public record GenerationConfig(
    String tenantId,
    String agentId,
    String subjectName,
    String subjectSlug,
    int consolidationPasses,
    boolean enrichmentEnabled,
    boolean gestationEnabled
) {
    public GenerationConfig(String tenantId, String agentId,
                            String subjectName, String subjectSlug) {
        this(tenantId, agentId, subjectName, subjectSlug, 3, true, true);
    }
}
