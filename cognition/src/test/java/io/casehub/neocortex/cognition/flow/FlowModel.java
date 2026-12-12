package io.casehub.neocortex.cognition.flow;

import io.casehub.neocortex.session.testing.StubPipelines;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentSession;
import io.casehub.platform.agent.AgentSessionInit;
import io.casehub.platform.agent.session.SessionPipeline;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * A deterministic stand-in for the language model (a copy of cognition-longitudinal's ScriptedModel,
 * which this module cannot depend on, plus a record of the prompts each category received). Each call is routed by its system prompt:
 *
 * <ul>
 *   <li><b>appraisal</b>: returns the check vector registered for the situation's key (the text before the
 *       first colon of the observation). An unknown situation is appraised as irrelevant.</li>
 *   <li><b>regulation</b>: honours a pinned strategy ("Strategy: X" or "Regulation target: X"), otherwise
 *       uses {@link #defaultRegulationStrategy}; reports the peak intensity it was shown and reduces it by
 *       the effectiveness registered for the strategy.</li>
 *   <li><b>coping</b>: a fixed problem-focused answer.</li>
 *   <li>anything else: {@code {}}.</li>
 * </ul>
 *
 * Every call is counted by category, so a scenario can assert that idle ticks make no model calls.
 */
public final class FlowModel {

    /** Stimulus evaluation checks for one kind of situation. */
    public record Dims(double relevance, double conduciveness, double controllability, double novelty,
                       double urgency, double internalStandards, double externalStandards,
                       double selfAgency, double otherAgency) {

        String json() {
            return String.format(Locale.ROOT,
                    "{\"narrative\":\"scripted\",\"dimensions\":{\"relevance\":%.3f,\"conduciveness\":%.3f,"
                    + "\"controllability\":%.3f,\"novelty\":%.3f,\"urgency\":%.3f,\"internal-standards\":%.3f,"
                    + "\"external-standards\":%.3f,\"self-agency\":%.3f,\"other-agency\":%.3f}}",
                    relevance, conduciveness, controllability, novelty, urgency, internalStandards,
                    externalStandards, selfAgency, otherAgency);
        }
    }

    private static final Pattern SITUATION = Pattern.compile("Situation:\\n([^\\n]*)");
    private static final Pattern PINNED = Pattern.compile("(?:Strategy|Regulation target): ([A-Z_]+)");
    private static final Pattern INTENSITY = Pattern.compile("intensity=([0-9.]+)");

    private final Map<String, Dims> situations = new ConcurrentHashMap<>();
    private final Map<String, Double> effectiveness = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    private volatile String defaultRegulationStrategy = "COGNITIVE_CHANGE";
    private volatile java.util.List<String> roundRobin = java.util.List.of();
    private final AtomicInteger roundRobinIndex = new AtomicInteger();
    /** Strategy actually used per regulation call, with "pinned:" or "free:" prefix. */
    public final java.util.List<String> regulationLog = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
    private volatile double defaultEffectiveness = 0.5;
    private final SessionPipeline pipeline;
    /** Every prompt sent, as "category NUL prompt", in order. */
    public final java.util.List<String> prompts = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    /** The prompts sent to {@code category}, in order. */
    public java.util.List<String> prompts(String category) {
        synchronized (prompts) {
            return prompts.stream().filter(p -> p.startsWith(category + "\u0000"))
                          .map(p -> p.substring(category.length() + 1)).toList();
        }
    }

    public FlowModel() {
        this.pipeline = StubPipelines.create(this::session);
    }

    public SessionPipeline pipeline() {return pipeline;}

    public FlowModel situation(String key, Dims dims) {
        situations.put(key, dims);
        return this;
    }

    public FlowModel effectiveness(String strategy, double value) {
        effectiveness.put(strategy, value);
        return this;
    }

    public FlowModel defaultRegulationStrategy(String strategy) {
        this.defaultRegulationStrategy = strategy;
        return this;
    }

    /** When the strategy is not pinned, the model picks these in turn. */
    public FlowModel roundRobin(java.util.List<String> strategies) {
        this.roundRobin = java.util.List.copyOf(strategies);
        return this;
    }

    public FlowModel defaultEffectiveness(double value) {
        this.defaultEffectiveness = value;
        return this;
    }

    public Map<String, Integer> callCounts() {
        var out = new LinkedHashMap<String, Integer>();
        calls.forEach((k, v) -> out.put(k, v.get()));
        return out;
    }

    public int totalCalls() {
        return calls.values().stream().mapToInt(AtomicInteger::get).sum();
    }

    private AgentSession session(AgentSessionInit init) {
        String system = init.systemPrompt() != null ? init.systemPrompt() : "";
        String category = category(system);
        return new AgentSession() {
            @Override
            public Multi<AgentEvent> query(String prompt) {
                calls.computeIfAbsent(category, k -> new AtomicInteger()).incrementAndGet();
                prompts.add(category + "\u0000" + prompt);
                return Multi.createFrom().item(new AgentEvent.TextDelta(answer(category, prompt)));
            }

            @Override public Uni<Void> interrupt() {return Uni.createFrom().voidItem();}

            @Override public void close(Duration timeout) {}
        };
    }

    private static String category(String system) {
        if (system.contains("goal formation process")) {return "goal-formation";}
        if (system.contains("subconscious")) {return "appraisal";}
        if (system.contains("emotion regulation system")) {return "regulation";}
        if (system.contains("coping system")) {return "coping";}
        if (system.contains("emotional tone of this conversation")) {return "mood-appraisal";}
        if (system.contains("Extract mental state signals")) {return "bdi";}
        String head = system.strip();
        return "other:" + (head.length() > 40 ? head.substring(0, 40) : head).replace('\n', ' ');
    }

    private String answer(String category, String prompt) {
        return switch (category) {
            case "appraisal" -> appraisal(prompt);
            case "regulation" -> regulation(prompt);
            case "coping" -> """
                    {"strategy":"PLANNING","narrative":"I can work out what to do next.",
                     "goalOperations":[],"driveModulations":[],"attentionDirectives":[]}""";
            case "bdi" -> "{\"beliefs\":[],\"desires\":[],\"intentions\":[]}";
            case "goal-formation" -> """
                    [{"goalName":"mend-things-with-sam","description":"Find out where things stand with Sam.",
                      "reasoning":"affiliation is high after the exchanges with Sam",
                      "driveContributions":{"AFFILIATION":0.8}}]""";
            default -> "{}";
        };
    }

    private String appraisal(String prompt) {
        var m = SITUATION.matcher(prompt);
        String situation = m.find() ? m.group(1) : "";
        int colon = situation.indexOf(':');
        String key = colon > 0 ? situation.substring(0, colon).trim() : situation.trim();
        var dims = situations.get(key);
        if (dims == null) {
            dims = new Dims(0.1, 0.0, 0.5, 0.1, 0.0, 1.0, 1.0, 0.0, 0.0);
        }
        return dims.json();
    }

    private String regulation(String prompt) {
        var pinned = PINNED.matcher(prompt);
        boolean isPinned = pinned.find();
        String strategy;
        if (isPinned) {
            strategy = pinned.group(1);
        } else if (!roundRobin.isEmpty()) {
            strategy = roundRobin.get(Math.floorMod(roundRobinIndex.getAndIncrement(), roundRobin.size()));
        } else {
            strategy = defaultRegulationStrategy;
        }
        regulationLog.add((isPinned ? "pinned:" : "free:") + strategy);
        double peak = 0.0;
        var im = INTENSITY.matcher(prompt);
        while (im.find()) {
            peak = Math.max(peak, Double.parseDouble(im.group(1)));
        }
        double eff = effectiveness.getOrDefault(strategy, defaultEffectiveness);
        double regulated = peak * (1.0 - eff);
        return String.format(Locale.ROOT,
                "{\"strategy\":\"%s\",\"targetEmotions\":[\"scripted\"],\"targetDrives\":[],"
                + "\"peakOriginalIntensity\":%.3f,\"regulatedIntensity\":%.3f,\"effectiveness\":%.3f,"
                + "\"narrative\":\"regulated by %s\"}",
                strategy, peak, regulated, eff, strategy);
    }
}
