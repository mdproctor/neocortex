package io.casehub.neocortex.cognitive.tck.game;

import io.casehub.neocortex.caps.engine.VolatileCapsEngine;
import io.casehub.neocortex.cognition.appraisal.AppraisalResult;
import io.casehub.neocortex.cognition.appraisal.EmotionMapper;
import io.casehub.neocortex.cognition.appraisal.ProspectEmotions;
import io.casehub.neocortex.cognition.appraisal.SecDimensions;
import io.casehub.neocortex.cognition.appraisal.SecResult;
import io.casehub.neocortex.cognition.coping.CopingStrategy;
import io.casehub.neocortex.cognition.coping.CopingStrategyPredictor;
import io.casehub.neocortex.cognition.regulation.CognitiveLoadLevel;
import io.casehub.neocortex.cognition.regulation.EmotionRegulationStrategy;
import io.casehub.neocortex.cognition.regulation.RegulationCascadeConfig;
import io.casehub.neocortex.cognition.regulation.RegulationStrategyPredictor;
import io.casehub.neocortex.cognition.situational.DetectionResult;
import io.casehub.neocortex.cognition.situational.SituationalDetector;
import io.casehub.neocortex.cognition.situational.SituationalEvidence;
import io.casehub.neocortex.cognition.situational.SituationalMode;
import io.casehub.neocortex.cognition.situational.SituationalPersonalityConfigLoader;
import io.casehub.neocortex.cognitive.AlmaPadTable;
import io.casehub.neocortex.cognitive.CognitiveEmotion;
import io.casehub.neocortex.cognitive.EmotionSource;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.cognitive.index.CognitiveDefaults;
import io.casehub.neocortex.cognitive.index.CognitiveDerivationEngine;
import io.casehub.neocortex.cognitive.index.CopingDefaults;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.RegulationDefaults;
import io.casehub.neocortex.cognitive.tck.Kit;

