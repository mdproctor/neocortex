package io.casehub.neocortex.generation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class PassageLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule());

    private PassageLoader() {}

    public static List<Passage> load(Path path) throws IOException {
        try (var is = Files.newInputStream(path)) {
            return load(is);
        }
    }

    public static List<Passage> load(InputStream is) throws IOException {
        return MAPPER.readValue(is, new TypeReference<>() {});
    }
}
