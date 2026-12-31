package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.inference.DenseEmbedder;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.memory.experience.ExperienceAttributeKeys;
import io.casehub.neocortex.memory.experience.ExperienceEvents;
import io.casehub.neocortex.memory.experience.GraduationClassifier;
import io.casehub.neocortex.memory.experience.GraduationContext;
import io.casehub.neocortex.memory.experience.GraduationResult;
import io.casehub.neocortex.memory.experience.GraduationScorer;
import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapConfidenceDefaults;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeRef;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.TranscriptRef;
import io.casehub.neocortex.mindmap.intelligence.SubgraphUtils;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

// Models sleep-dependent memory consolidation — Walker (2017), Stickgold & Walker (2013)
@ApplicationScoped
@Priority(50)
public class ExperienceConsolidationPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
        ExperienceConsolidationPhase.class.getName());
    private static final String SENTINEL_NAME = "_consolidation-state";
    private static final String CURSOR_PROPERTY = "graduation-cursor";
    /** Pre-rework sentinel keys; removed on the next save. */
    private static final String LEGACY_BLOCKED_TICKS_PREFIX = "blocked-ticks:";
    private static final String PENDING_PREFIX = "pending:";
    /** Design heuristic: bounds the pending set kept on the sentinel node. */
    static final int MAX_PENDING = 200;
    /** Design heuristic: read bound for one agent's experiences about one subject. */
    static final int MAX_EVIDENCE = 100;
    /** Design heuristic: graduated node names are short propositions. */
    static final int MAX_NAME_LENGTH = 80;


    private final CaseMemoryStore memoryStore;
    private final MindMapStore mindMapStore;
    private final List<AttentionSignal> pendingSignals = new ArrayList<>();
    private int lastNodesAdded, lastNodesUpdated, lastEdgesAdded;
    private final GraduationScorer scorer;
    private final GraduationClassifier classifier;
    private final double threshold;
    private final int maxPerPass;
    private final int minCorroboration;
    private final TextSimilarityCorroborator textSimilarity;
    private final io.casehub.neocortex.cognition.memory.ConsolidationSummariser summariser;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;
    private Map<String, Integer> mentionCache = Map.of();


    @Inject
    public ExperienceConsolidationPhase(
            CaseMemoryStore memoryStore,
            MindMapStore mindMapStore,
            Instance<GraduationScorer> scorer,
            Instance<GraduationClassifier> classifier,
            Instance<ExperienceConsolidationCdiConfig> config,
            Instance<DenseEmbedder> embeddingModel,
            Instance<io.casehub.neocortex.cognition.memory.ConsolidationSummariser> summariser) {
        this.memoryStore  = memoryStore;
        this.mindMapStore = mindMapStore;
        ExperienceConsolidationCdiConfig c = config.isResolvable() ? config.get() : null;
        this.threshold        = c != null ? c.threshold() : 0.5;
        this.maxPerPass       = c != null ? c.maxPerPass() : 20;
        this.minCorroboration = c != null ? c.minCorroboration() : 2;
        this.scorer       = scorer.isResolvable() ? scorer.get() : new DefaultGraduationScorer(this.minCorroboration);
        this.classifier   = classifier.isResolvable() ? classifier.get() : new DefaultGraduationClassifier();
        boolean tsEnabled = c != null && c.textSimilarity() != null && c.textSimilarity().enabled();
        if (tsEnabled) {
            double         embThreshold = c.textSimilarity().embeddingThreshold();
            double         kwThreshold  = c.textSimilarity().keywordThreshold();
            DenseEmbedder  model         = embeddingModel.isResolvable() ? embeddingModel.get() : null;
            this.textSimilarity = new TextSimilarityCorroborator(model, embThreshold, kwThreshold);
        } else {
            this.textSimilarity = null;
        }
        // LLM naming is opt-in: it costs one model call per graduated memory.
        boolean llmNaming = c != null && c.llmNaming();
        this.summariser = llmNaming && summariser.isResolvable() ? summariser.get() : null;
    }

    ExperienceConsolidationPhase(CaseMemoryStore memoryStore,
                                  MindMapStore mindMapStore,
                                  GraduationScorer scorer,
                                  GraduationClassifier classifier,
                                  double threshold,
                                  int maxPerPass) {
        this(memoryStore, mindMapStore, scorer, classifier, threshold, maxPerPass, 2);
    }

    ExperienceConsolidationPhase(CaseMemoryStore memoryStore,
                                 MindMapStore mindMapStore,
                                 GraduationScorer scorer,
                                 GraduationClassifier classifier,
                                 double threshold,
                                 int maxPerPass,
                                 int minCorroboration) {
        this(memoryStore, mindMapStore, scorer, classifier, threshold, maxPerPass, minCorroboration, null);
    }

    ExperienceConsolidationPhase(CaseMemoryStore memoryStore,
                                 MindMapStore mindMapStore,
                                 GraduationScorer scorer,
                                 GraduationClassifier classifier,
                                 double threshold,
                                 int maxPerPass,
                                 int minCorroboration,
                                 TextSimilarityCorroborator textSimilarity) {
        this(memoryStore, mindMapStore, scorer, classifier, threshold, maxPerPass, minCorroboration,
             textSimilarity, null);
    }

    ExperienceConsolidationPhase(CaseMemoryStore memoryStore,
                                 MindMapStore mindMapStore,
                                 GraduationScorer scorer,
                                 GraduationClassifier classifier,
                                 double threshold,
                                 int maxPerPass,
                                 int minCorroboration,
                                 TextSimilarityCorroborator textSimilarity,
                                 io.casehub.neocortex.cognition.memory.ConsolidationSummariser summariser) {
        this.summariser       = summariser;
        this.memoryStore      = memoryStore;
        this.mindMapStore     = mindMapStore;
        this.scorer           = scorer;
        this.classifier       = classifier;
        this.threshold        = threshold;
        this.maxPerPass       = maxPerPass;
        this.minCorroboration = minCorroboration;
        this.textSimilarity   = textSimilarity;
    }


    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String name() {
        return "experience-consolidation";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void beginTick() {
        pendingSignals.clear();
        lastNodesAdded = lastNodesUpdated = lastEdgesAdded = 0;
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return new PhaseOutcome(lastNodesAdded, lastNodesUpdated, lastEdgesAdded, 0, 0);
    }

    @Override
    public List<AttentionSignal> signals() {
        var result = List.copyOf(pendingSignals);
        pendingSignals.clear();
        return result;
    }

    /**
     * One graduation pass.
     *
     * <p>The cursor always advances over the scanned window. A memory that would graduate but
     * lacks corroboration is parked in a pending set (on the sentinel node) and re-checked
     * only when a later window brings new experiences of the same agent about the same
     * subject: new evidence is what can change its score. The previous design held the cursor
     * behind the first blocked memory, so one uncorroborated observation pinned the
     * {@code maxPerPass} window for ten passes and was then dropped.
     *
     * <p>Corroboration counts distinct <em>other</em> experiences of the same perceiver about
     * the same subject. Repetition by one observer is the evidence for consolidating an
     * episodic trace into a semantic one (complementary learning systems; McClelland,
     * McNaughton &amp; O'Reilly 1995); other agents' memories are not this agent's evidence.
     */
    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        this.mentionCache = buildMentionCache(tenantId);
        try {
            runGraduation(tenantId);
        } finally {
            this.mentionCache = Map.of();
        }
    }

    private void runGraduation(String tenantId) {
        String cursor = loadCursor(tenantId);

        List<Memory> window = memoryStore.scan(
                new MemoryScanRequest(tenantId,
                                      ExperienceEvents.DOMAIN.name(),
                                      null, null,
                                      maxPerPass,
                                      cursor));
        Map<String, PendingKey> pending = loadPending(tenantId);

        LOG.fine("Experience consolidation: cursor=" + cursor + " found=" + window.size()
                 + " pending=" + pending.size() + " for tenant=" + tenantId);
        if (window.isEmpty()) {return;}

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        // Evidence keys touched by this window; only pending memories with one of these are re-checked.
        Set<PendingKey> touched = new java.util.HashSet<>();
        for (Memory m : window) {
            PendingKey key = PendingKey.of(m);
            if (key != null) {touched.add(key);}
        }
        Map<PendingKey, List<Memory>> evidence = new HashMap<>();
        for (PendingKey key : touched) {
            evidence.put(key, loadEvidence(key, tenantId));
        }

        List<Memory> candidates = new ArrayList<>(window);
        Set<String> windowIds = window.stream().map(Memory::memoryId).collect(Collectors.toSet());
        for (var entry : new ArrayList<>(pending.entrySet())) {
            if (windowIds.contains(entry.getKey()) || !touched.contains(entry.getValue())) {continue;}
            Optional<Memory> memory = evidence.get(entry.getValue()).stream()
                                              .filter(m -> m.memoryId().equals(entry.getKey()))
                                              .findFirst();
            if (memory.isPresent()) {
                candidates.add(memory.get());
            } else {
                pending.remove(entry.getKey()); // erased, or outside the evidence read bound
            }
        }

        Map<String, String> agentSubgraphs = new HashMap<>();
        List<MindMapNode>   graduatedNodes = loadGraduatedNodes(tenantId);
        Set<String>         absorbed       = new java.util.HashSet<>(sourceMemoryIds(graduatedNodes));
        // Knowledge already in the graph, and knowledge formed in this pass, by identity.
        Map<Identity, List<MindMapNode>> existing = new HashMap<>();
        for (MindMapNode node : graduatedNodes) {
            Identity id = Identity.of(node);
            if (id != null) {existing.computeIfAbsent(id, k -> new ArrayList<>()).add(node);}
        }
        Map<String, List<Memory>> strengthenings = new java.util.LinkedHashMap<>();
        Map<String, MindMapNode>  strengthened   = new HashMap<>();
        List<Cluster>             formed         = new ArrayList<>();

        Map<String, GraduationResult> classified = new HashMap<>();
        java.util.function.Function<Memory, GraduationResult> classify =
                m -> classified.computeIfAbsent(m.memoryId(), k -> classifier.classify(m));
        int graduateIdx = 0;
        try (var graduate = scope.beginSubStage("graduate", "Graduating experiences", candidates.size())) {
        for (Memory memory : candidates) {
            graduateIdx++;
            try {
                if (absorbed.contains(memory.memoryId())) {
                    pending.remove(memory.memoryId());
                    continue;
                }
                GraduationResult result = classify.apply(memory);
                Identity identity = Identity.of(memory, result);

                // Further evidence for a proposition already held strengthens it.
                if (identity != null) {
                    Cluster planned = formed.stream()
                                            .filter(c -> c.identity.equals(identity) && sameProposition(memory, c.sourceText()))
                                            .findFirst().orElse(null);
                    if (planned != null) {
                        planned.members.add(memory);
                        absorbed.add(memory.memoryId());
                        pending.remove(memory.memoryId());
                        continue;
                    }
                    MindMapNode node = existing.getOrDefault(identity, List.of()).stream()
                                               .filter(n -> sameProposition(memory, n.property("source-text").orElse(n.name())))
                                               .findFirst().orElse(null);
                    if (node != null) {
                        strengthenings.computeIfAbsent(node.id(), k -> new ArrayList<>()).add(memory);
                        strengthened.put(node.id(), node);
                        absorbed.add(memory.memoryId());
                        pending.remove(memory.memoryId());
                        continue;
                    }
                }

                // A new proposition: the corroborated cluster becomes one node.
                List<Memory> cluster = new ArrayList<>();
                cluster.add(memory);
                if (identity != null) {
                    for (Memory other : candidates) {
                        if (other == memory || absorbed.contains(other.memoryId())) {continue;}
                        Identity otherIdentity;
                        try {
                            otherIdentity = Identity.of(other, classify.apply(other));
                        } catch (RuntimeException e) {
                            continue; // reported when it is the seed
                        }
                        if (identity.equals(otherIdentity) && sameProposition(memory, other.text())) {
                            cluster.add(other);
                        }
                    }
                }
                PendingKey key = PendingKey.of(memory);
                String memoryAgentId = memory.subject() != null ? memory.subject().id() : null;
                String entityName = identity != null ? identity.anchor() : null;
                int mentions = lookupMentions(entityName);
                int relationships = entityRelationshipCount(entityName, tenantId);
                GraduationContext context = key != null
                        ? new GraduationContext(cluster.size() - 1, textSimilarity != null ? cluster.size() - 1 : 0,
                                                mentions, relationships, tenantId, memoryAgentId)
                        : new GraduationContext(Integer.MAX_VALUE, 0, mentions, relationships,
                                                tenantId, memoryAgentId);
                double score = scorer.score(memory, context);
                if (score < threshold) {
                    if (key != null && wouldGraduateWithCorroboration(memory, tenantId, memoryAgentId)) {
                        pending.put(memory.memoryId(), key);
                    } else {
                        pending.remove(memory.memoryId());
                    }
                    continue;
                }
                formed.add(new Cluster(identity, result, score, cluster));
                for (Memory m : cluster) {
                    absorbed.add(m.memoryId());
                    pending.remove(m.memoryId());
                }
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Failed to graduate memory "
                                       + memory.memoryId() + " for tenant " + tenantId, e);
            }
        }
        graduate.item(candidates.size(), formed.size(), 0,
                formed.size() + " formed, " + strengthenings.size() + " strengthened");
        }

        for (var entry : strengthenings.entrySet()) {
            try {
                strengthen(strengthened.get(entry.getKey()), entry.getValue(), tenantId);
                lastNodesUpdated++;
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Failed to strengthen node " + entry.getKey() + " for tenant " + tenantId, e);
            }
        }

        LOG.fine("Experience consolidation: " + formed.size() + " nodes formed, " + strengthenings.size()
                 + " strengthened for tenant=" + tenantId);
        if (!formed.isEmpty()) {
            List<NodeInput> graduatedInputs = new ArrayList<>();
            for (Cluster cluster : formed) {
                graduatedInputs.add(graduatedNode(cluster, tenantId, agentSubgraphs));
            }
            List<String> createdIds = mindMapStore.addNodes(graduatedInputs, tenantId);
            lastNodesAdded += createdIds.size();
            for (int i = 0; i < formed.size(); i++) {
                NodeInput input = graduatedInputs.get(i);
                String nodeId = createdIds.get(i);
                Cluster cluster = formed.get(i);
                createEntityEdges(nodeId, cluster, tenantId);
                pendingSignals.add(new AttentionSignal(
                        input.properties().get("agent-id"), tenantId,
                        SignalCategory.EXPERIENCE_GRADUATED,
                        null, input.name(), 0.6,
                        "experience graduated to " + input.properties().getOrDefault("cognitiveKind", "unknown")));
            }
        }

        String lastId = window.get(window.size() - 1).memoryId();
        savePendingAndCursor(tenantId, pending, lastId.equals(cursor) ? null : lastId);
    }

    private void createEntityEdges(String graduatedNodeId, Cluster cluster, String tenantId) {
        Set<String> entityNames = extractEntityNames(cluster);
        if (entityNames.isEmpty()) {return;}

        Set<String> resolved = new java.util.HashSet<>();
        for (String name : entityNames) {
            String entityNodeId = resolveEntityNode(name, tenantId);
            if (entityNodeId != null && !entityNodeId.equals(graduatedNodeId)) {
                resolved.add(entityNodeId);
            }
        }

        for (String entityNodeId : resolved) {
            try {
                mindMapStore.addEdge(EdgeInput.of(graduatedNodeId, entityNodeId, "about")
                                              .withProvenance("experience-consolidation")
                                              .withConfidence(MindMapConfidenceDefaults.forOrigin(
                                                      io.casehub.neocortex.cognitive.ConfidenceOrigin.INFERRED, clock.instant())),
                                     tenantId);
                lastEdgesAdded++;
            } catch (Exception e) {
                LOG.log(Level.FINE, "Failed to create edge from " + graduatedNodeId + " to " + entityNodeId, e);
            }
        }

        if (resolved.isEmpty()) {
            mindMapStore.updateNode(graduatedNodeId,
                                    NodeUpdate.empty().withPropertiesToSet(Map.of("unresolved-entities",
                                                                                  String.join(",", entityNames))),
                                    tenantId);
        }
    }

    private static Set<String> extractEntityNames(Cluster cluster) {
        Set<String> names = new java.util.LinkedHashSet<>();
        for (Memory m : cluster.members()) {
            addCommaList(names, m.attributes().get("related-entities"));
            addCommaList(names, m.attributes().get("mentioned-entities"));
        }
        return names;
    }

    private String resolveEntityNode(String name, String tenantId) {
        MindMapNode resolved = mindMapStore.resolveNode(name, null, tenantId);
        if (resolved != null) {
            return resolved.id();
        }
        var results = mindMapStore.search(MindMapQuery.of(tenantId, 5).withText(name));
        for (var node : results) {
            if (name.equalsIgnoreCase(node.name())) {return node.id();}
        }
        for (var node : results) {
            if (node.name() != null && node.name().toLowerCase(java.util.Locale.ROOT)
                                           .contains(name.toLowerCase(java.util.Locale.ROOT))) {
                return node.id();
            }
        }
        return null;
    }


    private static void addCommaList(Set<String> target, String csv) {
        if (csv == null || csv.isBlank()) {return;}
        for (String part : csv.split(",")) {
            String trimmed = part.strip();
            if (!trimmed.isEmpty()) {target.add(trimmed);}
        }
    }


    /** Agent + observed subject: the unit of corroborating evidence. */
    record PendingKey(String agentId, String subject) {
        static PendingKey of(Memory m) {
            String observed = m.attributes().get(ExperienceAttributeKeys.SUBJECT);
            String agent = m.subject() != null ? m.subject().id() : null;
            return observed == null || agent == null ? null : new PendingKey(agent, observed);
        }

        String encode() { return agentId + SEP + subject; }

        static PendingKey decode(String value) {
            int i = value.indexOf(SEP);
            return i <= 0 ? null : new PendingKey(value.substring(0, i), value.substring(i + 1));
        }

        private static final String SEP = "\u001F";
    }

    /** The agent's own experiences about the subject, most recent first, bounded. */
    private List<Memory> loadEvidence(PendingKey key, String tenantId) {
        var scan = new MemoryScanRequest(tenantId,
                                         ExperienceEvents.DOMAIN.name(),
                                         ExperienceAttributeKeys.SUBJECT, key.subject(),
                                         MAX_EVIDENCE, null,
                                         io.casehub.platform.api.identity.PrincipalId.agent(key.agentId()),
                                         MemoryScanRequest.Order.NEWEST_FIRST);
        // Filed under the agent: the limit counts the agent's own records only.
        return memoryStore.scanSubject(scan, key.agentId());
    }

    /** True when the memory fails only for lack of corroboration (so new evidence can change it). */
    private boolean wouldGraduateWithCorroboration(Memory memory, String tenantId, String agentId) {
        // Integer.MAX_VALUE means "no entity to corroborate" (gate-exempt, no corroboration
        // evidence); this question is about ample corroboration, so use a large finite count.
        return scorer.score(memory, new GraduationContext(AMPLE_CORROBORATION, 0, tenantId, agentId)) >= threshold;
    }

    /** A corroboration count above any configured gate. */
    static final int AMPLE_CORROBORATION = 1_000;

    private Map<String, Integer> buildMentionCache(String tenantId) {
        Map<String, Integer> cache = new HashMap<>();
        String cursor = null;
        while (true) {
            var request = new MemoryScanRequest(tenantId, ExperienceEvents.DOMAIN.name(),
                    null, null, 500, cursor);
            List<Memory> page = memoryStore.scan(request);
            if (page.isEmpty()) break;
            for (Memory mem : page) {
                for (String key : new String[]{ExperienceAttributeKeys.SUBJECT, "goal", "target", ExperienceAttributeKeys.RESULT, ExperienceAttributeKeys.CAPABILITY, "related-entities", "related_entities", "mentioned-entities"}) {
                    String value = mem.attributes().getOrDefault(key, "");
                    if (value.isBlank()) continue;
                    for (String part : value.split(",")) {
                        String name = part.strip().toLowerCase(java.util.Locale.ROOT);
                        if (!name.isEmpty()) {
                            cache.merge(name, 1, Integer::sum);
                        }
                    }
                }
            }
            cursor = page.getLast().memoryId();
        }
        return cache;
    }

    private int lookupMentions(String entityName) {
        if (entityName == null || entityName.isBlank()) return 0;
        String key = entityName.toLowerCase(java.util.Locale.ROOT);
        int direct = mentionCache.getOrDefault(key, 0);
        if (direct > 0) return direct;
        int colon = key.indexOf(':');
        if (colon > 0) {
            return Math.max(mentionCache.getOrDefault(key.substring(0, colon), 0),
                            mentionCache.getOrDefault(key.substring(colon + 1), 0));
        }
        return 0;
    }

    private int entityRelationshipCount(String entityName, String tenantId) {
        if (entityName == null || entityName.isBlank()) return 0;
        MindMapNode resolved = mindMapStore.resolveNode(entityName, null, tenantId);
        if (resolved == null) return 0;
        return mindMapStore.neighbors(resolved.id(), tenantId).size();
    }

    /** Design choice: how many recent source memory ids a node keeps (the count is kept separately). */
    static final int MAX_RECENT_SOURCES = 10;
    /** Design choice: how many not-yet-learned observations a node keeps for CAPS learning. */
    static final int MAX_PENDING_OBSERVATIONS = 20;

    /** Comma-separated ids of the most recent source memories, newest last, at most {@link #MAX_RECENT_SOURCES}. */
    public static final String RECENT_SOURCES = "recent-source-memory-ids";
    /** Valence sign class of the proposition: positive, negative or neutral. Part of node identity. */
    public static final String VALENCE_SIGN = "valence-sign";
    /** What the proposition is about (observed subject, goal or target). Part of node identity. */
    public static final String IDENTITY_ANCHOR = "identity-anchor";
    /**
     * Observations not yet learned from by behavioural synthesis, newest last, at most
     * {@link #MAX_PENDING_OBSERVATIONS}: {@code emotionType|intensity|pleasure|score} entries
     * separated by {@code ;} (empty fields where the observation carried none).
     */
    public static final String PENDING_OBSERVATIONS = "pending-observations";

    /** One graduating cluster: memories that are evidence for one proposition. */
    private record Cluster(Identity identity, GraduationResult result, double score, List<Memory> members) {
        Cluster {members = new ArrayList<>(members);}
        Memory seed() {return members.get(0);}
        String sourceText() {return seed().text() != null ? seed().text() : "";}
    }

    /**
     * Node identity: (agent, what it is about, cognitive kind, valence sign). The proposition
     * itself is compared with {@link #sameProposition}. Null for a memory that can only be its
     * own node (formative memories, and memories with nothing to say what they are about while
     * text similarity is off).
     */
    record Identity(String agentId, String anchor, String kind, String valence) {

        static Identity of(Memory memory, GraduationResult result) {
            if (memory.subject() == null || "formative-experience".equals(result.cognitiveKind())) {return null;}
            String anchor = anchorOf(result.properties(), memory.attributes().get(ExperienceAttributeKeys.SUBJECT));
            String capability = memory.attributes().get(ExperienceAttributeKeys.CAPABILITY);
            if ("judgment".equals(result.cognitiveKind()) && capability != null && !capability.isBlank() && anchor != null) {
                // A judgment is about how something went: the capability and its result.
                anchor = capability.strip().toLowerCase(java.util.Locale.ROOT) + ":" + anchor;
            }
            if (anchor == null) {return null;}
            return new Identity(memory.subject().id(), anchor, result.cognitiveKind(), valenceOf(memory));
        }

        static Identity of(MindMapNode node) {
            String agent = node.property("agent-id").orElse(null);
            String kind = node.property("cognitiveKind").orElse(null);
            if (agent == null || kind == null || "formative-experience".equals(kind)) {return null;}
            String anchor = node.property(IDENTITY_ANCHOR).orElse(anchorOf(node.properties(), null));
            if (anchor == null) {return null;}
            String valence = node.property(VALENCE_SIGN).orElse(sign(node.pleasure()));
            return new Identity(agent, anchor, kind, valence);
        }

        private static String anchorOf(Map<String, String> props, String subject) {
            for (String v : new String[]{subject, props.get("subject"), props.get("goal"), props.get("target")}) {
                if (v != null && !v.isBlank()) {return v.strip().toLowerCase(java.util.Locale.ROOT);}
            }
            return null;
        }
    }

    /**
     * The valence sign of a memory from the signals already resolved on it: its PAD pleasure,
     * else an explicit outcome status (success / failure), else the pleasure of its recorded
     * emotion type (ALMA PAD table). A memory with none of these is "neutral".
     */
    static String valenceOf(Memory memory) {
        if (memory.pleasure() != null && memory.pleasure() != 0.0) {return sign(memory.pleasure());}
        String status = memory.attributes().get(ExperienceAttributeKeys.OUTCOME_STATUS);
        if ("success".equalsIgnoreCase(status)) {return "positive";}
        if ("failure".equalsIgnoreCase(status)) {return "negative";}
        var emotion = emotionType(memory.attributes().get("emotion-type"));
        if (emotion.isPresent()) {
            return sign(io.casehub.neocortex.cognitive.AlmaPadTable.lookup(emotion.get()).pleasure());
        }
        return "neutral";
    }

    static String sign(Double pleasure) {
        if (pleasure == null || pleasure == 0.0) {return "neutral";}
        return pleasure > 0 ? "positive" : "negative";
    }

    private static Optional<io.casehub.neocortex.cognitive.EmotionType> emotionType(String value) {
        if (value == null || value.isBlank()) {return Optional.empty();}
        try {
            return Optional.of(io.casehub.neocortex.cognitive.EmotionType.valueOf(value.strip().toUpperCase(java.util.Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            try {
                return io.casehub.neocortex.cognitive.EmotionType.normalise(value);
            } catch (RuntimeException ignored) {
                return Optional.empty();
            }
        }
    }

    /** Same proposition, by the corroboration test; with text similarity off, identity alone decides. */
    private boolean sameProposition(Memory memory, String otherText) {
        return textSimilarity == null || textSimilarity.similar(memory.text(), otherText);
    }

    /**
     * Confidence of a node held on {@code n} observations: the scorer's noisy-OR over the
     * observations after the first, from the origin's default value.
     */
    static double knowledgeConfidence(io.casehub.neocortex.cognitive.ConfidenceOrigin origin, int n) {
        return DefaultGraduationScorer.expected(MindMapConfidenceDefaults.defaultValue(origin), Math.max(0, n - 1), 1.0);
    }

    private static String observationEntry(Memory m, double score) {
        String emotion = m.attributes().getOrDefault("emotion-type", "");
        String intensity = m.attributes().getOrDefault("emotion-intensity", "");
        String pleasure = m.pleasure() != null ? String.valueOf(m.pleasure()) : "";
        return emotion.replace("|", "").replace(";", "") + "|" + intensity.replace("|", "").replace(";", "")
               + "|" + pleasure + "|" + score;
    }

    private static String appendBounded(String existing, List<String> added, String sep, int max) {
        List<String> all = new ArrayList<>();
        if (existing != null && !existing.isBlank()) {all.addAll(List.of(existing.split(java.util.regex.Pattern.quote(sep))));}
        all.addAll(added);
        while (all.size() > max) {all.removeFirst();}
        return String.join(sep, all);
    }

    private NodeInput graduatedNode(Cluster cluster, String tenantId, Map<String, String> agentSubgraphs) {
        Memory           memory = cluster.seed();
        GraduationResult result = cluster.result();
        int              n      = cluster.members().size();
        String           anchor = cluster.identity() != null ? cluster.identity().anchor() : null;
        int              mentions = lookupMentions(anchor);
        int              rels     = entityRelationshipCount(anchor, tenantId);
        double           score  = n > 1 ? Math.max(cluster.score(), safeScore(memory, n, tenantId, mentions, rels)) : cluster.score();

        Map<String, String> properties = new HashMap<>(result.properties());
        properties.put("source-memory-id", memory.memoryId());
        properties.put(RECENT_SOURCES, appendBounded(null,
                                                     cluster.members().stream().map(Memory::memoryId).toList(), ",", MAX_RECENT_SOURCES));
        properties.put("source-text", memory.text() != null ? memory.text() : "");
        properties.put("graduation-score", String.valueOf(score));
        properties.put("event-type",
                       memory.attributes().getOrDefault(
                               ExperienceAttributeKeys.EVENT_TYPE, "unknown"));
        properties.put("agent-id", memory.subject().id());
        properties.put("cognitiveKind", result.cognitiveKind());
        properties.put(io.casehub.neocortex.mindmap.NodeActivity.OBSERVATION_COUNT, String.valueOf(n));
        properties.put(io.casehub.neocortex.mindmap.NodeActivity.LAST_OBSERVED, clock.instant().toString());
        properties.put(PENDING_OBSERVATIONS, appendBounded(null,
                                                           cluster.members().stream().map(m -> observationEntry(m, score)).toList(), ";", MAX_PENDING_OBSERVATIONS));
        if (cluster.identity() != null) {
            properties.put(VALENCE_SIGN, cluster.identity().valence());
            properties.put(IDENTITY_ANCHOR, cluster.identity().anchor());
        } else {
            properties.put(VALENCE_SIGN, valenceOf(memory));
        }

        String agentId = memory.subject().id();
        String subgraphId = agentSubgraphs.computeIfAbsent(agentId,
                                                           id -> SubgraphUtils.ensureNamedSubgraph(mindMapStore,
                                                                                                   "cognitive-" + id, SubgraphTypes.COGNITIVE, tenantId));

        var origin = result.confidenceOrigin();
        var base   = MindMapConfidenceDefaults.forOrigin(origin, clock.instant());
        NodeInput nodeInput = NodeInput.of(propositionName(result, memory), subgraphId)
                                       .withConfidence(base.withValue(knowledgeConfidence(origin, n)))
                                       .withProvenance("experience-consolidation")
                                       .withProperties(properties);

        Set<NodeRef> transcriptRefs = computeTranscriptRef(cluster.members());
        if (!transcriptRefs.isEmpty()) {
            nodeInput = nodeInput.withRefs(transcriptRefs);
        }

        if (memory.pleasure() != null) {nodeInput = nodeInput.withPleasure(memory.pleasure());}
        if (memory.arousal() != null) {nodeInput = nodeInput.withArousal(memory.arousal());}
        if (memory.dominance() != null) {nodeInput = nodeInput.withDominance(memory.dominance());}
        return nodeInput;
    }

    private static Set<NodeRef> computeTranscriptRef(List<Memory> members) {
        String  earliest     = null;
        String  latest       = null;
        Instant earliestTime = null;
        Instant latestTime   = null;

        for (Memory m : members) {
            String ref = m.attributes().get(ExperienceAttributeKeys.TRANSCRIPT_REF);
            if (ref == null || ref.isBlank()) {continue;}
            Instant ts = parseTimestamp(m.attributes().get(ExperienceAttributeKeys.TIMESTAMP));
            if (earliest == null || (ts != null && earliestTime != null && ts.isBefore(earliestTime))) {
                earliest     = ref;
                earliestTime = ts;
            }
            String refEnd       = m.attributes().get(ExperienceAttributeKeys.TRANSCRIPT_REF_END);
            String candidateEnd = refEnd != null ? refEnd : ref;
            if (latest == null || (ts != null && latestTime != null && ts.isAfter(latestTime))) {
                latest     = candidateEnd;
                latestTime = ts;
            }
        }

        if (earliest == null) {return Set.of();}
        if (earliest.equals(latest)) {
            return Set.of(TranscriptRef.of(earliest));
        }
        return Set.of(TranscriptRef.ofRange(earliest, latest));
    }

    private static Instant parseTimestamp(String value) {
        if (value == null || value.isBlank()) {return null;}
        try {return Instant.parse(value);} catch (Exception e) {return null;}
    }


    /** The scorer's score for a memory backed by {@code n} observations in all; 0 when it fails. */
    private double safeScore(Memory memory, int n, String tenantId,
                              int mentionCount, int relationshipCount) {
        try {
            String agentId = memory.subject() != null ? memory.subject().id() : null;
            return scorer.score(memory, new GraduationContext(n - 1, textSimilarity != null ? n - 1 : 0,
                    mentionCount, relationshipCount, tenantId, agentId));
        } catch (RuntimeException e) {
            return 0.0;
        }
    }

    /**
     * Records further observations of an existing node: observation count and last observed
     * time ({@link io.casehub.neocortex.mindmap.NodeActivity}), the bounded recent-source list,
     * confidence and graduation score recomputed over the new count, and one pending
     * observation per memory for behavioural synthesis to learn from.
     */
    private void strengthen(MindMapNode node, List<Memory> memories, String tenantId) {
        var activity = io.casehub.neocortex.mindmap.NodeActivity.observed(node, clock.instant());
        int previous = Math.max(1, parseCount(node.properties().get(io.casehub.neocortex.mindmap.NodeActivity.OBSERVATION_COUNT)));
        int n = previous + memories.size();
        Memory latest = memories.get(memories.size() - 1);
        double oldScore = node.property("graduation-score").map(ExperienceConsolidationPhase::parseDouble).orElse(0.0);
        String anchor = node.property(IDENTITY_ANCHOR).orElse(null);
        int mentions = lookupMentions(anchor);
        int relationships = mindMapStore.neighbors(node.id(), tenantId).size();
        double score = Math.max(oldScore, safeScore(latest, n, tenantId, mentions, relationships));

        Map<String, String> props = new HashMap<>(activity.propertiesToSet());
        props.put(io.casehub.neocortex.mindmap.NodeActivity.OBSERVATION_COUNT, String.valueOf(n));
        props.put("graduation-score", String.valueOf(score));
        props.put(RECENT_SOURCES, appendBounded(
                node.property(RECENT_SOURCES).orElse(node.property("source-memory-id").orElse("")),
                memories.stream().map(Memory::memoryId).toList(), ",", MAX_RECENT_SOURCES));
        props.put(PENDING_OBSERVATIONS, appendBounded(node.property(PENDING_OBSERVATIONS).orElse(""),
                memories.stream().map(m -> observationEntry(m, score)).toList(), ";", MAX_PENDING_OBSERVATIONS));
        if (node.property("caps-processed").isPresent() && node.property(BehavioralSynthesisPhase.CAPS_PROCESSED_COUNT).isEmpty()) {
            // Processed before counts were kept: it has learned from what it held.
            props.put(BehavioralSynthesisPhase.CAPS_PROCESSED_COUNT, String.valueOf(previous));
        }

        NodeUpdate update = NodeUpdate.empty().withPropertiesToSet(props);
        var origin = node.confidence() != null ? node.confidence().origin()
                                               : io.casehub.neocortex.cognitive.ConfidenceOrigin.INFERRED;
        var confidence = node.confidence() != null ? node.confidence()
                                                   : MindMapConfidenceDefaults.forOrigin(origin, clock.instant());
        update = update.withConfidence(confidence.withValue(
                Math.max(confidence.value(), knowledgeConfidence(origin, n))));
        mindMapStore.updateNode(node.id(), update, tenantId);
        createStrengthenEdges(node.id(), memories, tenantId);
    }

    private void createStrengthenEdges(String nodeId, List<Memory> memories, String tenantId) {
        Set<String> existingTargets = new java.util.HashSet<>();
        for (var edge : mindMapStore.neighbors(nodeId, tenantId)) {
            existingTargets.add(edge.targetNodeId());
            existingTargets.add(edge.sourceNodeId());
        }
        Set<String> entityNames = new java.util.LinkedHashSet<>();
        for (Memory m : memories) {
            addCommaList(entityNames, m.attributes().get("related-entities"));
            addCommaList(entityNames, m.attributes().get("mentioned-entities"));
        }
        for (String name : entityNames) {
            String entityNodeId = resolveEntityNode(name, tenantId);
            if (entityNodeId != null && !entityNodeId.equals(nodeId) && !existingTargets.contains(entityNodeId)) {
                try {
                    mindMapStore.addEdge(EdgeInput.of(nodeId, entityNodeId, "about")
                            .withProvenance("experience-consolidation")
                            .withConfidence(MindMapConfidenceDefaults.forOrigin(
                                    io.casehub.neocortex.cognitive.ConfidenceOrigin.INFERRED, clock.instant())),
                            tenantId);
                    lastEdgesAdded++;
                } catch (Exception e) {
                    LOG.log(Level.FINE, "Failed to create strengthen edge from " + nodeId + " to " + entityNodeId, e);
                }
            }
        }
    }

    private static int parseCount(String v) {
        if (v == null) {return 0;}
        try {return Integer.parseInt(v.trim());} catch (NumberFormatException e) {return 0;}
    }

    private static double parseDouble(String v) {
        try {return Double.parseDouble(v.trim());} catch (RuntimeException e) {return 0.0;}
    }

    private String propositionName(GraduationResult result, Memory memory) {
        if (summariser != null && memory.text() != null && !memory.text().isBlank()) {
            try {
                String summary = summariser.summarise(List.of(memory.text()));
                if (summary != null && !summary.isBlank()) {
                    return shorten(firstSentence(summary), MAX_NAME_LENGTH);
                }
            } catch (Exception e) {
                LOG.log(Level.FINE, "Summariser failed; using deterministic name", e);
            }
        }
        return graduatedNodeName(result, memory);
    }

    private Map<String, PendingKey> loadPending(String tenantId) {
        var result = new java.util.TreeMap<String, PendingKey>();
        findSentinelNode(tenantId).ifPresent(sentinel -> {
            for (var entry : sentinel.properties().entrySet()) {
                if (entry.getKey().startsWith(PENDING_PREFIX)) {
                    PendingKey key = PendingKey.decode(entry.getValue());
                    if (key != null) {result.put(entry.getKey().substring(PENDING_PREFIX.length()), key);}
                }
            }
        });
        return result;
    }

    private void savePendingAndCursor(String tenantId, Map<String, PendingKey> pending, String newCursor) {
        // Bound the pending set; the oldest (lowest id) are dropped first.
        var bounded = new java.util.TreeMap<>(pending);
        while (bounded.size() > MAX_PENDING) {bounded.pollFirstEntry();}

        Map<String, String> wanted = new HashMap<>();
        bounded.forEach((id, key) -> wanted.put(PENDING_PREFIX + id, key.encode()));
        if (newCursor != null) {wanted.put(CURSOR_PROPERTY, newCursor);}

        Optional<MindMapNode> sentinel = findSentinelNode(tenantId);
        if (sentinel.isEmpty()) {
            if (wanted.isEmpty()) {return;}
            mindMapStore.addNode(
                NodeInput.of(SENTINEL_NAME, findOrCreateTypeSystemSubgraph(tenantId))
                    .withProperties(wanted)
                    .withProvenance("experience-consolidation"),
                tenantId);
            return;
        }
        var toRemove = new java.util.HashSet<String>();
        for (var key : sentinel.get().properties().keySet()) {
            if ((key.startsWith(PENDING_PREFIX) || key.startsWith(LEGACY_BLOCKED_TICKS_PREFIX))
                && !wanted.containsKey(key)) {
                toRemove.add(key);
            }
        }
        var toSet = new HashMap<String, String>();
        wanted.forEach((k, v) -> {
            if (!v.equals(sentinel.get().properties().get(k))) {toSet.put(k, v);}
        });
        if (toSet.isEmpty() && toRemove.isEmpty()) {return;}
        NodeUpdate update = NodeUpdate.empty();
        if (!toSet.isEmpty()) {update = update.withPropertiesToSet(toSet);}
        if (!toRemove.isEmpty()) {update = update.withPropertiesToRemove(toRemove);}
        mindMapStore.updateNode(sentinel.get().id(), update, tenantId);
    }

    /**
     * A concise proposition for the node name; the full experience text is kept in the
     * {@code source-text} property. Deterministic: the first sentence of the text, cut at a
     * word boundary, with the graduation anchor (subject, goal or target) prefixed when the
     * sentence does not mention it. The kind is in {@code cognitiveKind}, not the name.
     */
    static String graduatedNodeName(GraduationResult result, Memory memory) {
        String sentence = firstSentence(memory.text() != null ? memory.text() : "");
        String anchor = switch (result.cognitiveKind()) {
            case "belief" -> result.properties().getOrDefault("subject", "");
            case "intention" -> result.properties().getOrDefault("goal", "");
            case "judgment" -> result.properties().getOrDefault("target", "");
            default -> "";
        };
        String name = !anchor.isBlank()
                      && !sentence.toLowerCase(java.util.Locale.ROOT).contains(anchor.toLowerCase(java.util.Locale.ROOT))
                      ? anchor + ": " + sentence : sentence;
        return shorten(name, MAX_NAME_LENGTH);
    }

    static String firstSentence(String text) {
        String collapsed = text.strip().replaceAll("\\s+", " ");
        var m = java.util.regex.Pattern.compile("[.!?;](\\s|$)").matcher(collapsed);
        String first = m.find() ? collapsed.substring(0, m.start()) : collapsed;
        return first.replaceAll("[\\s,:;.!?-]+$", "");
    }

    static String shorten(String text, int maxLen) {
        if (text.length() <= maxLen) {return text;}
        int cut = text.lastIndexOf(' ', maxLen - 1);
        if (cut < maxLen / 2) {cut = maxLen - 1;}
        return text.substring(0, cut).replaceAll("[\\s,:;.!?-]+$", "") + "…";
    }

    private List<MindMapNode> loadGraduatedNodes(String tenantId) {
        return mindMapStore.search(MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.COGNITIVE)
                .withRequiredProperty("source-memory-id"));
    }

    /** Every memory already held as evidence by a node (its first source and its recent sources). */
    private static Set<String> sourceMemoryIds(List<MindMapNode> nodes) {
        Set<String> ids = new java.util.HashSet<>();
        for (MindMapNode n : nodes) {
            n.property("source-memory-id").ifPresent(ids::add);
            n.property(RECENT_SOURCES).ifPresent(v -> {
                for (String id : v.split(",")) {if (!id.isBlank()) {ids.add(id);}}
            });
        }
        return ids;
    }

    /**
     * What this phase has finished with, as saved on its sentinel node: the cursor (every
     * experience at or before it has been read and graduated, merged into a node, or failed the
     * gate) and the pending set (memories waiting for corroboration, by agent and subject).
     *
     * @param cursor  the last experience memory id read; null before the first pass
     * @param pending pending memory id to {@code agentId + U+001F + subject}
     */
    public record Progress(@org.jspecify.annotations.Nullable String cursor, Map<String, String> pending) {
        public Progress {
            pending = Map.copyOf(pending);
        }

        /**
         * Whether this phase may still read the memory: it is beyond the cursor (not read yet), it is
         * pending, or it is evidence for a pending memory (same agent and subject).
         */
        public boolean stillNeeds(Memory memory) {
            if (cursor == null || memory.memoryId().compareTo(cursor) > 0) {return true;}
            if (pending.containsKey(memory.memoryId())) {return true;}
            PendingKey key = PendingKey.of(memory);
            return key != null && pending.containsValue(key.encode());
        }
    }

    /** This phase's progress in {@code tenantId}, read from the MindMap store. */
    public static Progress progress(MindMapStore store, String tenantId) {
        var sentinel = store.search(MindMapQuery.of(tenantId, 100).withType(SubgraphTypes.TYPE_SYSTEM)).stream()
                            .filter(n -> SENTINEL_NAME.equals(n.name()))
                            .findFirst();
        if (sentinel.isEmpty()) {return new Progress(null, Map.of());}
        var pending = new HashMap<String, String>();
        sentinel.get().properties().forEach((k, v) -> {
            if (k.startsWith(PENDING_PREFIX)) {pending.put(k.substring(PENDING_PREFIX.length()), v);}
        });
        return new Progress(sentinel.get().property(CURSOR_PROPERTY).orElse(null), pending);
    }

    private String loadCursor(String tenantId) {
        return findSentinelNode(tenantId)
            .flatMap(n -> n.property(CURSOR_PROPERTY))
            .orElse(null);
    }

    private Optional<MindMapNode> findSentinelNode(String tenantId) {
        return mindMapStore.search(
                MindMapQuery.of(tenantId, 100).withType(SubgraphTypes.TYPE_SYSTEM))
            .stream()
            .filter(n -> SENTINEL_NAME.equals(n.name()))
            .findFirst();
    }

    private String findOrCreateTypeSystemSubgraph(String tenantId) {
        return SubgraphUtils.ensureSubgraph(mindMapStore, "Type System", SubgraphTypes.TYPE_SYSTEM, tenantId);
    }
}
