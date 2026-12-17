package io.casehub.neocortex.generation.bioml;

import java.util.ArrayList;
import java.util.List;

public class DeviationCatalog {

    public record Entry(String blockType, String fieldName, String value, int lineNumber, String subject) {}

    private final List<Entry> entries = new ArrayList<>();

    public void addAll(List<BiomlSchemaValidator.Deviation> deviations, String subject) {
        for (var d : deviations) {
            entries.add(new Entry(d.blockType(), d.fieldName(), d.value(), d.lineNumber(), subject));
        }
    }

    public List<Entry> entries() {
        return List.copyOf(entries);
    }

    public List<Entry> byField(String fieldName) {
        return entries.stream().filter(e -> e.fieldName().equals(fieldName)).toList();
    }

    public List<Entry> byBlockType(String blockType) {
        return entries.stream().filter(e -> e.blockType().equals(blockType)).toList();
    }

    public List<Entry> bySubject(String subject) {
        return entries.stream().filter(e -> e.subject().equals(subject)).toList();
    }
}
