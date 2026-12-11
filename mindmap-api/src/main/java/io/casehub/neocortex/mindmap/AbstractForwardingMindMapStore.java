package io.casehub.neocortex.mindmap;

import io.casehub.platform.api.identity.PrincipalId;

import java.util.List;
import java.util.Objects;
import java.util.Set;

public abstract class AbstractForwardingMindMapStore implements MindMapStore {

    private final MindMapStore delegate;

    protected AbstractForwardingMindMapStore(MindMapStore delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    protected MindMapStore delegate() {
        return delegate;
    }

    @Override public void registerVocabulary(MindMapVocabulary vocabulary) { delegate.registerVocabulary(vocabulary); }

    @Override
    public List<EdgeTypeDefinition> registeredEdgeTypes()                  {return delegate.registeredEdgeTypes();}

    @Override public String addNode(NodeInput input, String tenantId) { return delegate.addNode(input, tenantId); }
    @Override public MindMapNode getNode(String nodeId, String tenantId) { return delegate.getNode(nodeId, tenantId); }
    @Override public void updateNode(String nodeId, NodeUpdate update, String tenantId) { delegate.updateNode(nodeId, update, tenantId); }
    @Override public String addEdge(EdgeInput input, String tenantId) { return delegate.addEdge(input, tenantId); }

    @Override
    public List<String> addNodes(List<NodeInput> inputs, String tenantId) {return delegate.addNodes(inputs, tenantId);}

    @Override
    public List<String> addEdges(List<EdgeInput> inputs, String tenantId) {return delegate.addEdges(inputs, tenantId);}

    @Override public MindMapEdge getEdge(String edgeId, String tenantId) { return delegate.getEdge(edgeId, tenantId); }
    @Override public void removeEdge(String edgeId, String tenantId) { delegate.removeEdge(edgeId, tenantId); }
    @Override public void addAlias(String nodeId, String alias, String tenantId) { delegate.addAlias(nodeId, alias, tenantId); }
    @Override public void removeAlias(String nodeId, String alias, String tenantId) { delegate.removeAlias(nodeId, alias, tenantId); }
    @Override public Set<String> getAliases(String nodeId, String tenantId) { return delegate.getAliases(nodeId, tenantId); }
    @Override public MindMapNode resolveNode(String nameOrAlias, String subgraphId, String tenantId) { return delegate.resolveNode(nameOrAlias, subgraphId, tenantId); }
    @Override public MergeResult mergeNodes(String keepNodeId, String removeNodeId, String tenantId) { return delegate.mergeNodes(keepNodeId, removeNodeId, tenantId); }
    @Override public String createSubgraph(SubgraphInput input, String tenantId) { return delegate.createSubgraph(input, tenantId); }
    @Override public MindMapSubgraph getSubgraph(String subgraphId, String tenantId) { return delegate.getSubgraph(subgraphId, tenantId); }
    @Override public void updateSubgraph(String subgraphId, String rootNodeId, String tenantId) { delegate.updateSubgraph(subgraphId, rootNodeId, tenantId); }
    @Override public List<MindMapSubgraph> listSubgraphs(String tenantId) { return delegate.listSubgraphs(tenantId); }
    @Override public List<MindMapNode> nodesIn(String subgraphId, String tenantId) { return delegate.nodesIn(subgraphId, tenantId); }
    @Override public List<MindMapEdge> bridgeEdges(String subgraphId, String tenantId, PrincipalId callerPrincipal) { return delegate.bridgeEdges(subgraphId, tenantId, callerPrincipal); }
    @Override public List<MindMapEdge> neighbors(String nodeId, String tenantId, PrincipalId callerPrincipal) { return delegate.neighbors(nodeId, tenantId, callerPrincipal); }
    @Override public List<MindMapEdge> neighbors(String nodeId, String edgeType, String tenantId, PrincipalId callerPrincipal) { return delegate.neighbors(nodeId, edgeType, tenantId, callerPrincipal); }
    @Override public List<MindMapNode> search(MindMapQuery query) { return delegate.search(query); }
    @Override public void supersede(String targetId, String supersedingId, String reason, String tenantId) { delegate.supersede(targetId, supersedingId, reason, tenantId); }
    @Override public void reinstate(String targetId, String tenantId) { delegate.reinstate(targetId, tenantId); }
    @Override public SupersessionStatus getSupersessionStatus(String targetId, String tenantId) { return delegate.getSupersessionStatus(targetId, tenantId); }
    @Override public int eraseNode(String nodeId, String tenantId) { return delegate.eraseNode(nodeId, tenantId); }
    @Override public int eraseSubgraph(String subgraphId, String tenantId) { return delegate.eraseSubgraph(subgraphId, tenantId); }
    @Override public int eraseEntity(String entityName, String tenantId) { return delegate.eraseEntity(entityName, tenantId); }
    @Override public int eraseEntityAcrossTenants(String entityName, Set<String> tenantIds) { return delegate.eraseEntityAcrossTenants(entityName, tenantIds); }
    @Override public Set<MindMapCapability> capabilities() { return delegate.capabilities(); }
}
