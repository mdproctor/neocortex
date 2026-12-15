package io.casehub.neocortex.generation.bioml;

import java.util.List;
import java.util.Map;

public sealed interface BiomlBlock {

    record Entity(
        String id,
        String type,
        String canonical,
        List<String> aliases,
        String confidence,
        List<String> sources,
        List<Period> periods,
        List<Relationship> relationships,
        List<Psych> psychBlocks
    ) implements BiomlBlock {}

    record Period(
        String id,
        String dateRange,
        String description,
        List<Period> subPeriods,
        List<Event> events,
        List<Relationship> relationships,
        List<Psych> psychBlocks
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
        String expand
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
        Map<String, Integer> facets
    ) implements BiomlBlock {}

    record Cognitive(
        String kind,
        String id,
        String content,
        String holder,
        String confidence,
        String evidenceWeight,
        List<String> sources,
        List<Period> periods
    ) implements BiomlBlock {}
}
