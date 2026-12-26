package io.casehub.neocortex.cognitive.tck.game;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.casehub.neocortex.cognitive.index.DescriptorView;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.WeightedTerm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/** The files under {@code cognitive-tck/game/}, and a person's make-up as the engine takes it. No model calls. */
final class Game {

    /** One standard deviation on the engine's 0 to 1 scale (engineering choice; see {@code cast.yaml}). */
    static final double SD = 0.2;
    static final double TOP = 2.0;
    static final List<String> FUNCTIONS = List.of("ti", "te", "fi", "fe", "si", "se", "ni", "ne");
    static final List<List<String>> AXES = List.of(
            List.of("collaborative", "independent", "facilitative"),
            List.of("strict", "principled", "flexible"),
            List.of("conservative", "measured", "bold"),
            List.of("directed", "semi-autonomous", "autonomous"),
            List.of("competing", "collaborating", "compromising", "avoiding", "accommodating"));

    /** z of each facet (in the order of the norms), index of each axis term (-1 unset), weight of each function. */
    record MakeUp(double[] z, int[] axes, double[] functions) {
        MakeUp copy() {return new MakeUp(z.clone(), axes.clone(), functions.clone());}
    }

    record Person(String id, MakeUp makeUp) {}

    final List<String> facets;
    final double[] floor;
    final List<Person> people = new ArrayList<>();
    final List<Map<String, Object>> rawPeople;
    final List<Map<String, Object>> situations;
    final Map<String, Object> coverage;
    final List<Map<String, Object>> evidence;

    @SuppressWarnings("unchecked")
    Game(Path dir) {
        Map<String, Object> cast = read(dir.resolve("cast.yaml"), new TypeReference<>() {});
        var norms = (Map<String, List<Number>>) cast.get("norms");
        facets = List.copyOf(norms.keySet());
        floor = facets.stream().mapToDouble(f -> -norms.get(f).get(0).doubleValue() / norms.get(f).get(1).doubleValue()).toArray();
        rawPeople = (List<Map<String, Object>>) cast.get("people");
        for (var p : rawPeople) {people.add(new Person((String) p.get("id"), makeUp(p)));}
        Map<String, Object> s = read(dir.resolve("situations.yaml"), new TypeReference<>() {});
        situations = (List<Map<String, Object>>) s.get("situations");
        coverage = read(dir.resolve("coverage.yaml"), new TypeReference<>() {});
        evidence = read(dir.resolve("evidence.yaml"), new TypeReference<>() {});
    }

    private static <T> T read(Path p, TypeReference<T> type) {
        try {
            return new YAMLMapper().readValue(p.toFile(), type);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private MakeUp makeUp(Map<String, Object> p) {
        var m = ordinary();
        ((Map<String, Object>) p.get("make_up")).forEach((facet, v) -> {
            int i = facets.indexOf(facet);
            if (i < 0) {throw new IllegalStateException(p.get("id") + ": no facet " + facet);}
            m.z[i] = "floor".equals(v) ? floor[i] : ((Number) v).doubleValue();
            if (m.z[i] < floor[i] || m.z[i] > TOP) {throw new IllegalStateException(p.get("id") + ": nobody has " + facet + " " + v);}
        });
        var axes = (List<String>) p.get("axes");
        for (int i = 0; i < axes.size(); i++) {
            m.axes[i] = AXES.get(i).indexOf(axes.get(i));
            if (m.axes[i] < 0) {throw new IllegalStateException(p.get("id") + ": no axis term " + axes.get(i));}
        }
        ((Map<String, Number>) p.get("functions")).forEach((f, w) -> m.functions[FUNCTIONS.indexOf(f)] = w.doubleValue());
        return m;
    }

    MakeUp ordinary() {
        var axes = new int[AXES.size()];
        Arrays.fill(axes, -1);
        var functions = new double[FUNCTIONS.size()];
        Arrays.fill(functions, 0.5);
        return new MakeUp(new double[facets.size()], axes, functions);
    }

    /** A person drawn from the norms: every facet normal, cut at the scale's zero and at {@link #TOP}. */
    MakeUp drawn(SplittableRandom r) {
        var m = ordinary();
        for (int i = 0; i < m.z.length; i++) {m.z[i] = Math.clamp(r.nextGaussian(), floor[i], TOP);}
        dispositions(m, r);
        return m;
    }

    /** A person built as the cast is, but blindly: as many facets as a cast member has set, each at one end at random. */
    MakeUp blind(SplittableRandom r, int set) {
        var m = ordinary();
        for (int n = 0; n < set; n++) {
            int i = r.nextInt(m.z.length);
            m.z[i] = r.nextBoolean() ? TOP : floor[i];
        }
        dispositions(m, r);
        return m;
    }

    private static void dispositions(MakeUp m, SplittableRandom r) {
        for (int i = 0; i < m.axes.length; i++) {m.axes[i] = r.nextInt(AXES.get(i).size());}
        for (int i = 0; i < m.functions.length; i++) {m.functions[i] = r.nextDouble(0.1, 0.9);}
    }

    DescriptorView descriptor(MakeUp m) {
        var fs = new ArrayList<PersonalityFacet>();
        for (int i = 0; i < facets.size(); i++) {fs.add(new PersonalityFacet(facets.get(i), Math.clamp(0.5 + SD * m.z[i], 0, 1), "cast"));}
        var fn = new ArrayList<WeightedTerm>();
        for (int i = 0; i < FUNCTIONS.size(); i++) {fn.add(new WeightedTerm(FUNCTIONS.get(i), m.functions[i]));}
        return new DescriptorView("person", axes(m), fn, List.of(), null, fs);
    }

    static DispositionAxes axes(MakeUp m) {
        String[] a = new String[5];
        for (int i = 0; i < 5; i++) {a[i] = m.axes[i] < 0 ? null : AXES.get(i).get(m.axes[i]);}
        return new DispositionAxes(a[0], a[1], a[2], a[3], a[4]);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Double> numbers(Object map) {
        var out = new LinkedHashMap<String, Double>();
        if (map != null) {((Map<String, Number>) map).forEach((k, v) -> out.put(k, v.doubleValue()));}
        return out;
    }

    @SuppressWarnings("unchecked")
    static List<String> list(Map<String, Object> m, String key) {return (List<String>) m.getOrDefault(key, List.of());}
}
