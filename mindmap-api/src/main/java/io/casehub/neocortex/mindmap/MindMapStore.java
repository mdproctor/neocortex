package io.casehub.neocortex.mindmap;

import io.casehub.platform.api.identity.PrincipalId;

import java.util.List;
import java.util.Set;

public interface MindMapStore {

    void registerVocabulary(MindMapVocabulary vocabulary);

    default List<EdgeTypeDefinition> registeredEdgeTypes() {
        return List.of();
    }


    String addNode(NodeInput input, String tenantId);

    MindMapNode getNode(String nodeId, String tenantId);

    void updateNode(String nodeId, NodeUpdate update, String tenantId);

    String addEdge(EdgeInput input, String tenantId);

    default List<String> addNodes(List<NodeInput> inputs, String tenantId) {
        return inputs.stream().map(i -> addNode(i, tenantId)).toList();
    }

    default List<String> addEdges(List<EdgeInput> inputs, String tenantId) {
        return inputs.stream().map(i -> addEdge(i, tenantId)).toList();
    }


    MindMapEdge getEdge(String edgeId, String tenantId);

    void removeEdge(String edgeId, String tenantId);

    void addAlias(String nodeId, String alias, String tenantId);

    void removeAlias(String nodeId, String alias, String tenantId);

    default Set<String> getAliases(String nodeId, String tenantId) {
        return Set.of();
    }

    MindMapNode resolveNode(String nameOrAlias, String subgraphId, String tenantId);

    MergeResult mergeNodes(String keepNodeId, String removeNodeId, String tenantId);

    String createSubgraph(SubgraphInput input, String tenantId);

    MindMapSubgraph getSubgraph(String subgraphId, String tenantId);

    void updateSubgraph(String subgraphId, String rootNodeId, String tenantId);

    List<MindMapSubgraph> listSubgraphs(String tenantId);


    List<MindMapNode> nodesIn(String subgraphId, String tenantId);

    default List<MindMapNode> nodesWithoutEdges(String subgraphId, String tenantId) {
        return nodesIn(subgraphId, tenantId).stream()
                                            .filter(n -> neighbors(n.id(), tenantId).isEmpty())
                                            .toList();
    }


    List<MindMapEdge> bridgeEdges(String subgraphId, String tenantId, PrincipalId callerPrincipal);

    default List<MindMapEdge> bridgeEdges(String subgraphId, String tenantId) {
        return bridgeEdges(subgraphId, tenantId, null);
    }

    List<MindMapEdge> neighbors(String nodeId, String tenantId, PrincipalId callerPrincipal);

    default List<MindMapEdge> neighbors(String nodeId, String tenantId) {
        return neighbors(nodeId, tenantId, (PrincipalId) null);
    }

    List<MindMapEdge> neighbors(String nodeId, String edgeType, String tenantId, PrincipalId callerPrincipal);

    default List<MindMapEdge> neighbors(String nodeId, String edgeType, String tenantId) {
        return neighbors(nodeId, edgeType, tenantId, null);
    }

    List<MindMapNode> search(MindMapQuery query);

    void supersede(String targetId, String supersedingId, String reason, String tenantId);

    void reinstate(String targetId, String tenantId);

    SupersessionStatus getSupersessionStatus(String targetId, String tenantId);

    int eraseNode(String nodeId, String tenantId);

    int eraseSubgraph(String subgraphId, String tenantId);

    int eraseEntity(String entityName, String tenantId);

    int eraseEntityAcrossTenants(String entityName, Set<String> tenantIds);

    Set<MindMapCapability> capabilities();

    default void requireCapability(MindMapCapability capability) {
        if (!capabilities().contains(capability))
            throw new MindMapCapabilityException(capability);
    }
}
