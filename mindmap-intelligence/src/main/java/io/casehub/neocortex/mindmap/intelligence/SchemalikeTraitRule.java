package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.TraitRule;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class SchemalikeTraitRule implements TraitRule {

    @Override
    public String traitName() { return "Schemalike"; }

    @Override
    public boolean matches(MindMapNode node, List<MindMapEdge> edges) {
        return SubgraphTypes.COGNITIVE_SCHEMA.equals(node.subgraphType())
               && node.property("schema-type").isPresent();
    }
}
