package io.casehub.neocortex.generation.bioml;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class BiomlMerger {

    public record MergeResult<T extends BiomlBlock>(T canonical, T superseded) {}

    public static MergeResult<BiomlBlock.Event> mergeEvents(
            BiomlBlock.Event a, BiomlBlock.Event b, String canonicalId) {
        var pair = orient(a, b, canonicalId);
        var canon = pair.canonical;
        var other = pair.superseded;

        var participants = mergeParticipants(canon.participants(), other.participants());
        var relates = mergeUnique(canon.relates(), other.relates());
        var grounds = mergeUnique(canon.grounds(), other.grounds());

        var merged = new BiomlBlock.Event(
                canon.id(),
                prefer(canon.when(), other.when()),
                prefer(canon.where(), other.where()),
                prefer(canon.source(), other.source()),
                prefer(canon.confidence(), other.confidence()),
                prefer(canon.description(), other.description()),
                relates, participants, grounds,
                canon.expand() != null ? canon.expand() : other.expand(),
                canonMeta(canon, "event", other.id()));

        var superseded = new BiomlBlock.Event(
                other.id(), other.when(), other.where(), other.source(),
                other.confidence(), other.description(), other.relates(),
                other.participants(), other.grounds(), other.expand(),
                supersededMeta(other, "event", canon.id()));

        return new MergeResult<>(merged, superseded);
    }

    public static MergeResult<BiomlBlock.Entity> mergeEntities(
            BiomlBlock.Entity a, BiomlBlock.Entity b, String canonicalId) {
        var pair = orient(a, b, canonicalId);
        var canon = pair.canonical;
        var other = pair.superseded;

        var aliases = mergeUnique(canon.aliases(), other.aliases());
        var periods = new ArrayList<>(canon.periods());
        periods.addAll(other.periods());
        var relationships = new ArrayList<>(canon.relationships());
        relationships.addAll(other.relationships());
        var psychBlocks = new ArrayList<>(canon.psychBlocks());
        psychBlocks.addAll(other.psychBlocks());

        var merged = new BiomlBlock.Entity(
                canon.id(),
                prefer(canon.type(), other.type()),
                prefer(canon.canonical(), other.canonical()),
                aliases,
                prefer(canon.confidence(), other.confidence()),
                mergeUnique(canon.sources(), other.sources()),
                List.copyOf(periods),
                List.copyOf(relationships),
                List.copyOf(psychBlocks),
                canonMeta(canon, "entity", other.id()));

        var superseded = new BiomlBlock.Entity(
                other.id(), other.type(), other.canonical(), other.aliases(),
                other.confidence(), other.sources(), other.periods(),
                other.relationships(), other.psychBlocks(),
                supersededMeta(other, "entity", canon.id()));

        return new MergeResult<>(merged, superseded);
    }

    public static MergeResult<BiomlBlock.Cognitive> mergeCognitives(
            BiomlBlock.Cognitive a, BiomlBlock.Cognitive b, String canonicalId) {
        var pair = orient(a, b, canonicalId);
        var canon = pair.canonical;
        var other = pair.superseded;

        String prefix = canon.kind();
        var sources = mergeUnique(canon.sources(), other.sources());
        var periods = new ArrayList<>(canon.periods());
        periods.addAll(other.periods());

        var merged = new BiomlBlock.Cognitive(
                canon.kind(), canon.id(),
                prefer(canon.content(), other.content()),
                prefer(canon.holder(), other.holder()),
                prefer(canon.confidence(), other.confidence()),
                prefer(canon.evidenceWeight(), other.evidenceWeight()),
                sources, List.copyOf(periods),
                canonMeta(canon, prefix, other.id()));

        var superseded = new BiomlBlock.Cognitive(
                other.kind(), other.id(), other.content(),
                other.holder(), other.confidence(), other.evidenceWeight(),
                other.sources(), other.periods(),
                supersededMeta(other, prefix, canon.id()));

        return new MergeResult<>(merged, superseded);
    }

    public static MergeResult<BiomlBlock.Theme> mergeThemes(
            BiomlBlock.Theme a, BiomlBlock.Theme b, String canonicalId) {
        var pair = orient(a, b, canonicalId);
        var canon = pair.canonical;
        var other = pair.superseded;

        String prefix = canon.kind();
        var manifestsIn = mergeUnique(canon.manifestsIn(), other.manifestsIn());
        var relates = mergeUnique(canon.relates(), other.relates());
        var psychBlocks = new ArrayList<>(canon.psychBlocks());
        psychBlocks.addAll(other.psychBlocks());

        var merged = new BiomlBlock.Theme(
                canon.kind(), canon.id(),
                prefer(canon.themeType(), other.themeType()),
                prefer(canon.description(), other.description()),
                manifestsIn, relates,
                prefer(canon.evidenceWeight(), other.evidenceWeight()),
                List.copyOf(psychBlocks),
                canonMeta(canon, prefix, other.id()));

        var superseded = new BiomlBlock.Theme(
                other.kind(), other.id(), other.themeType(),
                other.description(), other.manifestsIn(), other.relates(),
                other.evidenceWeight(), other.psychBlocks(),
                supersededMeta(other, prefix, canon.id()));

        return new MergeResult<>(merged, superseded);
    }

    static String blockRef(BiomlBlock block) {
        return switch (block) {
            case BiomlBlock.Event e -> "event:" + e.id();
            case BiomlBlock.Entity e -> "entity:" + e.id();
            case BiomlBlock.Cognitive c -> c.kind() + ":" + c.id();
            case BiomlBlock.Theme t -> t.kind() + ":" + t.id();
            case BiomlBlock.Period p -> "period:" + p.id();
            case BiomlBlock.Personality p -> "personality:" + p.entityRef();
            default -> throw new IllegalArgumentException(
                    "Cannot create block ref for " + block.getClass().getSimpleName());
        };
    }

    public static BiomlDocument applyMerges(BiomlDocument doc, List<MergeResult<?>> merges) {
        if (merges.isEmpty()) return doc;

        var replacements = new java.util.HashMap<String, BiomlBlock>();
        for (var merge : merges) {
            replacements.put(blockRef(merge.canonical()), merge.canonical());
            replacements.put(blockRef(merge.superseded()), merge.superseded());
        }

        var entities = doc.entities().stream()
                .map(e -> replaceEntity(e, replacements))
                .toList();
        var periods = doc.periods().stream()
                .map(p -> replacePeriod(p, replacements))
                .toList();
        var cognitives = doc.cognitiveEntries().stream()
                .map(c -> replaceCognitive(c, replacements))
                .toList();
        var themes = doc.themes().stream()
                .map(t -> replaceTheme(t, replacements))
                .toList();

        return new BiomlDocument(doc.header(), entities, periods, cognitives, themes, doc.personality());
    }

    private static BiomlBlock.Entity replaceEntity(BiomlBlock.Entity entity,
                                                     java.util.Map<String, BiomlBlock> replacements) {
        String ref = "entity:" + entity.id();
        BiomlBlock.Entity base = replacements.containsKey(ref)
                ? (BiomlBlock.Entity) replacements.get(ref) : entity;
        var newPeriods = base.periods().stream()
                .map(p -> replacePeriod(p, replacements))
                .toList();
        if (newPeriods.equals(base.periods())) return base;
        return new BiomlBlock.Entity(base.id(), base.type(), base.canonical(), base.aliases(),
                base.confidence(), base.sources(), newPeriods, base.relationships(),
                base.psychBlocks(), base.meta());
    }

    private static BiomlBlock.Period replacePeriod(BiomlBlock.Period period,
                                                     java.util.Map<String, BiomlBlock> replacements) {
        var newEvents = period.events().stream()
                .map(e -> {
                    String ref = "event:" + e.id();
                    return replacements.containsKey(ref) ? (BiomlBlock.Event) replacements.get(ref) : e;
                })
                .toList();
        var newSubPeriods = period.subPeriods().stream()
                .map(p -> replacePeriod(p, replacements))
                .toList();
        if (newEvents.equals(period.events()) && newSubPeriods.equals(period.subPeriods())) return period;
        return new BiomlBlock.Period(period.id(), period.dateRange(), period.description(),
                newSubPeriods, newEvents, period.relationships(), period.psychBlocks(), period.meta());
    }

    private static BiomlBlock.Cognitive replaceCognitive(BiomlBlock.Cognitive cognitive,
                                                           java.util.Map<String, BiomlBlock> replacements) {
        String ref = cognitive.kind() + ":" + cognitive.id();
        return replacements.containsKey(ref) ? (BiomlBlock.Cognitive) replacements.get(ref) : cognitive;
    }

    private static BiomlBlock.Theme replaceTheme(BiomlBlock.Theme theme,
                                                   java.util.Map<String, BiomlBlock> replacements) {
        String ref = theme.kind() + ":" + theme.id();
        return replacements.containsKey(ref) ? (BiomlBlock.Theme) replacements.get(ref) : theme;
    }

    // --- internals ---

    private record Oriented<T>(T canonical, T superseded) {}

    private static <T extends BiomlBlock> Oriented<T> orient(T a, T b, String canonicalId) {
        String idA = blockId(a);
        String idB = blockId(b);
        if (idA.equals(canonicalId)) return new Oriented<>(a, b);
        if (idB.equals(canonicalId)) return new Oriented<>(b, a);
        throw new IllegalArgumentException(
                "canonicalId '" + canonicalId + "' matches neither '" + idA + "' nor '" + idB + "'");
    }

    private static String blockId(BiomlBlock block) {
        return switch (block) {
            case BiomlBlock.Event e -> e.id();
            case BiomlBlock.Entity e -> e.id();
            case BiomlBlock.Cognitive c -> c.id();
            case BiomlBlock.Theme t -> t.id();
            case BiomlBlock.Period p -> p.id();
            case BiomlBlock.Personality p -> p.entityRef();
            default -> throw new IllegalArgumentException(
                    "Cannot extract id from " + block.getClass().getSimpleName());
        };
    }

    private static String blockTypePrefix(BiomlBlock block) {
        return switch (block) {
            case BiomlBlock.Event ignored -> "event";
            case BiomlBlock.Entity ignored -> "entity";
            case BiomlBlock.Cognitive c -> c.kind();
            case BiomlBlock.Theme t -> t.kind();
            case BiomlBlock.Period ignored -> "period";
            case BiomlBlock.Personality ignored -> "personality";
            default -> throw new IllegalArgumentException(
                    "Cannot determine type prefix for " + block.getClass().getSimpleName());
        };
    }

    private static BiomlBlock.BlockMeta canonMeta(BiomlBlock block, String prefix, String supersededId) {
        var replaces = new ArrayList<>(block.meta().replaces());
        replaces.add(prefix + ":" + supersededId);
        return new BiomlBlock.BlockMeta(block.meta().layer(), null, List.copyOf(replaces));
    }

    private static BiomlBlock.BlockMeta supersededMeta(BiomlBlock block, String prefix, String canonicalId) {
        return new BiomlBlock.BlockMeta(block.meta().layer(), prefix + ":" + canonicalId, block.meta().replaces());
    }

    private static String prefer(String primary, String fallback) {
        return !primary.isEmpty() ? primary : fallback;
    }

    private static List<String> mergeUnique(List<String> a, List<String> b) {
        var result = new LinkedHashSet<>(a);
        result.addAll(b);
        return List.copyOf(result);
    }

    private static List<BiomlBlock.Participant> mergeParticipants(
            List<BiomlBlock.Participant> canonical, List<BiomlBlock.Participant> other) {
        var result = new ArrayList<>(canonical);
        var existingRefs = new LinkedHashSet<String>();
        for (var p : canonical) existingRefs.add(p.entityRef());
        for (var p : other) {
            if (!existingRefs.contains(p.entityRef())) {
                result.add(p);
            }
        }
        return List.copyOf(result);
    }
}
