package io.casehub.neocortex.generation;

import java.time.Instant;

public record GenerationBaseline(
    String subject,
    String promptVersion,
    String pipeline,
    Instant generatedAt,
    int passagesProcessed,
    QualitySnapshot preGestation,
    QualitySnapshot postGestation
) {}
