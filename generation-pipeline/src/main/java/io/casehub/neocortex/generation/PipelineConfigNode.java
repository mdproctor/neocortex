package io.casehub.neocortex.generation;

import java.util.Map;

public interface PipelineConfigNode {
    Map<String, Object> toMap();
}
