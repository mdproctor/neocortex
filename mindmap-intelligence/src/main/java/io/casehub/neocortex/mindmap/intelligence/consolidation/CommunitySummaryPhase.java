package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.ConsolidationTraits;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;
import io.casehub.platform.agent.session.SessionPipeline;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@ApplicationScoped
@Priority(250)
public class CommunitySummaryPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
        CommunitySummaryPhase.class.getName());

    private final MindMapStore store;
    private volatile SessionPipeline sessionPipeline;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;
    private final int k;
    private final int minClusterSize;
    private final int maxPerPass;
    private final boolean enabled;


    @Inject
    public CommunitySummaryPhase(MindMapStore store,
                                 @ConfigProperty(name = "casehub.mindmap.consolidation.community-summary.enabled",
                                                 defaultValue = "false") boolean enabled) {
        this(store, 3, 4, 5, enabled);
    }

    CommunitySummaryPhase(MindMapStore store, int k, int minClusterSize, int maxPerPass) {
        this.store          = store;
        this.k              = k;
        this.minClusterSize = minClusterSize;
        this.maxPerPass     = maxPerPass;
        this.enabled        = true;
    }

    CommunitySummaryPhase(MindMapStore store, int k, int minClusterSize, int maxPerPass, boolean enabled) {
        this.store          = store;
        this.k              = k;
        this.minClusterSize = minClusterSize;
        this.maxPerPass     = maxPerPass;
        this.enabled        = enabled;
    }


    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String name() {
        return "community-summary";
    }

    @Override
    public void setSessionPipeline(SessionPipeline pipeline) {
        this.sessionPipeline = pipeline;
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }


    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (!enabled) return;

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        List<String> sgIds     = orderedSubgraphs(tenantId, subgraphPriority);
        int          generated = 0;

        List<NodeInput>    newSummaryInputs    = new ArrayList<>();
        List<List<String>> newSummaryMemberIds = new ArrayList<>();

        try (var detect = scope.beginSubStage("detect", "Detecting communities", sgIds.size())) {
        for (String sgId : sgIds) {
            if (generated >= maxPerPass) {break;}
            List<MindMapAnalyzer.KCore> rawCores = MindMapAnalyzer.kCores(store, sgId, tenantId, k);
            List<MindMapAnalyzer.KCore> cores = rawCores.stream()
                                                        .map(core -> {
                                                            Set<String> filtered = core.nodeIds().stream()
                                                                                       .filter(id -> {
                                                                                           try {
                                                                                               return !store.getNode(id, tenantId).traits().contains(ConsolidationTraits.SUMMARY);
                                                                                           } catch (Exception e) {
                                                                                               return true;
                                                                                           }
                                                                                       })
                                                                                       .collect(Collectors.toSet());
                                                            return new MindMapAnalyzer.KCore(filtered, core.density());
                                                        })
                                                        .filter(core -> !core.nodeIds().isEmpty())
                                                        .toList();
            Set<String> currentHashes = new HashSet<>();

            for (MindMapAnalyzer.KCore core : cores) {
                String coreHash = hashIds(core.nodeIds());
                currentHashes.add(coreHash);
            }

            cleanupStaleSummaries(sgId, tenantId, currentHashes);

            for (MindMapAnalyzer.KCore core : cores) {
                if (generated >= maxPerPass) {break;}
                if (core.nodeIds().size() < minClusterSize) {continue;}

                String coreHash   = hashIds(core.nodeIds());
                String memberHash = computeMemberHash(core.nodeIds(), tenantId);

                var existing = findSummaryByCoreHash(sgId, tenantId, coreHash);
                if (existing.isPresent()) {
                    MindMapNode summary = existing.get();
                    if (memberHash.equals(summary.property("memberHash").orElse(""))) {
                        continue;
                    }
                    String title = generateTitle(core.nodeIds(), tenantId);
                    store.updateNode(summary.id(),
                                     NodeUpdate.empty().withName(title).withPropertiesToSet(Map.of(
                                             "memberHash", memberHash,
                                             "memberCount", String.valueOf(core.nodeIds().size()),
                                             "generatedAt", clock.instant().toString())),
                                     tenantId);
                    generated++;
                } else {
                    String title = generateTitle(core.nodeIds(), tenantId);
                    // A summary names its members, so it belongs to the agent whose nodes they all are.
                    // A summary of several agents' nodes (or of nobody's) gets no owner: no agent sees
                    // it. It is never marked public; only the host writes public content.
                    var summaryProps = new java.util.HashMap<String, String>(Map.of(
                            "coreHash", coreHash,
                            "memberHash", memberHash,
                            "memberCount", String.valueOf(core.nodeIds().size()),
                            "generatedAt", clock.instant().toString()));
                    NodeInput summaryInput = NodeInput.of(title, sgId).withTraits(Set.of(ConsolidationTraits.SUMMARY));
                    String owner = commonOwner(core.nodeIds(), tenantId);
                    if (owner != null) {
                        summaryProps.put(io.casehub.neocortex.cognitive.AgentVisibility.AGENT_ID, owner);
                        summaryInput = summaryInput.withPrincipalId(io.casehub.platform.api.identity.PrincipalId.agent(owner));
                    }
                    newSummaryInputs.add(summaryInput.withProperties(summaryProps));
                    newSummaryMemberIds.add(new ArrayList<>(core.nodeIds()));
                    generated++;
                }
            }
        }
        detect.item(1, sgIds.size(), 0, generated + " communities found across " + sgIds.size() + " subgraphs");
        }

        try (var summarize = scope.beginSubStage("summarize", "Generating summaries", newSummaryInputs.size())) {
        if (!newSummaryInputs.isEmpty()) {
            List<String>    summaryIds = store.addNodes(newSummaryInputs, tenantId);
            List<EdgeInput> edgeInputs = new ArrayList<>();
            for (int i = 0; i < summaryIds.size(); i++) {
                String summaryId = summaryIds.get(i);
                for (String nodeId : newSummaryMemberIds.get(i)) {
                    edgeInputs.add(EdgeInput.of(summaryId, nodeId, "summarizes"));
                }
            }
            store.addEdges(edgeInputs, tenantId);
        }
        summarize.item(1, newSummaryInputs.size(), 0,
                "created " + newSummaryInputs.size() + " summary nodes");
        }
    }

    private void cleanupStaleSummaries(String sgId, String tenantId,
                                        Set<String> currentHashes) {
        List<MindMapNode> summaries = store.nodesIn(sgId, tenantId).stream()
            .filter(n -> n.traits().contains(ConsolidationTraits.SUMMARY))
            .toList();
        for (MindMapNode summary : summaries) {
            String hash = summary.property("coreHash").orElse("");
            if (!currentHashes.contains(hash)) {
                store.eraseNode(summary.id(), tenantId);
            }
        }
    }

    private Optional<MindMapNode> findSummaryByCoreHash(String sgId, String tenantId,
                                                          String coreHash) {
        return store.nodesIn(sgId, tenantId).stream()
            .filter(n -> n.traits().contains(ConsolidationTraits.SUMMARY))
            .filter(n -> coreHash.equals(n.property("coreHash").orElse("")))
            .findFirst();
    }

    /** The agent that owns every one of these nodes, or null when they are not all one agent's. */
    private @org.jspecify.annotations.Nullable String commonOwner(Set<String> nodeIds, String tenantId) {
        String owner = null;
        for (String id : nodeIds) {
            MindMapNode node;
            try {
                node = store.getNode(id, tenantId);
            } catch (Exception e) {
                return null;
            }
            String nodeOwner = node == null ? null : io.casehub.neocortex.mindmap.NodeOwnership.owner(node);
            if (nodeOwner == null || (owner != null && !owner.equals(nodeOwner))) {return null;}
            owner = nodeOwner;
        }
        return owner;
    }

    private String generateTitle(Set<String> nodeIds, String tenantId) {
        List<String> names = nodeIds.stream()
            .map(id -> { try { return store.getNode(id, tenantId).name(); }
                         catch (Exception e) { return id; } })
            .sorted()
            .toList();
        return "Summary: " + String.join(", ",
            names.subList(0, Math.min(3, names.size())));
    }

    private String computeMemberHash(Set<String> nodeIds, String tenantId) {
        List<String> parts = nodeIds.stream().sorted().map(id -> {
            try {
                MindMapNode node = store.getNode(id, tenantId);
                return id + ":" + (node != null ? node.name() : "");
            } catch (Exception e) { return id; }
        }).toList();
        return hashString(String.join("|", parts));
    }

    private String hashIds(Set<String> ids) {
        return hashString(ids.stream().sorted().collect(Collectors.joining("|")));
    }

    private String hashString(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private List<String> orderedSubgraphs(String tenantId, List<String> priority) {
        List<String> all = store.listSubgraphs(tenantId).stream()
            .map(MindMapSubgraph::id)
            .collect(Collectors.toCollection(ArrayList::new));
        List<String> ordered = new ArrayList<>();
        for (String sgId : priority) {
            if (all.remove(sgId)) ordered.add(sgId);
        }
        ordered.addAll(all);
        return ordered;
    }
}
