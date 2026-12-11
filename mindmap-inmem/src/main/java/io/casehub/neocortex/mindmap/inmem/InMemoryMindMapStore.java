package io.casehub.neocortex.mindmap.inmem;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.cognitive.PrincipalVisibility;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.EdgeTypeDefinition;
import io.casehub.neocortex.mindmap.MergeConflict;
import io.casehub.neocortex.mindmap.MergeResult;
import io.casehub.neocortex.mindmap.MindMapCapability;
import io.casehub.neocortex.mindmap.MindMapConfidenceDefaults;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.MindMapVocabulary;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeRef;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SupersessionStatus;
import io.casehub.neocortex.mindmap.ValidationTier;
import io.casehub.neocortex.mindmap.VocabularyConflictException;
import io.casehub.platform.api.identity.PrincipalId;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListMap;

@Alternative
@Priority(2)
@ApplicationScoped
public class InMemoryMindMapStore implements MindMapStore,
        io.casehub.neocortex.cognitive.world.Snapshottable<io.casehub.neocortex.mindmap.MindMapStoreSnapshot> {

    // Sorted maps: iteration (search, traversal, merge) follows id order, which is creation order
    // when the store counts its ids, so a run over this store replays exactly.
    private final Map<String, StoredNode> nodes = new ConcurrentSkipListMap<>();
    private final Map<String, MindMapSubgraph> subgraphs = new ConcurrentSkipListMap<>();
    private final Map<String, Map<String, String>> aliasesByTenant = new ConcurrentSkipListMap<>();
    private final Map<String, String> canonicalEdgeTypes = new ConcurrentSkipListMap<>();
    private final Map<String, EdgeTypeDefinition> edgeTypeDefinitions = new ConcurrentSkipListMap<>();
    private final Map<String, StoredEdge> edges = new ConcurrentSkipListMap<>();
    private volatile java.time.Clock clock;
    private volatile io.casehub.neocortex.cognitive.world.IdSource ids;

    /** On the system clock, with random UUID ids. */
    public InMemoryMindMapStore() {
        this(java.time.Clock.systemUTC(), io.casehub.neocortex.cognitive.world.IdSource.randomUuid());
    }

    /**
     * With {@code clock} for every time the store stamps (created, updated, superseded, reinstated,
     * default confidence) and {@code ids} for the ids of nodes, edges and subgraphs. A simulated
     * clock and a {@link io.casehub.neocortex.cognitive.world.SequenceIdSource} make a run replayable.
     */
    public InMemoryMindMapStore(java.time.Clock clock, io.casehub.neocortex.cognitive.world.IdSource ids) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.ids = java.util.Objects.requireNonNull(ids, "ids");
    }

    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    public void setIdSource(io.casehub.neocortex.cognitive.world.IdSource ids) {
        this.ids = java.util.Objects.requireNonNull(ids, "ids");
    }

    public void clearAll() {
        nodes.clear();
        subgraphs.clear();
        aliasesByTenant.clear();
        canonicalEdgeTypes.clear();
        edgeTypeDefinitions.clear();
        edges.clear();
    }

    @Override
    public void registerVocabulary(MindMapVocabulary vocabulary) {
        for (EdgeTypeDefinition def : vocabulary.edgeTypes()) {
            String canonical = def.canonical();
            if (canonicalEdgeTypes.containsKey(canonical)
                && !edgeTypeDefinitions.containsKey(canonical)) {
                throw new VocabularyConflictException(
                    "'" + canonical + "' is already registered as an alias of another canonical type");
            }

            for (String alias : def.aliases()) {
                String existingCanonical = canonicalEdgeTypes.get(alias);
                if (existingCanonical != null && !existingCanonical.equals(canonical)) {
                    throw new VocabularyConflictException(
                        "'" + alias + "' is already mapped to canonical '" + existingCanonical + "'");
                }
                if (edgeTypeDefinitions.containsKey(alias) && !alias.equals(canonical)) {
                    throw new VocabularyConflictException(
                        "'" + alias + "' is already a canonical type and cannot be an alias of '" + canonical + "'");
                }
            }

            edgeTypeDefinitions.put(canonical, def);
            canonicalEdgeTypes.put(canonical, canonical);
            for (String alias : def.aliases()) {
                canonicalEdgeTypes.put(alias, canonical);
            }
        }
    }

    @Override
    public List<EdgeTypeDefinition> registeredEdgeTypes() {
        return List.copyOf(edgeTypeDefinitions.values());
    }


    @Override
    public String addNode(NodeInput input, String tenantId) {
        String  id  = ids.next();
        Instant now = clock.instant();
        Confidence confidence = input.confidence() != null
                                ? input.confidence()
                                : MindMapConfidenceDefaults.forOrigin(ConfidenceOrigin.STATED, now);

        MindMapSubgraph sg = subgraphs.get(input.subgraphId());
        String sgType = sg != null ? sg.type() : "";
        StoredNode node = new StoredNode(id, input.name(), input.subgraphId(), sgType,
                                         confidence, input.provenance(),
                                         now, now,
                                         input.validFrom(), input.validUntil(),
                                         new java.util.TreeSet<>(input.traits()), new java.util.LinkedHashSet<>(input.refs()),
                                         input.pleasure(), input.arousal(), input.dominance(),
                                         new java.util.TreeMap<>(input.properties()), tenantId,
                                         input.principalId(), input.sharedWith(),
                                         null, null, null, null);
        nodes.put(id, node);
        return id;}

    @Override
    public MindMapNode getNode(String nodeId, String tenantId) {
        StoredNode node = nodes.get(nodeId);
        if (node == null || !node.tenantId.equals(tenantId)) return null;
        return node;
    }

    @Override
    public void updateNode(String nodeId, NodeUpdate update, String tenantId) {
        StoredNode node = nodes.get(nodeId);
        if (node == null || !node.tenantId.equals(tenantId)) {
            throw new IllegalArgumentException("Node not found: " + nodeId);
        }

        if (update.name() != null) {node.name = update.name();}
        if (update.confidence() != null) {node.confidence = update.confidence();}
        if (update.validFrom() != null) {node.validFrom = update.validFrom();}
        if (update.validUntil() != null) {node.validUntil = update.validUntil();}
        if (update.pleasure() != null) {node.pleasure = update.pleasure();}
        if (update.arousal() != null) {node.arousal = update.arousal();}
        if (update.dominance() != null) {node.dominance = update.dominance();}

        node.traits.addAll(update.traitsToAdd());
        node.traits.removeAll(update.traitsToRemove());
        node.refs.addAll(update.refsToAdd());
        node.refs.removeAll(update.refsToRemove());
        update.propertiesToSet().forEach((k, v) -> node.properties.put(k, v));
        update.propertiesToRemove().forEach(k -> node.properties.remove(k));

        node.updatedAt = clock.instant();}

    @Override
    public String createSubgraph(SubgraphInput input, String tenantId) {
        String id = ids.next();
        subgraphs.put(id, new MindMapSubgraph(id, input.name(), input.type(),
            input.rootNodeId(), tenantId, clock.instant()));
        return id;
    }

    @Override
    public MindMapSubgraph getSubgraph(String subgraphId, String tenantId) {
        MindMapSubgraph sg = subgraphs.get(subgraphId);
        if (sg == null || !sg.tenantId().equals(tenantId)) return null;
        return sg;
    }

    @Override
    public void updateSubgraph(String subgraphId, String rootNodeId, String tenantId) {
        MindMapSubgraph sg = subgraphs.get(subgraphId);
        if (sg == null || !sg.tenantId().equals(tenantId))
            throw new IllegalArgumentException("Subgraph not found: " + subgraphId);
        subgraphs.put(subgraphId, new MindMapSubgraph(sg.id(), sg.name(), sg.type(),
            rootNodeId, sg.tenantId(), sg.createdAt()));
    }

    @Override
    public List<MindMapSubgraph> listSubgraphs(String tenantId) {
        return subgraphs.values().stream()
                        .filter(sg -> sg.tenantId().equals(tenantId))
                        .toList();
    }


    @Override
    public List<MindMapNode> nodesIn(String subgraphId, String tenantId) {
        return nodes.values().stream()
            .filter(n -> n.tenantId.equals(tenantId))
            .filter(n -> n.subgraphId.equals(subgraphId))
            .filter(n -> !n.isSuperseded())
            .map(n -> (MindMapNode) n)
            .toList();
    }

    @Override
    public List<MindMapNode> nodesWithoutEdges(String subgraphId, String tenantId) {
        Set<String> connectedIds = new HashSet<>();
        for (StoredEdge e : edges.values()) {
            if (e.tenantId.equals(tenantId)) {
                connectedIds.add(e.sourceNodeId);
                connectedIds.add(e.targetNodeId);
            }
        }
        return nodesIn(subgraphId, tenantId).stream()
                                            .filter(n -> !connectedIds.contains(n.id()))
                                            .toList();
    }


    @Override
    public void addAlias(String nodeId, String alias, String tenantId) {
        StoredNode node = nodes.get(nodeId);
        if (node == null || !node.tenantId.equals(tenantId))
            throw new IllegalArgumentException("Node not found: " + nodeId);
        aliasesByTenant.computeIfAbsent(tenantId, k -> new ConcurrentSkipListMap<>())
            .put(alias.toLowerCase(), nodeId);
    }

    @Override
    public void removeAlias(String nodeId, String alias, String tenantId) {
        Map<String, String> aliases = aliasesByTenant.get(tenantId);
        if (aliases != null) {
            aliases.remove(alias.toLowerCase());
        }
    }

    @Override
    public Set<String> getAliases(String nodeId, String tenantId) {
        Map<String, String> aliases = aliasesByTenant.get(tenantId);
        if (aliases == null) {return Set.of();}
        Set<String> result = new java.util.TreeSet<>();
        for (Map.Entry<String, String> entry : aliases.entrySet()) {
            if (entry.getValue().equals(nodeId)) {
                result.add(entry.getKey());
            }
        }
        return Set.copyOf(result);
    }


    @Override
    public MindMapNode resolveNode(String nameOrAlias, String subgraphId, String tenantId) {
        Map<String, String> aliases = aliasesByTenant.get(tenantId);
        if (aliases != null) {
            String nodeId = aliases.get(nameOrAlias.toLowerCase());
            if (nodeId != null) {
                StoredNode node = nodes.get(nodeId);
                if (node != null && node.tenantId.equals(tenantId)) {
                    if (subgraphId == null || node.subgraphId.equals(subgraphId)) {
                        return node;
                    }
                }
            }
        }
        return nodes.values().stream()
            .filter(n -> n.tenantId.equals(tenantId))
            .filter(n -> n.name.equalsIgnoreCase(nameOrAlias))
            .filter(n -> subgraphId == null || n.subgraphId.equals(subgraphId))
            .findFirst()
            .map(n -> (MindMapNode) n)
            .orElse(null);
    }

    // --- Edge operations (Batch 3) ---

    @Override
    public String addEdge(EdgeInput input, String tenantId) {
        String  id           = ids.next();
        Instant now          = clock.instant();
        String  resolvedType = canonicalEdgeTypes.getOrDefault(input.edgeType(), input.edgeType());
        ValidationTier tier = edgeTypeDefinitions.containsKey(resolvedType)
                              ? ValidationTier.REGISTERED : ValidationTier.UNVALIDATED;
        Confidence confidence = input.confidence() != null
                                ? input.confidence()
                                : MindMapConfidenceDefaults.forOrigin(ConfidenceOrigin.STATED, now);

        StoredEdge edge = new StoredEdge(id, input.sourceNodeId(), input.targetNodeId(),
                                         resolvedType, tier, confidence,
                                         input.provenance(), now, now,
                                         input.validFrom(), input.validUntil(),
                                         input.pleasure(), input.arousal(), input.dominance(),
                                         new java.util.TreeMap<>(input.properties()), tenantId);
        edges.put(id, edge);
        return id;}

    @Override
    public MindMapEdge getEdge(String edgeId, String tenantId) {
        StoredEdge edge = edges.get(edgeId);
        if (edge == null || !edge.tenantId.equals(tenantId)) return null;
        return edge;
    }

    @Override
    public void removeEdge(String edgeId, String tenantId) {
        StoredEdge edge = edges.get(edgeId);
        if (edge != null && edge.tenantId.equals(tenantId)) {
            edges.remove(edgeId);
        }
    }

    // --- Traversal (Batch 3) ---

    private boolean isNodeVisible(String nodeId, String tenantId, PrincipalId callerPrincipal) {
        if (callerPrincipal == null) return true;
        StoredNode node = nodes.get(nodeId);
        if (node == null || !node.tenantId.equals(tenantId)) return false;
        return PrincipalVisibility.isVisible(callerPrincipal.value(), node.principalId != null ? node.principalId.value() : null, node.sharedWith);
    }

    @Override
    public List<MindMapEdge> neighbors(String nodeId, String tenantId, PrincipalId callerPrincipal) {
        return edges.values().stream()
            .filter(e -> e.tenantId.equals(tenantId))
            .filter(e -> e.sourceNodeId.equals(nodeId) || e.targetNodeId.equals(nodeId))
            .filter(e -> isNodeVisible(e.sourceNodeId, tenantId, callerPrincipal) && isNodeVisible(e.targetNodeId, tenantId, callerPrincipal))
            .map(e -> (MindMapEdge) e)
            .toList();
    }

    @Override
    public List<MindMapEdge> neighbors(String nodeId, String edgeType, String tenantId, PrincipalId callerPrincipal) {
        String resolved = canonicalEdgeTypes.getOrDefault(edgeType, edgeType);
        return edges.values().stream()
            .filter(e -> e.tenantId.equals(tenantId))
            .filter(e -> e.sourceNodeId.equals(nodeId) || e.targetNodeId.equals(nodeId))
            .filter(e -> e.edgeType.equals(resolved))
            .filter(e -> isNodeVisible(e.sourceNodeId, tenantId, callerPrincipal) && isNodeVisible(e.targetNodeId, tenantId, callerPrincipal))
            .map(e -> (MindMapEdge) e)
            .toList();
    }

    @Override
    public List<MindMapEdge> bridgeEdges(String subgraphId, String tenantId, PrincipalId callerPrincipal) {
        Set<String> nodesInSg = new HashSet<>();
        nodes.values().stream()
            .filter(n -> n.tenantId.equals(tenantId) && n.subgraphId.equals(subgraphId))
            .forEach(n -> nodesInSg.add(n.id));

        return edges.values().stream()
            .filter(e -> e.tenantId.equals(tenantId))
            .filter(e -> {
                boolean srcIn = nodesInSg.contains(e.sourceNodeId);
                boolean tgtIn = nodesInSg.contains(e.targetNodeId);
                return (srcIn && !tgtIn) || (!srcIn && tgtIn);
            })
            .filter(e -> isNodeVisible(e.sourceNodeId, tenantId, callerPrincipal) && isNodeVisible(e.targetNodeId, tenantId, callerPrincipal))
            .map(e -> (MindMapEdge) e)
            .toList();
    }

    @Override
    public List<MindMapNode> search(MindMapQuery query) {
        Set<String> connectedByEdgeType = null;
        if (query.edgeType() != null) {
            String resolved = canonicalEdgeTypes.getOrDefault(query.edgeType().toLowerCase(), query.edgeType());
            connectedByEdgeType = new HashSet<>();
            for (StoredEdge e : edges.values()) {
                if (e.tenantId.equals(query.tenantId()) && e.edgeType.equals(resolved)) {
                    connectedByEdgeType.add(e.sourceNodeId);
                    connectedByEdgeType.add(e.targetNodeId);
                }
            }
        }
        Set<String> edgeTypeNodes = connectedByEdgeType;

        return nodes.values().stream()
                    .filter(n -> n.tenantId.equals(query.tenantId()))
                    .filter(n -> !n.isSuperseded() || query.includeSuperseded())
                    .filter(n -> query.subgraphId() == null || n.subgraphId.equals(query.subgraphId()))
                    .filter(n -> query.type() == null || n.subgraphType().equals(query.type()))
                    .filter(n -> query.text() == null || matchesText(n, query.text()))
                    .filter(n -> query.traits() == null || n.traits.containsAll(query.traits()))
                    .filter(n -> query.minConfidence() == null || n.confidence.value() >= query.minConfidence())
                    .filter(n -> query.confidenceOrigin() == null || n.confidence.origin() == query.confidenceOrigin())
                    .filter(n -> edgeTypeNodes == null || edgeTypeNodes.contains(n.id))
                    .filter(n -> query.validAfter() == null || (n.validFrom != null && n.validFrom.isAfter(query.validAfter())))
                    .filter(n -> query.validBefore() == null || (n.validFrom != null && n.validFrom.isBefore(query.validBefore())))
                    .filter(n -> query.updatedAfter() == null || (n.updatedAt != null && n.updatedAt.isAfter(query.updatedAfter())))
                    .filter(n -> query.callerPrincipal() == null || PrincipalVisibility.isVisible(query.callerPrincipal().value(), n.principalId != null ? n.principalId.value() : null, n.sharedWith))
                    .filter(n -> query.propertyFilters() == null || query.propertyFilters().entrySet().stream().allMatch(e -> e.getValue().equals(n.properties.get(e.getKey()))))
                    .filter(n -> query.propertyInFilters() == null || query.propertyInFilters().entrySet().stream().allMatch(e -> {
                        String v = n.properties.get(e.getKey());
                        return v != null && e.getValue().contains(v);
                    }))
                    .filter(n -> query.requiredProperties() == null || query.requiredProperties().stream().allMatch(k -> n.properties.containsKey(k)))
                    .limit(query.limit())
                    .map(n -> (MindMapNode) n)
                    .toList();
    }

    private boolean matchesText(StoredNode node, String text) {
        String lower = text.toLowerCase();
        if (node.name.toLowerCase().contains(lower)) return true;
        return node.properties.values().stream()
            .anyMatch(v -> v.toLowerCase().contains(lower));
    }

    // --- Merge (Batch 4) ---

    @Override
    public MergeResult mergeNodes(String keepNodeId, String removeNodeId, String tenantId) {
        StoredNode keep = nodes.get(keepNodeId);
        StoredNode remove = nodes.get(removeNodeId);
        if (keep == null || !keep.tenantId.equals(tenantId))
            throw new IllegalArgumentException("Keep node not found: " + keepNodeId);
        if (remove == null || !remove.tenantId.equals(tenantId))
            throw new IllegalArgumentException("Remove node not found: " + removeNodeId);

        int aliasesMerged = 0;
        Map<String, String> aliases = aliasesByTenant.get(tenantId);
        if (aliases != null) {
            List<String> toRepoint = new ArrayList<>();
            for (Map.Entry<String, String> entry : aliases.entrySet()) {
                if (entry.getValue().equals(removeNodeId)) {
                    toRepoint.add(entry.getKey());
                }
            }
            for (String alias : toRepoint) {
                aliases.put(alias, keepNodeId);
                aliasesMerged++;
            }
        }

        keep.refs.addAll(remove.refs);

        Set<String> mergedTraits = new HashSet<>(remove.traits);
        mergedTraits.removeAll(keep.traits);
        keep.traits.addAll(remove.traits);

        List<MergeConflict> propertyConflicts = new ArrayList<>();
        for (Map.Entry<String, String> entry : remove.properties.entrySet()) {
            String key = entry.getKey();
            if (keep.properties.containsKey(key)) {
                String keptVal = keep.properties.get(key);
                String discardedVal = entry.getValue();
                if (!keptVal.equals(discardedVal)) {
                    if (remove.updatedAt.isAfter(keep.updatedAt)) {
                        keep.properties.put(key, discardedVal);
                        propertyConflicts.add(new MergeConflict(key, discardedVal, keptVal));
                    } else {
                        propertyConflicts.add(new MergeConflict(key, keptVal, discardedVal));
                    }
                }
            } else {
                keep.properties.put(key, entry.getValue());
            }
        }

        int edgesRepointed = 0;
        int duplicateEdgesRemoved = 0;

        for (StoredEdge e : new ArrayList<>(edges.values())) {
            if (!e.tenantId.equals(tenantId)) continue;
            if (!e.sourceNodeId.equals(removeNodeId) && !e.targetNodeId.equals(removeNodeId)) continue;

            String newSrc = e.sourceNodeId.equals(removeNodeId) ? keepNodeId : e.sourceNodeId;
            String newTgt = e.targetNodeId.equals(removeNodeId) ? keepNodeId : e.targetNodeId;
            e.sourceNodeId = newSrc;
            e.targetNodeId = newTgt;
            edgesRepointed++;
        }

        edges.values().removeIf(e ->
            e.tenantId.equals(tenantId)
            && e.sourceNodeId.equals(keepNodeId)
            && e.targetNodeId.equals(keepNodeId));

        Map<String, StoredEdge> edgeSignatures = new HashMap<>();
        for (StoredEdge e : new ArrayList<>(edges.values())) {
            if (!e.tenantId.equals(tenantId)) continue;
            if (!e.sourceNodeId.equals(keepNodeId) && !e.targetNodeId.equals(keepNodeId)) continue;

            String sig = e.sourceNodeId + "|" + e.targetNodeId + "|" + e.edgeType;
            StoredEdge existing = edgeSignatures.get(sig);
            if (existing != null) {
                if (e.updatedAt.isAfter(existing.updatedAt) || e.updatedAt.equals(existing.updatedAt)) {
                    edges.remove(existing.id);
                    edgeSignatures.put(sig, e);
                } else {
                    edges.remove(e.id);
                }
                duplicateEdgesRemoved++;
            } else {
                edgeSignatures.put(sig, e);
            }
        }

        nodes.remove(removeNodeId);
        keep.updatedAt = clock.instant();

        return new MergeResult(keepNodeId, edgesRepointed, aliasesMerged,
            duplicateEdgesRemoved, mergedTraits, propertyConflicts);
    }

    // --- Supersession (Batch 4) ---

    @Override
    public void supersede(String targetId, String supersedingId, String reason, String tenantId) {
        StoredNode node = nodes.get(targetId);
        if (node == null || !node.tenantId.equals(tenantId))
            throw new IllegalArgumentException("Node not found: " + targetId);
        node.supersededAt = clock.instant();
        node.supersedingId = supersedingId;
        node.supersessionReason = reason;
        node.reinstatedAt = null;
    }

    @Override
    public void reinstate(String targetId, String tenantId) {
        StoredNode node = nodes.get(targetId);
        if (node == null || !node.tenantId.equals(tenantId))
            throw new IllegalArgumentException("Node not found: " + targetId);
        node.reinstatedAt = clock.instant();
    }

    @Override
    public SupersessionStatus getSupersessionStatus(String targetId, String tenantId) {
        StoredNode node = nodes.get(targetId);
        if (node == null || !node.tenantId.equals(tenantId))
            throw new IllegalArgumentException("Node not found: " + targetId);
        if (node.supersededAt == null) return SupersessionStatus.NOT_SUPERSEDED;
        return new SupersessionStatus(targetId, node.reinstatedAt == null,
            node.supersededAt, node.supersedingId, node.supersessionReason,
            node.reinstatedAt);
    }

    // --- Erasure (Batch 4) ---

    @Override
    public int eraseNode(String nodeId, String tenantId) {
        StoredNode node = nodes.get(nodeId);
        if (node == null || !node.tenantId.equals(tenantId)) return 0;

        int count = 1;
        nodes.remove(nodeId);

        List<String> edgesToRemove = edges.values().stream()
            .filter(e -> e.tenantId.equals(tenantId))
            .filter(e -> e.sourceNodeId.equals(nodeId) || e.targetNodeId.equals(nodeId))
            .map(e -> e.id)
            .toList();
        edgesToRemove.forEach(edges::remove);
        count += edgesToRemove.size();

        Map<String, String> aliases = aliasesByTenant.get(tenantId);
        if (aliases != null) {
            List<String> aliasesToRemove = aliases.entrySet().stream()
                .filter(e -> e.getValue().equals(nodeId))
                .map(Map.Entry::getKey)
                .toList();
            aliasesToRemove.forEach(aliases::remove);
            count += aliasesToRemove.size();
        }

        return count;
    }

    @Override
    public int eraseSubgraph(String subgraphId, String tenantId) {
        MindMapSubgraph sg = subgraphs.get(subgraphId);
        if (sg == null || !sg.tenantId().equals(tenantId)) return 0;

        List<String> nodeIds = nodes.values().stream()
            .filter(n -> n.tenantId.equals(tenantId) && n.subgraphId.equals(subgraphId))
            .map(n -> n.id)
            .toList();

        int count = 0;
        for (String nodeId : nodeIds) {
            count += eraseNode(nodeId, tenantId);
        }
        subgraphs.remove(subgraphId);
        count++;
        return count;
    }

    @Override
    public int eraseEntity(String entityName, String tenantId) {
        List<String> nodeIds = nodes.values().stream()
            .filter(n -> n.tenantId.equals(tenantId))
            .filter(n -> n.name.equalsIgnoreCase(entityName) || hasAlias(n.id, entityName, tenantId))
            .map(n -> n.id)
            .toList();

        int count = 0;
        for (String nodeId : nodeIds) {
            count += eraseNode(nodeId, tenantId);
        }
        return count;
    }

    @Override
    public int eraseEntityAcrossTenants(String entityName, Set<String> tenantIds) {
        int count = 0;
        for (String tid : tenantIds) {
            count += eraseEntity(entityName, tid);
        }
        return count;
    }

    private boolean hasAlias(String nodeId, String name, String tenantId) {
        Map<String, String> aliases = aliasesByTenant.get(tenantId);
        if (aliases == null) return false;
        String mapped = aliases.get(name.toLowerCase());
        return nodeId.equals(mapped);
    }

    @Override
    public Set<MindMapCapability> capabilities() {
        return EnumSet.allOf(MindMapCapability.class);
    }

    // --- Save point ---

    @Override
    public Class<io.casehub.neocortex.mindmap.MindMapStoreSnapshot> snapshotType() {
        return io.casehub.neocortex.mindmap.MindMapStoreSnapshot.class;
    }

    /** The tenant's subgraphs, nodes (superseded ones too), edges and aliases, and the store's edge types. */
    @Override
    public synchronized io.casehub.neocortex.mindmap.MindMapStoreSnapshot snapshot(String tenantId) {
        java.util.Objects.requireNonNull(tenantId, "tenantId");
        var sgs = new ArrayList<io.casehub.neocortex.mindmap.MindMapStoreSnapshot.Subgraph>();
        for (var sg : subgraphs.values()) {
            if (sg.tenantId().equals(tenantId)) {
                sgs.add(new io.casehub.neocortex.mindmap.MindMapStoreSnapshot.Subgraph(
                        sg.id(), sg.name(), sg.type(), sg.rootNodeId(), sg.createdAt()));
            }
        }
        var ns = new ArrayList<io.casehub.neocortex.mindmap.MindMapStoreSnapshot.Node>();
        for (var n : nodes.values()) {
            if (!n.tenantId.equals(tenantId)) {continue;}
            var refs = new ArrayList<>(n.refs);
            refs.sort(REF_ORDER);
            ns.add(new io.casehub.neocortex.mindmap.MindMapStoreSnapshot.Node(
                    n.id, n.name, n.subgraphId, n.subgraphType, n.confidence, n.provenance, n.createdAt, n.updatedAt,
                    n.validFrom, n.validUntil, List.copyOf(new java.util.TreeSet<>(n.traits)), refs,
                    n.pleasure, n.arousal, n.dominance, n.properties,
                    n.principalId != null ? n.principalId.value() : null,
                    List.copyOf(new java.util.TreeSet<>(n.sharedWith)),
                    n.supersededAt, n.supersedingId, n.supersessionReason, n.reinstatedAt));
        }
        var es = new ArrayList<io.casehub.neocortex.mindmap.MindMapStoreSnapshot.Edge>();
        for (var e : edges.values()) {
            if (!e.tenantId.equals(tenantId)) {continue;}
            es.add(new io.casehub.neocortex.mindmap.MindMapStoreSnapshot.Edge(
                    e.id, e.sourceNodeId, e.targetNodeId, e.edgeType, e.tier, e.confidence, e.provenance,
                    e.createdAt, e.updatedAt, e.validFrom, e.validUntil, e.pleasure, e.arousal, e.dominance,
                    e.properties));
        }
        var types = new ArrayList<io.casehub.neocortex.mindmap.MindMapStoreSnapshot.EdgeType>();
        for (var def : edgeTypeDefinitions.values()) {
            types.add(new io.casehub.neocortex.mindmap.MindMapStoreSnapshot.EdgeType(
                    def.canonical(), List.copyOf(new java.util.TreeSet<>(def.aliases())), def.defaultDecayHalfLifeDays()));
        }
        var aliases = aliasesByTenant.getOrDefault(tenantId, Map.of());
        return new io.casehub.neocortex.mindmap.MindMapStoreSnapshot(
                tenantId, io.casehub.neocortex.cognitive.world.IdSource.positionOf(ids), sgs, ns, es, aliases, types);
    }

    /**
     * Replaces the tenant's subgraphs, nodes, edges and aliases with the snapshot's, registers the
     * snapshot's edge types (keeping types already registered) and moves the id sequence to the
     * snapshot's position. Other tenants are untouched.
     *
     * @throws IllegalArgumentException if an id in the snapshot belongs to another tenant here,
     *                                  or its edge types conflict with the registered ones; the
     *                                  store is then left as it was
     */
    @Override
    public synchronized void restore(io.casehub.neocortex.mindmap.MindMapStoreSnapshot snapshot) {
        java.util.Objects.requireNonNull(snapshot, "snapshot");
        String tenantId = snapshot.tenantId();
        for (var n : snapshot.nodes()) {
            var existing = nodes.get(n.id());
            if (existing != null && !existing.tenantId.equals(tenantId)) {
                throw new IllegalArgumentException("node id " + n.id() + " belongs to tenant " + existing.tenantId);
            }
        }
        for (var e : snapshot.edges()) {
            var existing = edges.get(e.id());
            if (existing != null && !existing.tenantId.equals(tenantId)) {
                throw new IllegalArgumentException("edge id " + e.id() + " belongs to tenant " + existing.tenantId);
            }
        }
        for (var sg : snapshot.subgraphs()) {
            var existing = subgraphs.get(sg.id());
            if (existing != null && !existing.tenantId().equals(tenantId)) {
                throw new IllegalArgumentException("subgraph id " + sg.id() + " belongs to tenant " + existing.tenantId());
            }
        }
        var vocabulary = new ArrayList<EdgeTypeDefinition>();
        for (var t : snapshot.edgeTypes()) {
            vocabulary.add(new EdgeTypeDefinition(t.canonical(), new java.util.LinkedHashSet<>(t.aliases()),
                                                  t.defaultDecayHalfLifeDays()));
        }
        // Validated against a scratch copy of the registry so a conflict changes nothing here.
        var scratch = new InMemoryMindMapStore();
        scratch.canonicalEdgeTypes.putAll(canonicalEdgeTypes);
        scratch.edgeTypeDefinitions.putAll(edgeTypeDefinitions);
        scratch.registerVocabulary(new MindMapVocabulary(vocabulary));

        nodes.values().removeIf(n -> n.tenantId.equals(tenantId));
        edges.values().removeIf(e -> e.tenantId.equals(tenantId));
        subgraphs.values().removeIf(sg -> sg.tenantId().equals(tenantId));
        aliasesByTenant.remove(tenantId);
        canonicalEdgeTypes.putAll(scratch.canonicalEdgeTypes);
        edgeTypeDefinitions.putAll(scratch.edgeTypeDefinitions);
        for (var sg : snapshot.subgraphs()) {
            subgraphs.put(sg.id(), new MindMapSubgraph(sg.id(), sg.name(), sg.type(), sg.rootNodeId(), tenantId, sg.createdAt()));
        }
        for (var n : snapshot.nodes()) {
            nodes.put(n.id(), new StoredNode(n.id(), n.name(), n.subgraphId(), n.subgraphType(), n.confidence(),
                    n.provenance(), n.createdAt(), n.updatedAt(), n.validFrom(), n.validUntil(),
                    new java.util.TreeSet<>(n.traits()), new java.util.LinkedHashSet<>(n.refs()),
                    n.pleasure(), n.arousal(), n.dominance(), new java.util.TreeMap<>(n.properties()), tenantId,
                    n.principalId() != null ? PrincipalId.parse(n.principalId()) : null, Set.copyOf(n.sharedWith()),
                    n.supersededAt(), n.supersedingId(), n.supersessionReason(), n.reinstatedAt()));
        }
        for (var e : snapshot.edges()) {
            edges.put(e.id(), new StoredEdge(e.id(), e.sourceNodeId(), e.targetNodeId(), e.edgeType(), e.tier(),
                    e.confidence(), e.provenance(), e.createdAt(), e.updatedAt(), e.validFrom(), e.validUntil(),
                    e.pleasure(), e.arousal(), e.dominance(), new java.util.TreeMap<>(e.properties()), tenantId));
        }
        if (!snapshot.aliases().isEmpty()) {
            aliasesByTenant.put(tenantId, new ConcurrentSkipListMap<>(snapshot.aliases()));
        }
        var held = new ArrayList<String>();
        nodes.forEach((id, n) -> {if (!n.tenantId.equals(tenantId)) {held.add(id);}});
        edges.forEach((id, e) -> {if (!e.tenantId.equals(tenantId)) {held.add(id);}});
        subgraphs.forEach((id, sg) -> {if (!sg.tenantId().equals(tenantId)) {held.add(id);}});
        io.casehub.neocortex.cognitive.world.IdSource.seek(ids, snapshot.idPosition(), held);
    }

    private static final java.util.Comparator<NodeRef> REF_ORDER = java.util.Comparator
            .comparing((NodeRef r) -> String.valueOf(r.scheme()))
            .thenComparing(r -> String.valueOf(r.id()))
            .thenComparing(r -> String.valueOf(r.qualifier()));

    // --- Internal storage types ---

    static class StoredNode implements MindMapNode {
        final String id;
        String name;
        final String subgraphId;
        final String subgraphType;
        Confidence confidence;
        final String  provenance;
        final Instant createdAt;
        Instant updatedAt;
        Instant validFrom;
        Instant validUntil;
        final Set<String>  traits;
        final Set<NodeRef> refs;
        Double pleasure;
        Double arousal;
        Double dominance;
        final Map<String, String> properties;
        final String              tenantId;
        final PrincipalId         principalId;
        final Set<String>         sharedWith;
        Instant supersededAt;
        String  supersedingId;
        String  supersessionReason;
        Instant reinstatedAt;

        StoredNode(String id, String name, String subgraphId, String subgraphType,
                   Confidence confidence, String provenance,
                   Instant createdAt, Instant updatedAt,
                   Instant validFrom, Instant validUntil,
                   Set<String> traits, Set<NodeRef> refs,
                   Double pleasure, Double arousal, Double dominance,
                   Map<String, String> properties, String tenantId,
                   PrincipalId principalId, Set<String> sharedWith,
                   Instant supersededAt, String supersedingId,
                   String supersessionReason, Instant reinstatedAt) {
            this.id                 = id;
            this.name               = name;
            this.subgraphId         = subgraphId;
            this.subgraphType       = subgraphType;
            this.confidence         = confidence;
            this.provenance         = provenance;
            this.createdAt          = createdAt;
            this.updatedAt          = updatedAt;
            this.validFrom          = validFrom;
            this.validUntil         = validUntil;
            this.traits             = traits;
            this.refs               = refs;
            this.pleasure           = pleasure;
            this.arousal            = arousal;
            this.dominance          = dominance;
            this.properties         = properties;
            this.tenantId           = tenantId;
            this.principalId        = principalId;
            this.sharedWith         = sharedWith != null ? Set.copyOf(sharedWith) : Set.of();
            this.supersededAt       = supersededAt;
            this.supersedingId      = supersedingId;
            this.supersessionReason = supersessionReason;
            this.reinstatedAt       = reinstatedAt;
        }

        boolean isSuperseded() {
            return supersededAt != null && reinstatedAt == null;
        }

        @Override
        public String id()             {return id;}

        @Override
        public String name()           {return name;}

        @Override
        public String subgraphId()     {return subgraphId;}

        @Override
        public String subgraphType()   {return subgraphType;}

        @Override
        public Confidence confidence() {return confidence;}

        @Override
        public String provenance()     {return provenance;}

        @Override
        public Instant createdAt()     {return createdAt;}

        @Override
        public Instant updatedAt()     {return updatedAt;}

        @Override
        public Instant validFrom()     {return validFrom;}

        @Override
        public Instant validUntil()    {return validUntil;}

        @Override
        public Set<String> traits()    {return java.util.Collections.unmodifiableSet(new java.util.TreeSet<>(traits));}

        @Override
        public Set<NodeRef> refs()     {return Set.copyOf(refs);}

        @Override
        public Double pleasure()       {return pleasure;}

        @Override
        public Double arousal()        {return arousal;}

        @Override
        public Double dominance()      {return dominance;}

        @Override
        public Optional<String> property(String key) {
            return Optional.ofNullable(properties.get(key));
        }

        @Override
        public Map<String, String> properties() {
            return java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(properties));
        }

        @Override
        public PrincipalId principalId() {return principalId;}

        @Override
        public Set<String> sharedWith() {return sharedWith;}
    }

    static class StoredEdge implements MindMapEdge {
        final String id;
        String sourceNodeId;
        String targetNodeId;
        final String         edgeType;
        final ValidationTier tier;
        Confidence confidence;
        final String  provenance;
        final Instant createdAt;
        Instant updatedAt;
        final Instant             validFrom;
        final Instant             validUntil;
        final Double              pleasure;
        final Double              arousal;
        final Double              dominance;
        final Map<String, String> properties;
        final String              tenantId;

        StoredEdge(String id, String sourceNodeId, String targetNodeId,
                   String edgeType, ValidationTier tier,
                   Confidence confidence,
                   String provenance, Instant createdAt, Instant updatedAt,
                   Instant validFrom, Instant validUntil,
                   Double pleasure, Double arousal, Double dominance,
                   Map<String, String> properties, String tenantId) {
            this.id           = id;
            this.sourceNodeId = sourceNodeId;
            this.targetNodeId = targetNodeId;
            this.edgeType     = edgeType;
            this.tier         = tier;
            this.confidence   = confidence;
            this.provenance   = provenance;
            this.createdAt    = createdAt;
            this.updatedAt    = updatedAt;
            this.validFrom    = validFrom;
            this.validUntil   = validUntil;
            this.pleasure     = pleasure;
            this.arousal      = arousal;
            this.dominance    = dominance;
            this.properties   = properties;
            this.tenantId     = tenantId;
        }

        @Override
        public String id()             {return id;}

        @Override
        public String sourceNodeId()   {return sourceNodeId;}

        @Override
        public String targetNodeId()   {return targetNodeId;}

        @Override
        public String edgeType()       {return edgeType;}

        @Override
        public ValidationTier tier()   {return tier;}

        @Override
        public Confidence confidence() {return confidence;}

        @Override
        public String provenance()     {return provenance;}

        @Override
        public Instant createdAt()     {return createdAt;}

        @Override
        public Instant updatedAt()     {return updatedAt;}

        @Override
        public Instant validFrom()     {return validFrom;}

        @Override
        public Instant validUntil()    {return validUntil;}

        @Override
        public Double pleasure()       {return pleasure;}

        @Override
        public Double arousal()        {return arousal;}

        @Override
        public Double dominance()      {return dominance;}

        @Override
        public Optional<String> property(String key) {
            return Optional.ofNullable(properties.get(key));
        }

        @Override
        public Map<String, String> properties() {
            return java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(properties));
        }
    }
}
