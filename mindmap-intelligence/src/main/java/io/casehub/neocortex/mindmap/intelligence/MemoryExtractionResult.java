package io.casehub.neocortex.mindmap.intelligence;

import java.util.List;

public record MemoryExtractionResult(List<ExtractedMemory> memories) {

    public MemoryExtractionResult {
        if (memories == null) memories = List.of();
    }
}
