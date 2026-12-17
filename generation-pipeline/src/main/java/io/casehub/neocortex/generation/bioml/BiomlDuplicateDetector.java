package io.casehub.neocortex.generation.bioml;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class BiomlDuplicateDetector {

    public record CandidatePair<T>(T a, T b, double score) {}

    public static List<CandidatePair<BiomlBlock.Event>> findEventCandidates(List<BiomlBlock.Event> events) {
        var active = events.stream().filter(e -> e.meta().supersededBy() == null).toList();
        var candidates = new ArrayList<CandidatePair<BiomlBlock.Event>>();

        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size(); j++) {
                var a = active.get(i);
                var b = active.get(j);
                double score = scoreEventPair(a, b);
                if (score > 0) {
                    candidates.add(new CandidatePair<>(a, b, score));
                }
            }
        }
        return candidates;
    }

    public static List<CandidatePair<BiomlBlock.Entity>> findEntityCandidates(List<BiomlBlock.Entity> entities) {
        var active = entities.stream().filter(e -> e.meta().supersededBy() == null).toList();
        var candidates = new ArrayList<CandidatePair<BiomlBlock.Entity>>();

        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size(); j++) {
                var a = active.get(i);
                var b = active.get(j);
                if (entityNamesMatch(a, b)) {
                    candidates.add(new CandidatePair<>(a, b, 1.0));
                }
            }
        }
        return candidates;
    }

    public static List<CandidatePair<BiomlBlock.Cognitive>> findCognitiveCandidates(
            List<BiomlBlock.Cognitive> cognitives) {
        var active = cognitives.stream().filter(c -> c.meta().supersededBy() == null).toList();
        var candidates = new ArrayList<CandidatePair<BiomlBlock.Cognitive>>();

        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size(); j++) {
                var a = active.get(i);
                var b = active.get(j);
                if (!a.kind().equals(b.kind())) continue;
                double sim = textSimilarity(a.content(), b.content());
                if (sim > 0.5) {
                    candidates.add(new CandidatePair<>(a, b, sim));
                }
            }
        }
        return candidates;
    }

    public static List<CandidatePair<BiomlBlock.Theme>> findThemeCandidates(List<BiomlBlock.Theme> themes) {
        var active = themes.stream().filter(t -> t.meta().supersededBy() == null).toList();
        var candidates = new ArrayList<CandidatePair<BiomlBlock.Theme>>();

        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size(); j++) {
                var a = active.get(i);
                var b = active.get(j);
                if (!a.kind().equals(b.kind())) continue;
                double idSim = textSimilarity(a.id(), b.id());
                double descSim = textSimilarity(a.description(), b.description());
                double score = Math.max(idSim, descSim);
                if (score > 0.5) {
                    candidates.add(new CandidatePair<>(a, b, score));
                }
            }
        }
        return candidates;
    }

    public static List<CandidatePair<?>> findAllCandidates(BiomlDocument doc) {
        var all = new ArrayList<CandidatePair<?>>();
        all.addAll(findEntityCandidates(doc.entities()));
        all.addAll(findThemeCandidates(doc.themes()));
        all.addAll(findCognitiveCandidates(doc.cognitiveEntries()));

        var allEvents = new ArrayList<BiomlBlock.Event>();
        collectEvents(doc.periods(), allEvents);
        for (var entity : doc.entities()) {
            collectEvents(entity.periods(), allEvents);
        }
        all.addAll(findEventCandidates(allEvents));

        return all;
    }

    public record DeduplicationResult(
            List<BiomlMerger.MergeResult<?>> merges,
            List<CandidatePair<?>> keptPairs
    ) {}

    public static DeduplicationResult deduplicate(BiomlDocument doc, LlmMergeReviewer reviewer) {
        var candidates = findAllCandidates(doc);
        var merges     = new ArrayList<BiomlMerger.MergeResult<?>>();
        var keptPairs  = new ArrayList<CandidatePair<?>>();

        for (var pair : candidates) {
            var decision = reviewer.review((BiomlBlock) pair.a(), (BiomlBlock) pair.b());
            switch (decision) {
                case LlmMergeReviewer.MergeDecision.Merge m -> merges.add(mergePair(pair, m.canonicalId()));
                case LlmMergeReviewer.MergeDecision.KeepBoth ignored -> keptPairs.add(pair);
            }
        }
        return new DeduplicationResult(List.copyOf(merges), List.copyOf(keptPairs));
    }

    public static BiomlDocument deduplicateDocument(BiomlDocument doc, LlmMergeReviewer reviewer) {
        var result = deduplicate(doc, reviewer);
        return BiomlMerger.applyMerges(doc, result.merges());
    }

    public static java.util.Optional<BiomlMerger.MergeResult<BiomlBlock.Event>> checkEventDuplicate(
            BiomlBlock.Event newEvent, List<BiomlBlock.Event> existing, LlmMergeReviewer reviewer) {
        for (var existingEvent : existing) {
            if (existingEvent.meta().supersededBy() != null) {continue;}
            double score = scoreEventPair(newEvent, existingEvent);
            if (score > 0) {
                var decision = reviewer.review(newEvent, existingEvent);
                if (decision instanceof LlmMergeReviewer.MergeDecision.Merge m) {
                    return java.util.Optional.of(BiomlMerger.mergeEvents(newEvent, existingEvent, m.canonicalId()));
                }
            }
        }
        return java.util.Optional.empty();
    }

    @SuppressWarnings("unchecked")
    private static BiomlMerger.MergeResult<?> mergePair(CandidatePair<?> pair, String canonicalId) {
        var a = pair.a();
        return switch (a) {
            case BiomlBlock.Event ea -> BiomlMerger.mergeEvents(ea, (BiomlBlock.Event) pair.b(), canonicalId);
            case BiomlBlock.Entity ea -> BiomlMerger.mergeEntities(ea, (BiomlBlock.Entity) pair.b(), canonicalId);
            case BiomlBlock.Cognitive ca -> BiomlMerger.mergeCognitives(ca, (BiomlBlock.Cognitive) pair.b(), canonicalId);
            case BiomlBlock.Theme ta -> BiomlMerger.mergeThemes(ta, (BiomlBlock.Theme) pair.b(), canonicalId);
            default -> throw new IllegalArgumentException("Cannot merge " + a.getClass().getSimpleName());
        };
    }


    private static void collectEvents(List<BiomlBlock.Period> periods, List<BiomlBlock.Event> events) {
        for (var period : periods) {
            events.addAll(period.events());
            collectEvents(period.subPeriods(), events);
        }
    }

    static boolean datesOverlap(String when1, String when2) {
        if (when1.isEmpty() || when2.isEmpty()) return false;

        int[] range1 = parseDateRange(when1);
        int[] range2 = parseDateRange(when2);

        if (range1 == null || range2 == null) return false;

        return range1[0] <= range2[1] && range2[0] <= range1[1];
    }

    static double textSimilarity(String a, String b) {
        if (a.isEmpty() && b.isEmpty()) return 1.0;
        if (a.isEmpty() || b.isEmpty()) return 0.0;

        Set<String> wordsA = tokenize(a);
        Set<String> wordsB = tokenize(b);

        var intersection = new HashSet<>(wordsA);
        intersection.retainAll(wordsB);

        var union = new HashSet<>(wordsA);
        union.addAll(wordsB);

        if (union.isEmpty()) return 0.0;
        return (double) intersection.size() / union.size();
    }

    private static double scoreEventPair(BiomlBlock.Event a, BiomlBlock.Event b) {
        if (!datesOverlap(a.when(), b.when())) return 0;

        Set<String> participantsA = new HashSet<>(a.participants().stream()
                .map(BiomlBlock.Participant::entityRef).toList());
        Set<String> participantsB = new HashSet<>(b.participants().stream()
                .map(BiomlBlock.Participant::entityRef).toList());

        var intersection = new HashSet<>(participantsA);
        intersection.retainAll(participantsB);

        boolean hasParticipantOverlap = !intersection.isEmpty();
        double idSimilarity = textSimilarity(a.id(), b.id());

        if (!hasParticipantOverlap && idSimilarity < 0.5) return 0;

        double score = 0.0;
        if (hasParticipantOverlap) score += 0.5;
        if (idSimilarity > 0.5) score += idSimilarity * 0.5;

        return score;
    }

    private static boolean entityNamesMatch(BiomlBlock.Entity a, BiomlBlock.Entity b) {
        if (a.canonical().equalsIgnoreCase(b.canonical()) && !a.canonical().isEmpty()) return true;

        Set<String> namesA = allNames(a);
        Set<String> namesB = allNames(b);

        var intersection = new HashSet<>(namesA);
        intersection.retainAll(namesB);

        return !intersection.isEmpty();
    }

    private static Set<String> allNames(BiomlBlock.Entity entity) {
        var names = new HashSet<String>();
        if (!entity.canonical().isEmpty()) names.add(entity.canonical().toLowerCase());
        if (!entity.id().isEmpty()) names.add(entity.id().toLowerCase());
        for (String alias : entity.aliases()) {
            names.add(alias.toLowerCase());
        }
        return names;
    }

    private static Set<String> tokenize(String text) {
        var words = new HashSet<String>();
        for (String word : text.toLowerCase().split("[\\s_-]+")) {
            String trimmed = word.replaceAll("[^a-z0-9]", "");
            if (!trimmed.isEmpty()) words.add(trimmed);
        }
        return words;
    }

    private static int[] parseDateRange(String when) {
        when = when.trim();
        if (when.isEmpty()) return null;

        try {
            if (when.contains("-")) {
                String[] parts = when.split("-", 2);
                if (parts.length == 2) {
                    int start = parseYear(parts[0].trim());
                    int end = parseYear(parts[1].trim());
                    if (start > 0 && end > 0) return new int[]{start, end};
                }
            }
            int year = parseYear(when);
            if (year > 0) return new int[]{year, year};
        } catch (NumberFormatException ignored) {}
        return null;
    }

    private static int parseYear(String s) {
        s = s.trim().replaceAll("[^0-9]", "");
        if (s.isEmpty()) return 0;
        return Integer.parseInt(s);
    }
}
