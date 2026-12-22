package io.casehub.neocortex.mindmap.intelligence;

import java.util.List;
import java.util.Map;

public record ExtractedMemory(
        String text,
        String domain,
        String eventType,
        String subject,
        String period,
        List<String> relatedEntities,
        String developmentalPeriod,
        List<String> situationTypes,
        Double salience,
        Map<String, String> extra
) {
    public ExtractedMemory {
        if (relatedEntities == null) relatedEntities = List.of();
        if (situationTypes == null) situationTypes = List.of();
        if (extra == null) extra = Map.of();
    }
}
