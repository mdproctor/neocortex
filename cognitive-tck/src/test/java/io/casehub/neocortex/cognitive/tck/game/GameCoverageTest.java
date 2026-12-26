package io.casehub.neocortex.cognitive.tck.game;

import io.casehub.neocortex.caps.NodeType;
import io.casehub.neocortex.caps.engine.CapsTopologyLoader;
import io.casehub.neocortex.cognition.appraisal.ActionReadiness;
import io.casehub.neocortex.cognition.coping.CopingStrategy;
import io.casehub.neocortex.cognition.regulation.EmotionRegulationStrategy;
import io.casehub.neocortex.cognition.situational.SituationalMode;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.cognitive.tck.Kit;
import io.casehub.neocortex.cognitive.tck.engine.Engine;
import io.casehub.neocortex.social.inference.EventType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The hidden-role game's files claim that its situations bring out everything the engine can hold, or say why not.
 * This holds them to it, against the engine's own lists, so a new feeling, switch or event fails the build until
 * somebody says where the game meets it. No model calls: what is checked is that the engine's arithmetic can get
 * there, not that a model would.
 */
class GameCoverageTest {

    static Game game;
    static GameReach reach;
    static GameReach.Asked asked;

    @BeforeAll
    static void load() {
        game = new Game(Kit.locate().resolve("game"));
        reach = new GameReach(game);
        asked = reach.asked();
    }

    @Test
    void everyFeelingASituationListsComesUpInIt() {
        var wrong = new LinkedHashMap<String, Set<String>>();
        for (var s : game.situations) {
            var missing = new TreeSet<>(Game.list(s, "feelings"));
            missing.removeAll(names(GameReach.feelings(s)));
            if (!missing.isEmpty()) {wrong.put((String) s.get("id"), missing);}
        }
        assertThat(wrong).isEmpty();
    }

    @Test
    void everyFeelingComesUpOrTheReasonIsGiven() {
        var up = game.situations.stream().flatMap(s -> names(GameReach.feelings(s)).stream()).collect(Collectors.toSet());
        accounted(names(Arrays.asList(EmotionType.values())), up, not("feelings"));
    }

    @Test
    void everyReadinessComesUpOrTheReasonIsGiven() {
        var up = game.situations.stream().flatMap(s -> GameReach.appraise(s).actionTendencies().stream()).map(t -> t.readiness().name()).collect(Collectors.toSet());
        accounted(names(Arrays.asList(ActionReadiness.values())), up, not("readiness"));
    }

    @Test
    void everyWayOfCopingIsAskedForOrTheReasonIsGiven() {
        var up = Stream.concat(asked.copingByRule().stream(), asked.copingByCaps().stream()).map(Enum::name).collect(Collectors.toSet());
        accounted(names(Arrays.asList(CopingStrategy.values())), up, not("coping"));
    }

    @Test
    void everyWayOfRegulatingIsAskedFor() {
        var up = Stream.concat(asked.regulationByRule().stream(), asked.regulationByCaps().stream()).map(Enum::name).collect(Collectors.toSet());
        accounted(names(Arrays.asList(EmotionRegulationStrategy.values())), up, Map.of());
    }

    @Test
    void everySituationalModeIsReached() {assertThat(asked.modes().keySet()).containsExactlyInAnyOrder(SituationalMode.values());}

    @Test
    void everySocialEventHappens() {
        accounted(names(Arrays.asList(EventType.values())), claimed("events"), Map.of());
    }

    @Test
    void everyCapsSituationNodeIsUsed() {
        var nodes = new CapsTopologyLoader().loadFromClasspath("caps-topology.yaml").nodes().values().stream()
                                            .filter(n -> n.type() == NodeType.INPUT).map(n -> n.id()).collect(Collectors.toSet());
        accounted(nodes, game.situations.stream().flatMap(s -> Game.numbers(s.get("inputs")).keySet().stream()).collect(Collectors.toSet()), Map.of());
    }

    /** Against the engine's own manifest: the switches, and the parts wired without one. */
    @Test
    @SuppressWarnings("unchecked")
    void everyPartOfTheEngineIsEngagedOrTheReasonIsGiven() {
        var parts = new Engine("w", Engine.neutral("collaborative", "principled", "measured", "semi-autonomous", "compromising"))
                .capabilities().stream().map(GameCoverageTest::plain).collect(Collectors.toCollection(TreeSet::new));
        var up = Stream.concat(claimed("engages").stream(), ((Map<String, Object>) game.coverage.get("run_wide")).keySet().stream())
                       .map(GameCoverageTest::plain).collect(Collectors.toCollection(TreeSet::new));
        var excused = new LinkedHashMap<String, Object>();
        not("capabilities").forEach((k, v) -> excused.put(plain(k), v));
        accounted(parts, up, excused);
    }

    /** One spelling for the switch {@code MENTAL_MODEL} and the manifest's name for it. */
    private static String plain(String name) {return name.replaceAll("[^A-Za-z]", "").toLowerCase();}

    @Test
    void everySituationRestsOnRecordedEvidence() {
        var ids = game.evidence.stream().map(e -> (String) e.get("id")).toList();
        assertThat(ids).doesNotHaveDuplicates().containsAll(claimed("evidence"));
        assertThat(game.situations).allSatisfy(s -> assertThat(Game.list(s, "evidence")).as("%s", s.get("id")).isNotEmpty());
        assertThat(game.evidence).allSatisfy(e -> assertThat(e.keySet()).contains("label", "seen", "ref", "says"));
    }

    @Test
    void everyFacetIsHighInSomebodyAndLowInSomebody() {
        for (int i = 0; i < game.facets.size(); i++) {
            int f = i;
            assertThat(game.people).as(game.facets.get(i)).anyMatch(p -> p.makeUp().z()[f] >= 1.5).anyMatch(p -> p.makeUp().z()[f] < 0);
        }
    }

    /** Decision D11: a past is events only, each naming the person, with none of the words of the make-up. */
    @Test
    @SuppressWarnings("unchecked")
    void aPastNamesNoTrait() {
        var words = game.facets.stream().flatMap(f -> Arrays.stream(f.toLowerCase().split(" "))).filter(w -> w.length() > 5).toList();
        for (var p : game.rawPeople) {
            for (var e : (List<Map<String, String>>) p.get("past")) {
                assertThat(e.get("what")).contains((String) p.get("name")).satisfies(w -> assertThat(words).noneMatch(w.toLowerCase()::contains));
            }
        }
    }

    // ---- helpers ----

    /** Everything is reached or excused, never both, and nothing unknown is excused. */
    private static void accounted(Set<String> all, Set<String> reached, Map<String, Object> excused) {
        var left = new TreeSet<>(all);
        left.removeAll(reached);
        assertThat(excused.keySet()).as("not reached, against the reasons given").containsExactlyInAnyOrderElementsOf(left);
        assertThat(all).containsAll(reached);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> not(String kind) {
        return (Map<String, Object>) ((Map<String, Object>) game.coverage.get("not_exercised")).getOrDefault(kind, Map.of());
    }

    private static Set<String> claimed(String key) {return game.situations.stream().flatMap(s -> Game.list(s, key).stream()).collect(Collectors.toCollection(TreeSet::new));}

    private static Set<String> names(Collection<? extends Enum<?>> values) {return values.stream().map(Enum::name).collect(Collectors.toCollection(TreeSet::new));}
}
