package io.casehub.neocortex.mindmap.intelligence;

import java.util.List;
import java.util.Optional;

public interface Schemalike {
    Optional<String> schemaType();
    Optional<String> sourceTemplate();
    List<String> relatedSchemaIds();
}
