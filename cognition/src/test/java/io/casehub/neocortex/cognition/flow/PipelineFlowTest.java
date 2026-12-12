package io.casehub.neocortex.cognition.flow;

import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognition.FlowBeans;
import io.casehub.neocortex.cognition.core.CapabilityStatus;
import io.casehub.neocortex.cognition.core.CognitionConfig;
import io.casehub.neocortex.cognition.prompt.CognitionPromptRenderer;
import io.casehub.neocortex.cognition.prompt.CognitionRenderContext;
import io.casehub.neocortex.cognition.world.CognitiveWorld;
import io.casehub.neocortex.cognition.world.WorldJson;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.social.inference.SocialEvent;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import static io.casehub.neocortex.cognition.flow.FlowHost.AVA;
import static io.casehub.neocortex.cognition.flow.FlowHost.BEN;
import static io.casehub.neocortex.cognition.flow.FlowHost.TENANT;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Proves that things flow through the pipeline as a host assembles it. The pipeline is built two
 * ways — through {@code CognitionCoreFactory} over the production default beans, and through
 * {@code CognitivePipelineBuilder} with the same beans — with {@link CognitionConfig#all()}, in-memory
 * stores, a simulated clock, counted ids and a scripted model. One short arc (two agents, about
 * twenty ticks: a friendly exchange, an insult and a repeated insult, a betrayal, a quiet gap, a
 * dated event ahead, an accusation and a night with no murder, a consolidation pass and a hygiene
 * pass, a save point and three ticks after it) is run once per path, then each case is checked:
 *
 * <ul>
 *   <li><b>WIRED</b>: every capability the manifest reports enabled is wired, unless the allow-list
 *       below names it with the reason.</li>
 *   <li><b>FLOWS</b>: a specific input has a specific effect downstream, across component boundaries.</li>
 * </ul>
 *
 * Runs in a few seconds; no real model.
 */
class PipelineFlowTest {

    /** Capabilities that may be enabled but not wired on a path, with the reason. */
    static final Map<String, String> MAY_BE_UNWIRED = Map.of(
            "entity-knowledge", "needs a CognitiveProfile bean (cognitive-index, over MindMap + memory stores); this harness supplies none",
            "perspective-comparison", "needs a CognitiveProfile bean, as ENTITY_KNOWLEDGE",
            "domain-activation", "needs a DomainActivation bean (cognitive-index); this harness supplies none",
            "journal", "per-tick cognitive journal: host-supplied (no default)",
            "snapshot-store", "per-tick pipeline snapshots: host-supplied (cognitive-observability)");

    record Case(String name, Function<FlowHost, String> check) {}

    @TestFactory
    Stream<DynamicContainer> pipelineFlows() {
        return Stream.of(FlowHost.Path.values()).map(path -> {
            var host = run(path);
            var tests = new ArrayList<DynamicTest>();
            for (var c : cases()) {
                tests.add(DynamicTest.dynamicTest(c.name(), () -> {
                    String failure;
                    try {
                        failure = c.check().apply(host);
                    } catch (RuntimeException e) {
                        failure = "threw " + e;
                    }
                    if (failure != null) {fail(path + " " + c.name() + ": " + failure);}
                }));
            }
            return DynamicContainer.dynamicContainer(path.name(), tests);
        });
    }

    // ------------------------------------------------------------------ the arc

    static FlowHost run(FlowHost.Path path) {
        var h = new FlowHost(path, CognitionConfig.all());
        var seen = h.seen;
        var core = h.core;
        seen.put("manifest", core.capabilityManifest());
        if (core.socialBeliefs() != null) {h.registerSocial();}
        h.datedEvent();
        var step = Duration.ofMinutes(20);

        h.step(AVA, step, "friendly", "Sam welcomed you warmly and helped with your work", "sam");
        h.step(BEN, step, "friendly", "Sam welcomed you warmly and helped with your work", "sam");
        seen.put("trustAfterFriendly", trust(h, AVA, "sam"));
        seen.put("moodBeforeInsult", pleasure(h, AVA));
        h.step(AVA, step, "aversive", "Mara mocked you in front of everyone", "mara");
        seen.put("moodAfterInsult", pleasure(h, AVA));
        seen.put("appraisalAfterInsult", core.appraisalParticipant() != null
                ? core.appraisalParticipant().freshResult(AVA, TENANT).orElse(null) : null);
        seen.put("regulationAfterInsult", core.regulationParticipant() != null
                ? core.regulationParticipant().currentResult(AVA, TENANT).orElse(null) : null);
        seen.put("settlementAfterInsult", core.settlementParticipant() != null
                ? core.settlementParticipant().currentSettlement(AVA, TENANT).orElse(null) : null);
        seen.put("poolAfterInsult", h.beans.get(io.casehub.neocortex.cognition.core.CognitiveResourcePool.class) instanceof
                io.casehub.neocortex.cognition.core.DefaultCognitiveResourcePool pool ? pool.currentDepletion(AVA, TENANT) : 0.0);
        var caps = h.beans.get(CapsEngine.class);
        seen.put("capsGenerationAfterInsult", caps != null && caps.loadState(TENANT, AVA) != null
                ? caps.loadState(TENANT, AVA).generation() : -1L);

        if (core.socialBeliefs() != null) {
            core.socialBeliefs().witness(BEN, SocialEvent.accused(1, 10L, "mara", BEN), null);
            core.socialBeliefs().witness(BEN, SocialEvent.accused(1, 11L, "cal", BEN), null);
        }
        h.step(BEN, step, "cold", "Sam ignored your greeting", "sam");
        h.step(AVA, step, "aversive", "Mara mocked you in front of everyone", "mara");
        seen.put("appraisalAfterRepeat", core.appraisalParticipant() != null
                ? core.appraisalParticipant().currentResult(AVA, TENANT).orElse(null) : null);
        seen.put("irritationToMara", core.interactionDynamics() != null
                ? core.interactionDynamics().pattern(AVA, TENANT, "mara").map(p -> p.partnerIrritation()).orElse(0.0) : null);
        h.step(AVA, step, "betrayal", "Sam betrayed you and lied to the group", "sam");
        seen.put("trustAfterBetrayal", trust(h, AVA, "sam"));
        if (core.socialBeliefs() != null) {
            core.socialBeliefs().witness(BEN, SocialEvent.noMurder(1, 20L), null);
        }
        h.step(BEN, step, "aversive", "Mara mocked you in front of everyone", "mara");
        for (int i = 0; i < 4; i++) {      // a quiet gap: ticks without an observation
            h.step(AVA, Duration.ofHours(2), null, null, null);
            h.step(BEN, Duration.ofHours(2), null, null, null);
        }
        seen.put("capsGenerationAfterArc", caps != null && caps.loadState(TENANT, AVA) != null
                ? caps.loadState(TENANT, AVA).generation() : -1L);
        h.step(AVA, step, "apology", "Sam apologised and was understanding", "sam");
        seen.put("apologyAppraisalPrompt", last(h.model.prompts("appraisal")));
        seen.put("promptAva", render(h, AVA, "sam"));
        seen.put("promptBen", render(h, BEN, "mara"));
        if (Boolean.getBoolean("flow.debug")) {
            System.out.println("=== " + path + " promptAva\n" + seen.get("promptAva") + "\n=== promptBen\n" + seen.get("promptBen"));
            System.out.println("=== calls " + h.model.callCounts());
        }
        seen.put("prospectsAva", core.anticipationParticipant() != null
                ? core.anticipationParticipant().held(AVA, TENANT) : null);
        seen.put("biasesAva", standingBiases(h, AVA));
        seen.put("biasesBen", standingBiases(h, BEN));
        seen.put("exposureBen", core.socialBeliefs() != null && core.socialBeliefs().position(BEN) != null
                ? core.socialBeliefs().position(BEN).exposure().max() : null);
        seen.put("capsInputsBen", core.socialBeliefs() != null ? core.socialBeliefs().capsInputs(BEN) : Map.of());
        seen.put("goalProposalsAva", core.goals() != null ? core.goals().currentProposals(AVA, TENANT).orElse(List.of()) : List.of());

        // Consolidation on the simulated clock (the host schedules it), then hygiene.
        var experience = io.casehub.neocortex.mindmap.intelligence.consolidation.CognitionConsolidationAccess
                .experienceConsolidation(h.memory, h.mindMap);
        experience.setClock(h.clock);
        experience.beginTick();
        experience.run(TENANT, List.of());
        seen.put("graduatedNodes", h.mindMap.search(MindMapQuery.of(TENANT, 1000)).stream()
                                            .filter(n -> "experience-consolidation".equals(n.provenance())).count());
        if (core.memoryHygiene() != null) {
            h.clock.advance(Duration.ofDays(30));
            for (var a : List.of(AVA, BEN)) {core.memoryHygiene().tick(a, TENANT);}
            seen.put("hygieneRan", true);
            seen.put("hygieneRetention", readField(core.memoryHygiene(), "configSupplier"));
            if (h.beans.factory != null) {
                seen.put("factoryGap", h.beans.factory.tenantGapSummary(TENANT));
                seen.put("coreGap", core.memoryHygiene().tenantGapSummary(TENANT));
            }
        }

        // Inner life is host-driven: observe, then tick.
        if (core.innerLife() != null) {
            var event = new io.casehub.neocortex.summarisation.LevelEvent<Object>("Sam apologised",
                    h.clock.millis(), new io.casehub.neocortex.summarisation.EventLevel("turn", 0), TENANT);
            core.innerLife().observe(event, h.descriptors.get(AVA));
            seen.put("innerLifeTick", core.innerLife().tick(h.descriptors.get(AVA), "flow"));
        }

        // Save point, three more ticks, restore, the same three ticks: the continuation must match.
        var world = CognitiveWorld.of(core, TENANT).with("cbr", h.cbr).agents(AVA, BEN).clock(h.clock);
        var saved = world.capture();
        seen.put("notCaptured", saved.notCaptured());
        continuation(h);
        var first = WorldJson.canonical(world.capture());
        world.restore(saved);
        continuation(h);
        var second = WorldJson.canonical(world.capture());
        seen.put("replayIdentical", first.equals(second));
        if (!first.equals(second)) {seen.put("replayDiff", firstDifference(first, second));}
        return h;
    }

    private static void continuation(FlowHost h) {
        h.step(AVA, Duration.ofMinutes(20), "friendly", "Sam welcomed you warmly and helped with your work", "sam");
        h.step(BEN, Duration.ofMinutes(20), "aversive", "Mara mocked you in front of everyone", "mara");
        h.step(AVA, Duration.ofMinutes(20), null, null, null);
    }

    // ------------------------------------------------------------------ cases

    static List<Case> cases() {
        var out = new ArrayList<Case>();
        // WIRED: one case per manifest entry.
        for (var s : new FlowHost(FlowHost.Path.BUILDER, CognitionConfig.all()).core.capabilityManifest()) {
            out.add(new Case("WIRED " + s.name(), h -> wired(h, s.name())));
        }
        out.add(new Case("FLOWS appraisal -> felt emotion -> mood push", h -> {
            var a = (io.casehub.neocortex.cognition.appraisal.AppraisalResult) h.seen.get("appraisalAfterInsult");
            if (a == null || a.emotions().isEmpty()) {return "the insult produced no appraised emotion";}
            double before = (double) h.seen.get("moodBeforeInsult"), after = (double) h.seen.get("moodAfterInsult");
            return after < before ? null : "mood pleasure did not fall after the insult (" + before + " -> " + after + ")";
        }));
        // While appraisal is live the mood section is suppressed by design; mood reaches the character
        // through the appraisal sub-model's prompt (its mood line) and the appraisal section.
        out.add(new Case("FLOWS mood -> next appraisal prompt", h -> {
            var prompt = (String) h.seen.get("apologyAppraisalPrompt");
            return prompt != null && prompt.toLowerCase().contains("mood") ? null
                   : "the appraisal prompt carried no mood line: " + abbreviate(prompt);
        }));
        out.add(new Case("FLOWS insult x2 -> irritation -> anger floor", h -> {
            var irritation = (Double) h.seen.get("irritationToMara");
            if (irritation == null) {return "interaction dynamics not wired";}
            if (irritation <= 0) {return "no irritation toward mara after two insults";}
            var a = (io.casehub.neocortex.cognition.appraisal.AppraisalResult) h.seen.get("appraisalAfterRepeat");
            boolean anger = a != null && a.emotions().stream().anyMatch(e ->
                    io.casehub.neocortex.cognition.interaction.InteractionDynamics.ANGER_FAMILY.contains(e.type()) && e.intensity() > 0);
            return anger ? null : "no anger-family emotion after the repeated insult: " + (a != null ? a.emotions() : null);
        }));
        out.add(new Case("FLOWS exchanges -> user-model trust", h -> {
            Double before = (Double) h.seen.get("trustAfterFriendly"), after = (Double) h.seen.get("trustAfterBetrayal");
            if (before == null || after == null) {return "no trust value (" + before + ", " + after + ")";}
            return after < before ? null : "trust did not fall after the betrayal (" + before + " -> " + after + ")";
        }));
        out.add(new Case("FLOWS trust -> relational schema -> appraisal prompt", h -> {
            var prompt = (String) h.seen.get("apologyAppraisalPrompt");
            return prompt != null && prompt.toLowerCase().contains("sam") && prompt.toLowerCase().contains("trust")
                   ? null : "the appraisal of sam's apology carried no trust standing: " + abbreviate(prompt);
        }));
        out.add(new Case("FLOWS appraisal -> CAPS settlement", h ->
                h.seen.get("settlementAfterInsult") != null ? null : "no CAPS settlement on the insult tick"));
        out.add(new Case("FLOWS regulation -> resource pool charge", h -> {
            if (h.seen.get("regulationAfterInsult") == null) {return "no regulation result after the insult";}
            return (double) h.seen.get("poolAfterInsult") > 0 ? null : "regulation charged nothing to the resource pool";
        }));
        out.add(new Case("FLOWS regulation outcome -> CAPS learning step", h -> {
            long g0 = (long) h.seen.get("capsGenerationAfterInsult"), g1 = (long) h.seen.get("capsGenerationAfterArc");
            if (g0 < 0) {return "no CAPS state for the agent (no engine, or never initialised)";}
            return g1 > g0 ? null : "CAPS state generation did not advance (" + g0 + " -> " + g1 + ")";
        }));
        out.add(new Case("FLOWS appraisal -> theory of mind", h -> h.core.mentalModel() != null
                && h.core.mentalModel().tomPosterior(AVA, "mara", TENANT).isPresent() ? null : "no theory-of-mind reading of mara"));
        out.add(new Case("FLOWS search budget", h -> h.core.searchBudgetParticipant() != null
                && h.core.searchBudgetParticipant().currentBudget(AVA, TENANT).isPresent() ? null : "no search budget"));
        out.add(new Case("FLOWS dated node -> anticipation -> standing mood bias -> prompt", h -> {
            var ap = h.core.anticipationParticipant();
            if (ap == null) {return "anticipation not wired";}
            var held = (List<?>) h.seen.get("prospectsAva");
            if (held == null || held.isEmpty()) {return "no prospect held for the dated event";}
            var biases = (Map<?, ?>) h.seen.get("biasesAva");
            if (!biases.containsKey("anticipation")) {return "no anticipation mood bias: " + biases.keySet();}
            return contains((String) h.seen.get("promptAva"), "AnticipationPromptSection") ? null : "no anticipation section";
        }));
        out.add(new Case("FLOWS accusation -> exposure -> mood bias -> CAPS input -> prompt", h -> {
            var sb = h.core.socialBeliefs();
            if (sb == null) {return "social inference not wired";}
            var exposure = (Double) h.seen.get("exposureBen");
            if (exposure == null || exposure <= 0) {return "no exposure after two accusations: " + exposure;}
            var biases = (Map<?, ?>) h.seen.get("biasesBen");
            if (!biases.containsKey(io.casehub.neocortex.cognition.social.SocialBeliefs.MOOD_BIAS)) {
                return "no exposure mood bias: " + biases.keySet();
            }
            if (((Map<?, ?>) h.seen.get("capsInputsBen")).isEmpty()) {return "no CAPS input from being suspected";}
            return contains((String) h.seen.get("promptBen"), "SocialBeliefsPromptSection") ? null : "no social-beliefs section";
        }));
        out.add(new Case("FLOWS drives -> goal proposals", h ->
                !((List<?>) h.seen.get("goalProposalsAva")).isEmpty() ? null : "no goal proposals for ava"));
        out.add(new Case("FLOWS experience recorded -> consolidation graduation -> node", h ->
                (long) h.seen.get("graduatedNodes") > 0 ? null : "no experience graduated to a MindMap node"));
        out.add(new Case("FLOWS hygiene reads the host's retention supplier (the one hygiene adaptation tunes)", h ->
                h.seen.get("hygieneRetention") == h.beans.get(io.casehub.neocortex.cognition.memory.RetentionConfigSupplier.class)
                ? null : "hygiene reads " + h.seen.get("hygieneRetention")));
        out.add(new Case("FLOWS hygiene adaptation sees the factory-built hygiene gaps", h -> {
            if (h.path != FlowHost.Path.FACTORY) {return null;}
            // The arc leaves fewer experiences than hygiene keeps, so the summary is empty here; what
            // this checks is that the phase's source is the pipeline's own hygiene orchestrator.
            Object f = h.seen.get("factoryGap"), c = h.seen.get("coreGap");
            return f != null && f.equals(c) ? null : "factory " + f + " vs pipeline " + c;
        }));
        out.add(new Case("FLOWS hygiene pass runs", h -> Boolean.TRUE.equals(h.seen.get("hygieneRan")) ? null : "no hygiene orchestrator"));
        out.add(new Case("FLOWS inner life observe -> tick", h -> h.seen.get("innerLifeTick") != null ? null : "inner life not ticked"));
        out.add(new Case("FLOWS cognitive goals wired", h -> manifestHas(h, "cognitive-goals") ? null
                : "no cognitive goal orchestrator / goal-emotion bridge in the pipeline"));
        out.add(new Case("FLOWS save point -> restore -> identical continuation", h ->
                Boolean.TRUE.equals(h.seen.get("replayIdentical")) ? null
                : "continuation after restore differs " + h.seen.get("replayDiff")));
        out.add(new Case("FLOWS world capture is complete", h -> {
            var nc = (List<?>) h.seen.get("notCaptured");
            return nc == null || nc.isEmpty() ? null : "not captured: " + nc;
        }));
        out.add(new Case("FLOWS one default producer per injected type", h -> {
            var problems = new ArrayList<String>();
            for (var type : List.of(io.casehub.neocortex.cognition.mentalmodel.MentalModelLookup.class,
                                    io.casehub.neocortex.cognition.drive.CuriosityDrive.class,
                                    io.casehub.neocortex.caps.CapsEngine.class,
                                    io.casehub.neocortex.cognition.habit.HabitConfig.class)) {
                var producers = FlowBeans.defaultProducersOf(type);
                if (producers.size() > 1) {problems.add(type.getSimpleName() + " " + producers);}
            }
            return problems.isEmpty() ? null : "ambiguous default producers: " + problems;
        }));
        return out;
    }

    // ------------------------------------------------------------------ helpers

    static String wired(FlowHost h, String name) {
        @SuppressWarnings("unchecked")
        var manifest = (List<CapabilityStatus>) h.seen.get("manifest");
        var s = manifest.stream().filter(x -> x.name().equals(name)).findFirst().orElse(null);
        if (s == null) {return "not in the manifest";}
        if (!s.enabled() || s.wired()) {return null;}
        if (MAY_BE_UNWIRED.containsKey(name)) {return null;}
        return "enabled but not wired (" + s + ")";
    }

    static boolean manifestHas(FlowHost h, String name) {
        @SuppressWarnings("unchecked")
        var manifest = (List<CapabilityStatus>) h.seen.get("manifest");
        return manifest.stream().anyMatch(s -> s.name().equals(name) && s.wired());
    }

    static Double trust(FlowHost h, String agent, String other) {
        var um = h.core.userModel();
        if (um == null) {return null;}
        var t = um.trust(agent, other, TENANT);
        return t.isPresent() ? t.getAsDouble() : null;
    }

    static double pleasure(FlowHost h, String agent) {
        return h.core.mood().currentMood(agent, TENANT).map(m -> m.pleasure()).orElse(0.0);
    }

    static Map<String, List<Double>> standingBiases(FlowHost h, String agent) {
        var snap = h.core.mood().snapshot(agent, TENANT);
        return snap != null ? snap.standingBiases() : Map.of();
    }

    /** The rendered prompt as "SectionClass: text" blocks. */
    static String render(FlowHost h, String agent, String partner) {
        var ctx = new CognitionRenderContext(agent, TENANT, partner, h.core.activatedDriveCategories(agent, TENANT));
        var parts = new LinkedHashMap<String, String>();
        int i = 0;
        for (CognitionPromptRenderer s : h.core.promptSections(agent, TENANT)) {
            Object inner = s;
            for (int depth = 0; depth < 5; depth++) {
                Object next = null;
                for (Class<?> c = inner.getClass(); c != null && next == null; c = c.getSuperclass()) {
                    try {
                        var f = c.getDeclaredField("delegate");
                        f.setAccessible(true);
                        next = f.get(inner);
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                        // not a wrapper at this level
                    }
                }
                if (next instanceof CognitionPromptRenderer r) {inner = r;} else {break;}
            }
            String text;
            try {
                text = s.render(ctx);
            } catch (RuntimeException e) {
                text = "[render failed: " + e + "]";
            }
            if (text != null && !text.isBlank()) {parts.put(inner.getClass().getSimpleName() + "#" + (i++), text);}
        }
        var sb = new StringBuilder();
        parts.forEach((k, v) -> sb.append(k).append(": ").append(v).append('\n'));
        return sb.toString();
    }

    static String firstDifference(String a, String b) {
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) {i++;}
        int from = Math.max(0, i - 300);
        return "at " + i + ": ..." + a.substring(from, Math.min(a.length(), i + 200)) + "\n  vs ..."
               + b.substring(from, Math.min(b.length(), i + 200));
    }

    static boolean contains(String text, String needle) {return text != null && text.contains(needle);}

    static String last(List<String> xs) {return xs.isEmpty() ? null : xs.get(xs.size() - 1);}

    static String abbreviate(String s) {return s == null ? "null" : s.length() > 400 ? s.substring(0, 400) + "…" : s;}

    static Object readField(Object target, String name) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                var f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException e) {
                // keep looking up the hierarchy
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return null;
    }
}
