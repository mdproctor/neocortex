package io.casehub.neocortex.generation.bioml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;

public class SeedRestructurePhase {

    public record PhaseResult(
            BiomlDocument document,
            BiomlDuplicateDetector.DeduplicationResult deduplicationResult
    ) {}

    public static PhaseResult execute(List<String> scopeFragments, LlmMergeReviewer reviewer) {
        if (scopeFragments.isEmpty()) {
            throw new IllegalArgumentException("No scope fragments to restructure");
        }

        List<BiomlDocument> docs = scopeFragments.stream()
                .map(f -> BiomlSchemaValidator.validate(f).cleanedText())
                .map(BiomlParser::parse)
                .toList();

        BiomlDocument assembled = assembleDocuments(docs);

        var dedupResult = BiomlDuplicateDetector.deduplicate(assembled, reviewer);
        BiomlDocument deduped = BiomlMerger.applyMerges(assembled, dedupResult.merges());

        return new PhaseResult(deduped, dedupResult);
    }

    static BiomlDocument assembleDocuments(List<BiomlDocument> docs) {
        if (docs.isEmpty()) throw new IllegalArgumentException("No documents to assemble");
        if (docs.size() == 1) return docs.getFirst();

        var header = mergeHeaders(docs);
        var entities = mergeEntitiesById(docs);
        var periods = mergePeriodsById(docs);
        var cognitives = mergeCognitivesById(docs);
        var themes = mergeThemesById(docs);
        var ambivalentTensions = mergeAmbivalentTensionsById(docs);
        var personality = docs.stream()
                .map(BiomlDocument::personality)
                .filter(p -> p != null)
                .findFirst()
                .orElse(null);

        return new BiomlDocument(header, entities, periods, cognitives, themes, ambivalentTensions, personality);
    }

    private static BiomlDocument.Header mergeHeaders(List<BiomlDocument> docs) {
        var first = docs.getFirst().header();
        var sources = new LinkedHashSet<String>();
        for (var doc : docs) sources.addAll(doc.header().sources());
        return new BiomlDocument.Header(
                first.version(), first.subject(), first.subjectName(),
                List.copyOf(sources), first.layer());
    }

    private static List<BiomlBlock.Entity> mergeEntitiesById(List<BiomlDocument> docs) {
        var grouped = new LinkedHashMap<String, List<BiomlBlock.Entity>>();
        for (var doc : docs) {
            for (var entity : doc.entities()) {
                grouped.computeIfAbsent(entity.id(), k -> new ArrayList<>()).add(entity);
            }
        }
        return grouped.values().stream()
                .map(SeedRestructurePhase::combineEntities)
                .toList();
    }

    private static BiomlBlock.Entity combineEntities(List<BiomlBlock.Entity> sameId) {
        var first = sameId.getFirst();
        if (sameId.size() == 1) return first;

        var aliases = new LinkedHashSet<>(first.aliases());
        var periods = new ArrayList<>(first.periods());
        var relationships = new ArrayList<>(first.relationships());
        var psychBlocks = new ArrayList<>(first.psychBlocks());
        var sources = new LinkedHashSet<>(first.sources());

        for (int i = 1; i < sameId.size(); i++) {
            var other = sameId.get(i);
            aliases.addAll(other.aliases());
            periods.addAll(other.periods());
            relationships.addAll(other.relationships());
            psychBlocks.addAll(other.psychBlocks());
            sources.addAll(other.sources());
        }

        String type = firstNonEmpty(sameId.stream().map(BiomlBlock.Entity::type).toList());
        String canonical = firstNonEmpty(sameId.stream().map(BiomlBlock.Entity::canonical).toList());
        String confidence = firstNonEmpty(sameId.stream().map(BiomlBlock.Entity::confidence).toList());

        return new BiomlBlock.Entity(
                first.id(), type, canonical,
                List.copyOf(aliases), confidence,
                List.copyOf(sources),
                List.copyOf(periods),
                List.copyOf(relationships),
                List.copyOf(psychBlocks),
                first.meta());
    }

    private static List<BiomlBlock.Period> mergePeriodsById(List<BiomlDocument> docs) {
        var grouped = new LinkedHashMap<String, List<BiomlBlock.Period>>();
        for (var doc : docs) {
            for (var period : doc.periods()) {
                grouped.computeIfAbsent(period.id(), k -> new ArrayList<>()).add(period);
            }
        }
        return grouped.values().stream()
                .map(SeedRestructurePhase::combinePeriods)
                .toList();
    }

