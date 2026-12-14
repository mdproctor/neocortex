package io.casehub.neocortex.mindmap.intelligence;

import java.util.List;

public record EnrichmentResult(
    List<EntityEnrichment> enrichments,
    List<ParsedContradiction> contradictions,
    List<ParsedEntity> cognitiveEntities
) {}
