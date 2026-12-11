package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.casehub.neocortex.caps.CapsEngineSnapshot;
import io.casehub.neocortex.memory.MemoryStoreSnapshot;
import io.casehub.neocortex.mindmap.MindMapStoreSnapshot;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

final class ConnectomeSerializer {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .enable(SerializationFeature.INDENT_OUTPUT);

    private ConnectomeSerializer() {}

    static String serialize(MindMapStoreSnapshot mindmap,
                            MemoryStoreSnapshot memory,
                            @Nullable CapsEngineSnapshot caps,
                            String instanceName) {
        return serialize(mindmap, memory, caps, instanceName, Instant.now());
    }

    static String serialize(MindMapStoreSnapshot mindmap,
                            MemoryStoreSnapshot memory,
                            @Nullable CapsEngineSnapshot caps,
                            String instanceName,
                            Instant createdAt) {
        try {
            ObjectNode root = MAPPER.createObjectNode();
            root.put("format", "connectome/v1");
            root.put("instance", instanceName);
            root.put("tick", 0);

            root.set("mindmap", MAPPER.valueToTree(mindmap));
            root.set("memory", MAPPER.valueToTree(memory));
            if (caps != null) {
                root.set("caps", MAPPER.valueToTree(caps));
            }

            String contentJson = MAPPER.writeValueAsString(root);
            String sha = sha256(contentJson);

            ObjectNode withMeta = (ObjectNode) MAPPER.readTree(contentJson);
            withMeta.put("created_at", createdAt.toString());
            withMeta.put("sha", sha);
            withMeta.put("inception_sha", sha);

            return MAPPER.writeValueAsString(withMeta);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize connectome", e);
        }
    }

    static void write(OutputStream out,
                      MindMapStoreSnapshot mindmap,
                      MemoryStoreSnapshot memory,
                      @Nullable CapsEngineSnapshot caps,
                      String instanceName) throws IOException {
        String json = serialize(mindmap, memory, caps, instanceName);
        out.write(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}