    private static BiomlBlock.Period combinePeriods(List<BiomlBlock.Period> sameId) {
        var first = sameId.getFirst();
        if (sameId.size() == 1) return first;

        var subPeriods = new ArrayList<>(first.subPeriods());
        var events = new ArrayList<>(first.events());
        var relationships = new ArrayList<>(first.relationships());
        var psychBlocks = new ArrayList<>(first.psychBlocks());

        for (int i = 1; i < sameId.size(); i++) {
            var other = sameId.get(i);
            subPeriods.addAll(other.subPeriods());
            events.addAll(other.events());
            relationships.addAll(other.relationships());
            psychBlocks.addAll(other.psychBlocks());
        }

        return new BiomlBlock.Period(
                first.id(), first.dateRange(),
                first.role() != null ? first.role() : sameId.stream()
                        .map(BiomlBlock.Period::role)
                        .filter(r -> r != null).findFirst().orElse(null),
                first.description().isEmpty() ? sameId.stream()
                        .map(BiomlBlock.Period::description)
                        .filter(d -> !d.isEmpty()).findFirst().orElse("")
                        : first.description(),
                List.copyOf(subPeriods), List.copyOf(events),
                List.copyOf(relationships), List.copyOf(psychBlocks),
                first.meta());
    }

    private static List<BiomlBlock.Cognitive> mergeCognitivesById(List<BiomlDocument> docs) {
        var grouped = new LinkedHashMap<String, List<BiomlBlock.Cognitive>>();
        for (var doc : docs) {
            for (var c : doc.cognitiveEntries()) {
                String key = c.kind() + ":" + c.id();
                grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
            }
        }
        return grouped.values().stream()
                .map(SeedRestructurePhase::combineCognitives)
                .toList();
    }

    private static BiomlBlock.Cognitive combineCognitives(List<BiomlBlock.Cognitive> sameId) {
        var first = sameId.getFirst();
        if (sameId.size() == 1) return first;

        var sources = new LinkedHashSet<>(first.sources());
        var periods = new ArrayList<>(first.periods());
        for (int i = 1; i < sameId.size(); i++) {
            sources.addAll(sameId.get(i).sources());
            periods.addAll(sameId.get(i).periods());
        }

        return new BiomlBlock.Cognitive(
                first.kind(), first.id(),
                first.content().isEmpty() ? sameId.stream()
                        .map(BiomlBlock.Cognitive::content)
                        .filter(c -> !c.isEmpty()).findFirst().orElse("")
                        : first.content(),
                first.holder(), first.confidence(), first.evidenceWeight(),
                List.copyOf(sources), List.copyOf(periods), first.meta());
    }

    private static List<BiomlBlock.Theme> mergeThemesById(List<BiomlDocument> docs) {
        var grouped = new LinkedHashMap<String, List<BiomlBlock.Theme>>();
        for (var doc : docs) {
            for (var t : doc.themes()) {
                String key = t.kind() + ":" + t.id();
                grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
            }
        }
        return grouped.values().stream()
                .map(SeedRestructurePhase::combineThemes)
                .toList();
    }

    private static BiomlBlock.Theme combineThemes(List<BiomlBlock.Theme> sameId) {
        var first = sameId.getFirst();
        if (sameId.size() == 1) return first;

        var manifestsIn = new LinkedHashSet<>(first.manifestsIn());
        var relates = new LinkedHashSet<>(first.relates());
        var psychBlocks = new ArrayList<>(first.psychBlocks());
        for (int i = 1; i < sameId.size(); i++) {
            manifestsIn.addAll(sameId.get(i).manifestsIn());
            relates.addAll(sameId.get(i).relates());
            psychBlocks.addAll(sameId.get(i).psychBlocks());
        }

        return new BiomlBlock.Theme(
                first.kind(), first.id(), first.themeType(),
                first.description().isEmpty() ? sameId.stream()
                        .map(BiomlBlock.Theme::description)
                        .filter(d -> !d.isEmpty()).findFirst().orElse("")
                        : first.description(),
                List.copyOf(manifestsIn), List.copyOf(relates),
                first.evidenceWeight(), List.copyOf(psychBlocks), first.meta());
    }


    private static List<BiomlBlock.AmbivalentTension> mergeAmbivalentTensionsById(List<BiomlDocument> docs) {
        var byId = new LinkedHashMap<String, BiomlBlock.AmbivalentTension>();
        for (var doc : docs) {
            for (var t : doc.ambivalentTensions()) {
                byId.merge(t.id(), t, (existing, incoming) -> new BiomlBlock.AmbivalentTension(
                        incoming.id(),
                        incoming.subject().isEmpty() ? existing.subject() : incoming.subject(),
                        incoming.approach() != null ? incoming.approach() : existing.approach(),
                        incoming.avoidance() != null ? incoming.avoidance() : existing.avoidance(),
                        incoming.meta()));
            }
        }
        return List.copyOf(byId.values());
    }

    private static String firstNonEmpty(List<String> values) {
        for (var v : values) {
            if (v != null && !v.isEmpty()) return v;
        }
        return "";
    }
}
