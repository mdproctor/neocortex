package io.casehub.neocortex.generation.bioml;

import java.util.List;

public record BiomlDocument(
        Header header,
        List<BiomlBlock.Entity> entities,
        List<BiomlBlock.Period> periods,
        List<BiomlBlock.Cognitive> cognitiveEntries,
        List<BiomlBlock.Theme> themes,
        BiomlBlock.Personality personality
) {
    public record Header(
            int version,
            String subject,
            String subjectName,
            List<String> sources,
            Integer layer
    ) {}
}
