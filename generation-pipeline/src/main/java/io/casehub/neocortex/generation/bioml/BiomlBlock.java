package io.casehub.neocortex.generation.bioml;

import java.util.List;
import java.util.Map;

public sealed interface BiomlBlock {

    default BlockMeta meta() {return BlockMeta.NONE;}

    record BlockMeta(Integer layer, String supersededBy, List<String> replaces) {
        static final BlockMeta NONE = new BlockMeta(null, null, List.of());
    }

    record Entity(
            String id,
            String type,
            String canonical,
            List<String> aliases,
            String confidence,
            List<String> sources,
            List<Period> periods,
            List<Relationship> relationships,
            List<Psych> psychBlocks,
            BlockMeta meta
    ) implements BiomlBlock {}

    record Period(
            String id,
            String dateRange,
            String role,
            String description,
            List<Period> subPeriods,
            List<Event> events,
            List<Relationship> relationships,
            List<Psych> psychBlocks,
            BlockMeta meta
    ) implements BiomlBlock {}

    record Event(
            String id,
            String when,
            String where,
            String source,
            String confidence,
            String description,
            List<String> relates,
            List<Participant> participants,
            List<String> grounds,
            String expand,
            BlockMeta meta
    ) implements BiomlBlock {}

    record Participant(
            String entityRef,
            String role,
            List<Psych> psychBlocks
    ) implements BiomlBlock {}

    record Psych(
            List<String> felt,
            List<String> patterns,
            List<String> mechanisms,
            List<String> behavioral,
            List<String> contrasts,
            List<String> triggers,
            Computed computed
    ) implements BiomlBlock {}

    record Computed(
            Map<String, Double> appraisal,
            Map<String, Double> emotions,
            List<String> capsInputs,
            String evidenceWeight
    ) implements BiomlBlock {}

    record Relationship(
            String type,
            String target,
            Map<String, String> metadata
    ) implements BiomlBlock {}

    record Personality(
            String entityRef,
            Map<String, String> disposition,
            Map<String, String> attachment,
            Map<String, Integer> facets,
            BlockMeta meta
    ) implements BiomlBlock {}

    record Cognitive(
            String kind,
            String id,
            String content,
            String holder,
            String confidence,
            String evidenceWeight,
            List<String> sources,
            List<Period> periods,
            BlockMeta meta
    ) implements BiomlBlock {}

    record Theme(
            String kind,
            String id,
            String themeType,
            String description,
            List<String> manifestsIn,
            List<String> relates,
            String evidenceWeight,
            List<Psych> psychBlocks,
            BlockMeta meta
    ) implements BiomlBlock {}

}
