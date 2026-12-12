package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PassageLoaderTest {

    @Test
    void loadsPassagesFromJson() throws IOException {
        String json = """
                [
                  {"text": "Darwin was born in 1809."},
                  {"text": "He sailed on the Beagle.", "source": "ch1", "category": "biography"}
                ]
                """;
        var passages = PassageLoader.load(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));

        assertThat(passages).hasSize(2);
        assertThat(passages.get(0).text()).isEqualTo("Darwin was born in 1809.");
        assertThat(passages.get(0).source()).isNull();
        assertThat(passages.get(1).source()).isEqualTo("ch1");
        assertThat(passages.get(1).category()).isEqualTo("biography");
    }

    @Test
    void loadsFromClasspathResource() throws IOException {
        var passages = PassageLoader.load(
                getClass().getResourceAsStream("/darwin-passages.json"));

        assertThat(passages).hasSize(10);
        assertThat(passages.get(0).text()).startsWith("Charles Robert Darwin");
    }

    @Test
    void malformedJsonThrowsIOException() {
        String bad = "not json";
        assertThatThrownBy(() -> PassageLoader.load(
                new ByteArrayInputStream(bad.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(Exception.class);
    }

    @Test
    void emptyArrayProducesEmptyList() throws IOException {
        var passages = PassageLoader.load(
                new ByteArrayInputStream("[]".getBytes(StandardCharsets.UTF_8)));
        assertThat(passages).isEmpty();
    }
}