import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * What the engine's own arithmetic makes of the cast and the situations: no model, no store, no host. It shows what
 * can be reached, not that a model would show it. {@link #main} prints the numbers of {@code GAME.md}, section 5;
 * {@link GameCoverageTest} fails when a claim of the files does not hold.
 */
final class GameReach {

    private static final Instant NOW = Instant.parse("2026-12-26T00:00:00Z");
    static final long SEED = 1419;

    final Game game;
    private final VolatileCapsEngine caps = new VolatileCapsEngine();
    private final SituationalDetector detector =
            new SituationalDetector(new SituationalPersonalityConfigLoader().loadFromClasspath("situational-personality.yaml"));

    GameReach(Game game) {this.game = game;}

    // ---- what the derivation makes of a make-up ----

    CognitiveDefaults derive(Game.MakeUp m) {return CognitiveDerivationEngine.derive(game.descriptor(m));}

    /** Weights the derivation leaves out when they are not moved, and the scorer then reads as 1. */
    private static final List<String> ONE_WHEN_LEFT_OUT = List.of("arousalTrajectory", "valence", "attentionalCapture");

    /** Every number of the derived mind, by path. */
    Map<String, Double> values(Game.MakeUp m) {
        var out = new LinkedHashMap<String, Double>();
        flatten("", derive(m), out, 0);
        ONE_WHEN_LEFT_OUT.forEach(w -> out.putIfAbsent("cognitiveResourceDefaults.recurringThoughtConfig.symptomWeights[" + w + "]", 1.0));
        return out;
    }

    private static void flatten(String path, Object o, Map<String, Double> out, int depth) {
        if (o == null || depth > 7 || o instanceof String || o instanceof Enum<?> || o instanceof PersonalityFacet) {return;}
        switch (o) {
            case Number n -> out.put(path, n.doubleValue());
            case Boolean b -> out.put(path, b ? 1.0 : 0.0);
            case Duration d -> out.put(path, (double) d.toSeconds());
            case Optional<?> op -> op.ifPresent(v -> flatten(path, v, out, depth + 1));
            case Map<?, ?> m -> m.forEach((k, v) -> flatten(path + "[" + k + "]", v, out, depth + 1));
            case Collection<?> c -> {
                int i = 0;
                for (Object v : c) {flatten(path + "#" + i++, v, out, depth + 1);}
            }
            default -> {
                if (!o.getClass().isRecord() || path.endsWith("descriptor")) {return;}
                for (RecordComponent rc : o.getClass().getRecordComponents()) {
                    if (rc.getName().equals("personalityFacets") || rc.getName().equals("descriptor")) {continue;}
                    try {
                        rc.getAccessor().setAccessible(true);
                        flatten(path.isEmpty() ? rc.getName() : path + "." + rc.getName(), rc.getAccessor().invoke(o), out, depth + 1);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(path, e);
                    }
                }
            }
        }
    }

    /** The lowest and highest each value takes over plausible people: coordinate search from three starts. */
    Map<String, double[]> range() {
        var range = new TreeMap<String, double[]>();
        var starts = new ArrayList<Game.MakeUp>(List.of(game.ordinary()));
        var r = new SplittableRandom(SEED);
        for (int i = 0; i < 2; i++) {starts.add(game.drawn(r));}
        for (int i = 0; i < 3000; i++) {note(range, values(game.blind(r, r.nextInt(1, 25))));}
        var names = List.copyOf(range.keySet());
        names.parallelStream().forEach(v -> {
            for (var start : starts) {
                for (int sign : new int[] {-1, 1}) {climb(start, v, sign, range);}
            }
        });
        range.values().removeIf(b -> b[1] - b[0] < 1e-9);
        return range;
    }

    private void climb(Game.MakeUp start, String value, int sign, Map<String, double[]> range) {
        var best = start.copy();
        double top = sign * values(best).getOrDefault(value, Double.NaN);
        for (boolean better = true; better; ) {
            better = false;
            for (var next : neighbours(best)) {
                double v = sign * values(next).getOrDefault(value, Double.NaN);
                if (v > top + 1e-12 || Double.isNaN(top)) {
                    if (Double.isNaN(v)) {continue;}
                    top = v;
                    best = next;
                    better = true;
                }
            }
        }
        if (Double.isNaN(top)) {return;}
        double t = sign * top;
        synchronized (range) {
            var b = range.get(value);
            b[0] = Math.min(b[0], t);
            b[1] = Math.max(b[1], t);
        }
    }

    private List<Game.MakeUp> neighbours(Game.MakeUp m) {
        var out = new ArrayList<Game.MakeUp>();
        for (int i = 0; i < m.z().length; i++) {
            for (double z : new double[] {game.floor[i], 0, Game.TOP}) {
                if (m.z()[i] != z) {var c = m.copy(); c.z()[i] = z; out.add(c);}
            }
        }
        for (int i = 0; i < m.axes().length; i++) {
            for (int t = 0; t < Game.AXES.get(i).size(); t++) {
                if (m.axes()[i] != t) {var c = m.copy(); c.axes()[i] = t; out.add(c);}
            }
        }
        for (int i = 0; i < m.functions().length; i++) {
            for (double w : new double[] {0.1, 0.9}) {
                if (m.functions()[i] != w) {var c = m.copy(); c.functions()[i] = w; out.add(c);}
            }
        }
        return out;
    }

    private static void note(Map<String, double[]> range, Map<String, Double> values) {
        values.forEach((k, v) -> {
            if (v.isNaN()) {return;}
            var b = range.computeIfAbsent(k, x -> new double[] {v, v});
            b[0] = Math.min(b[0], v);
            b[1] = Math.max(b[1], v);
        });
    }

    /** How a set of people covers the range: per value, the share between its lowest and its highest person. */
    record Spread(Map<String, Double> share, double closest, String closestPair, double[][] distance) {
        double mean() {return share.values().stream().mapToDouble(d -> d).average().orElse(0);}
        long atLeast(double s) {return share.values().stream().filter(d -> d >= s - 1e-9).count();}
    }

    Spread spread(List<Game.MakeUp> people, Map<String, double[]> range) {
        var values = people.stream().map(this::values).toList();
        var share = new TreeMap<String, Double>();
        range.forEach((k, b) -> {
            var at = values.stream().map(v -> v.get(k)).filter(v -> v != null && !v.isNaN()).mapToDouble(d -> d).summaryStatistics();
            share.put(k, at.getCount() == 0 ? 0 : (at.getMax() - at.getMin()) / (b[1] - b[0]));
        });
        int n = people.size();
        var d = new double[n][n];
        double closest = Double.MAX_VALUE;
        String pair = "";
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                d[i][j] = d[j][i] = distance(values.get(i), values.get(j), range);
                if (d[i][j] < closest) {closest = d[i][j]; pair = i + "," + j;}
            }
        }
        return new Spread(share, closest, pair, d);
    }

    /** Root mean square difference, each value measured against its range. */
    static double distance(Map<String, Double> a, Map<String, Double> b, Map<String, double[]> range) {
        double sum = 0;
        for (var e : range.entrySet()) {
            double x = a.getOrDefault(e.getKey(), 0.0), y = b.getOrDefault(e.getKey(), 0.0), w = e.getValue()[1] - e.getValue()[0];
            sum += (x - y) * (x - y) / (w * w);
        }
        return Math.sqrt(sum / range.size());
    }

    /** People in the order to add them to a small game: each next one is the farthest from those already in. */
    static List<Integer> farthestFirst(double[][] d) {
        int n = d.length, a = 0, b = 1;
        for (int i = 0; i < n; i++) {for (int j = i + 1; j < n; j++) {if (d[i][j] > d[a][b]) {a = i; b = j;}}}
        var order = new ArrayList<>(List.of(a, b));
        while (order.size() < n) {
            order.add(IntStream.range(0, n).filter(i -> !order.contains(i)).boxed()
                               .max(Comparator.comparingDouble(i -> order.stream().mapToDouble(o -> d[i][o]).min().orElse(0))).orElseThrow());
        }
        return order;
    }

    // ---- what a situation brings out ----

    static AppraisalResult appraise(Map<String, Object> situation) {
        var dims = Game.numbers(situation.get("appraisal"));
        var checks = List.of(new SecResult("set by hand", dims));
        var raw = new AppraisalResult(EmotionMapper.mapEmotions(checks, "person", NOW), EmotionMapper.mapTendencies(checks), null, "", dims);
        var prior = Game.numbers(situation.get("prior"));
        return ProspectEmotions.resolve(raw, new ProspectEmotions.Prior(prior.getOrDefault("fear", 0.0), prior.getOrDefault("hope", 0.0)), NOW);
    }

    static Set<EmotionType> feelings(Map<String, Object> situation) {
        return appraise(situation).emotions().stream().map(CognitiveEmotion::type).collect(Collectors.toCollection(() -> EnumSet.noneOf(EmotionType.class)));
    }

    /** What each part would ask for, over every person in every situation. */
    record Asked(Set<CopingStrategy> copingByRule, Set<EmotionRegulationStrategy> regulationByRule,
                 Set<CopingStrategy> copingByCaps, Set<EmotionRegulationStrategy> regulationByCaps,
                 Map<SituationalMode, Set<String>> modes, Map<SituationalMode, Set<String>> winners) {}

    Asked asked() {
        var asked = new Asked(EnumSet.noneOf(CopingStrategy.class), EnumSet.noneOf(EmotionRegulationStrategy.class),
                              EnumSet.noneOf(CopingStrategy.class), EnumSet.noneOf(EmotionRegulationStrategy.class), new TreeMap<>(), new TreeMap<>());
        var cascade = RegulationCascadeConfig.defaults();
        for (var p : game.people) {
            var d = derive(p.makeUp());
            var axes = Game.axes(p.makeUp());
            var state = caps.initializeAgent("game", p.id(), axes, d.copingDefaults());
            var rest = caps.settle(state, Map.of()).activations();
            for (var s : game.situations) {
                var felt = appraise(s);
                for (var load : loads()) {
                    if (!felt.emotions().isEmpty()) {
                        new CopingStrategyPredictor().predict(d.copingDefaults(), felt.secDimensions(), felt.emotions(), axes, load)
                                                     .ifPresent(c -> asked.copingByRule.add(c.strategy()));
                        var peak = felt.emotions().stream().max(Comparator.comparingDouble(CognitiveEmotion::intensity)).orElseThrow();
                        new RegulationStrategyPredictor().predict(d.regulationDefaults(), axes, peak.type(), peak.intensity(), 0.0, load)
                                                         .ifPresent(c -> asked.regulationByRule.add(c.strategy()));
                    }
                }
                var inputs = Game.numbers(s.get("inputs"));
                var settled = caps.settle(state, inputs);
                var coping = settled.attractors().stream().filter(a -> a.category().equals("coping"))
                                    .sorted(Comparator.comparingDouble(a -> -a.strength())).toList();
                if (!coping.isEmpty() && coping.getFirst().strength() >= cascade.regulationConfidenceThreshold()
                    && (coping.size() < 2 || coping.get(0).strength() - coping.get(1).strength() >= cascade.regulationDominanceMargin())) {
                    String node = coping.getFirst().nodeId();
                    asked.copingByCaps.add("coping_acceptance".equals(node) ? CopingStrategy.ACCEPTANCE : CopingStrategy.valueOf(node.toUpperCase(Locale.ROOT)));
                }
                for (var r : EmotionRegulationStrategy.values()) {
                    String node = r.name().toLowerCase(Locale.ROOT);
                    double at = settled.attractors().stream().filter(a -> a.category().equals("regulation") && a.nodeId().equals(node))
                                       .mapToDouble(a -> a.strength()).findFirst()
                                       .orElse(settled.activations().getOrDefault(node, 0.0) - rest.getOrDefault(node, 0.0));
                    if (at >= cascade.regulationConfidenceThreshold()) {asked.regulationByCaps.add(r);}
                }
                var seen = detector.detect(SituationalEvidence.builder().situationInputs(inputs).capsMediating(settled.activations()).capsRest(rest)
                                                              .secDimensions(felt.secDimensions()).interlocutor(0.0).build(), DetectionResult.initial(), 0);
                for (var m : SituationalMode.values()) {
                    if (seen.isEngaged(m)) {asked.modes.computeIfAbsent(m, x -> new java.util.TreeSet<>()).add((String) s.get("id"));}
                    if (seen.winner(m.group()) == m) {asked.winners.computeIfAbsent(m, x -> new java.util.TreeSet<>()).add((String) s.get("id"));}
                }
            }
        }
        return asked;
    }

    private static List<CognitiveLoadLevel> loads() {
        var out = new ArrayList<CognitiveLoadLevel>(Arrays.asList(CognitiveLoadLevel.values()));
        out.add(null);
        return out;
    }

    /** What the two predictors can name at all, over random inputs of every kind. */
    static Asked anything(int draws) {
        var r = new SplittableRandom(SEED);
        var coping = EnumSet.noneOf(CopingStrategy.class);
        var regulation = EnumSet.noneOf(EmotionRegulationStrategy.class);
        var types = EmotionType.values();
        var loads = loads();
        for (int i = 0; i < draws; i++) {
            var axes = Game.axes(new Game.MakeUp(new double[0], IntStream.range(0, 5).map(a -> r.nextInt(Game.AXES.get(a).size())).toArray(), new double[0]));
            var cd = new CopingDefaults(r.nextDouble(), r.nextDouble(), r.nextDouble(), r.nextDouble(), r.nextDouble(), r.nextDouble(), r.nextDouble(), r.nextDouble());
            var type = types[r.nextInt(types.length)];
            double at = r.nextDouble();
            var load = loads.get(r.nextInt(loads.size()));
            var checks = List.of(new SecResult("any", Map.of(SecDimensions.CONTROLLABILITY, r.nextDouble())));
            var felt = List.of(emotion(type, at));
            new CopingStrategyPredictor().predict(cd, EmotionMapper.mergeDimensions(checks), felt, axes, load).ifPresent(c -> coping.add(c.strategy()));
            new RegulationStrategyPredictor().predict(new RegulationDefaults(r.nextDouble(), r.nextDouble(), r.nextDouble(), r.nextDouble()),
                                                      axes, type, at, r.nextDouble(), load).ifPresent(c -> regulation.add(c.strategy()));
        }
        return new Asked(coping, regulation, Set.of(), Set.of(), Map.of(), Map.of());
    }

    // ---- the report ----

    public static void main(String[] args) {
        var reach = new GameReach(new Game(args.length > 0 ? Path.of(args[0]) : Kit.locate().resolve("game")));
        var game = reach.game;
        var range = reach.range();
        System.out.println("derived values: " + reach.values(game.ordinary()).size() + "; that plausible people can move: " + range.size());
        var cast = game.people.stream().map(Game.Person::makeUp).toList();
        var spread = reach.spread(cast, range);
        System.out.printf("cast: mean share %.3f; values at 80%% or more: %d; closest pair %s at %.3f%n", spread.mean(), spread.atLeast(0.8), pair(game, spread.closestPair()), spread.closest());
        spread.share().entrySet().stream().filter(e -> e.getValue() < 0.8).sorted(Map.Entry.comparingByValue())
              .forEach(e -> System.out.printf("   under 80%%: %-60s %.2f%n", e.getKey(), e.getValue()));
        int set = (int) Math.round(cast.stream().mapToLong(m -> Arrays.stream(m.z()).filter(z -> z != 0).count()).average().orElse(0));
        compare("drawn from the norms", spread, reach.casts(range, cast.size(), game::drawn));
        compare("blind, " + set + " facets at an end", spread, reach.casts(range, cast.size(), r -> game.blind(r, set)));
        var ordinary = reach.values(game.ordinary());
        System.out.println("distance from the control:");
        game.people.stream().sorted(Comparator.comparingDouble(p -> distance(reach.values(p.makeUp()), ordinary, range)))
            .forEach(p -> System.out.printf("   %s %.3f%n", p.id(), distance(reach.values(p.makeUp()), ordinary, range)));
        System.out.println("facets alone, at their ends (axes and functions as the control's):");
        for (var p : game.people) {
            var only = new Game.MakeUp(p.makeUp().z(), game.ordinary().axes(), game.ordinary().functions());
            System.out.printf("   %s %.3f%n", p.id(), distance(reach.values(only), ordinary, range));
        }
        System.out.println("one facet alone at its top, all else the control's:");
        for (int f = 0; f < game.facets.size(); f++) {
            var one = game.ordinary();
            one.z()[f] = Game.TOP;
            var at = reach.values(one);
            long moved = range.keySet().stream().filter(k -> Math.abs(at.get(k) - ordinary.get(k)) > 1e-9).count();
            System.out.printf("   %-36s %.3f, moves %d%n", game.facets.get(f), distance(at, ordinary, range), moved);
        }
        System.out.println("farthest first: " + farthestFirst(spread.distance()).stream().map(i -> game.people.get(i).id()).toList());
        var felt = game.situations.stream().flatMap(s -> feelings(s).stream()).collect(Collectors.toCollection(() -> EnumSet.noneOf(EmotionType.class)));
        System.out.println("feelings: " + felt.size() + " " + felt + "; never: " + EnumSet.complementOf((EnumSet<EmotionType>) felt));
        for (var s : game.situations) {System.out.println("   " + s.get("id") + " " + feelings(s) + " " + appraise(s).actionTendencies().stream().map(t -> t.readiness()).toList());}
        var asked = reach.asked();
        System.out.println("coping by rule: " + asked.copingByRule + "\ncoping by CAPS: " + asked.copingByCaps
                           + "\nregulation by rule: " + asked.regulationByRule + "\nregulation by CAPS: " + asked.regulationByCaps
                           + "\nmodes on: " + asked.modes + "\nmodes that win: " + asked.winners);
        var any = anything(400_000);
        System.out.println("by rule, any input at all: coping " + any.copingByRule + "\n   regulation " + any.regulationByRule);
    }

    private List<Spread> casts(Map<String, double[]> range, int size, Function<SplittableRandom, Game.MakeUp> person) {
        return IntStream.range(0, 1000).parallel().mapToObj(i -> {
            var r = new SplittableRandom(SEED + 1 + i);
            return spread(IntStream.range(0, size).mapToObj(x -> person.apply(r)).toList(), range);
        }).toList();
    }

    private static void compare(String name, Spread cast, List<Spread> others) {
        double[] mean = others.stream().mapToDouble(Spread::mean).sorted().toArray(), close = others.stream().mapToDouble(Spread::closest).sorted().toArray();
        System.out.printf("1,000 casts %s: mean share median %.3f, best %.3f, cast beats %d; closest pair median %.3f, cast beats %d; at 80%%+ median %d%n", name,
                          mean[500], mean[999], Arrays.stream(mean).filter(m -> m < cast.mean()).count(), close[500],
                          Arrays.stream(close).filter(m -> m < cast.closest()).count(), others.stream().mapToLong(s -> s.atLeast(0.8)).sorted().toArray()[500]);
    }

    private static String pair(Game g, String p) {
        return Arrays.stream(p.split(",")).map(i -> g.people.get(Integer.parseInt(i)).id()).collect(Collectors.joining(" and "));
    }

    private static CognitiveEmotion emotion(EmotionType type, double intensity) {
        return new CognitiveEmotion(type, intensity, "person", NOW, EmotionSource.INTRINSIC, AlmaPadTable.project(type, intensity));
    }
}
