package io.casehub.neocortex.cognition.psyche.scoring;

import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.mindmap.intelligence.scoring.ComparisonMatrix;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class ConnectomeComparisonTest {

    @Test
    void comparisonMatrixStructure() {
        var matrix = new ComparisonMatrix(
                java.util.List.of("Alice", "Bob"),
                java.util.List.of("affect", "occ_emotions"),
                java.util.Map.of(),
                java.util.List.of(),
                java.util.List.of("occ_emotions"),
                java.util.Map.of()
        );
        assertEquals(2, matrix.subjects().size());
        assertEquals(2, matrix.dimensions().size());
        assertTrue(matrix.noneColumns().isEmpty());
        assertEquals(1, matrix.thinColumns().size());
    }

    @Test
    @EnabledIfSystemProperty(named = "biographies.dir", matches = ".+")
    void compareAllSubjects() throws Exception {
        var bioDir = Path.of(System.getProperty("biographies.dir"));
        var engramPaths = new java.util.ArrayList<Path>();
        try (Stream<Path> dirs = Files.list(bioDir)) {
            dirs.filter(Files::isDirectory)
                    .map(d -> d.resolve("engram.json"))
                    .filter(Files::exists)
                    .sorted()
                    .forEach(engramPaths::add);
        }

        assertFalse(engramPaths.isEmpty(), "No engrams found in " + bioDir);

        var registry = new CognitiveDefaultsRegistry();
        var matrix = ConnectomeComparison.compare(engramPaths, registry);

        assertFalse(matrix.subjects().isEmpty(), "No subjects succeeded inception");
        assertEquals(15, matrix.dimensions().size());

        System.out.println("Scored " + matrix.subjects().size() + " of " + engramPaths.size() + " subjects");
        System.out.println();

        ConnectomeComparison.printMatrix(matrix);

        System.out.println("\n=== Per-Subject Summary ===");
        for (String subj : matrix.subjects()) {
            var summary = matrix.perSubjectSummary().get(subj);
            System.out.printf("%-20s RICH: %2d  ADQ: %2d  THIN: %2d  NONE: %2d%n",
                    subj, summary.rich(), summary.adequate(), summary.thin(), summary.none());
        }
    }
}
