package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.casehub.neocortex.caps.CapsEngineSnapshot;
import io.casehub.neocortex.memory.MemoryStoreSnapshot;
import io.casehub.neocortex.mindmap.MindMapStoreSnapshot;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

public final class ConnectomeSerializer {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(SerializationFeature.INDENT_OUTPUT);

    private ConnectomeSerializer() {}

    public static String serialize(MindMapStoreSnapshot mindmap,
                                   MemoryStoreSnapshot memory,
                                   CapsEngineSnapshot caps,
                                   String instanceName) {
        try {
            ObjectNode root = MAPPER.createObjectNode();
            root.put("format", "connectome/v1");
            root.put("instance", instanceName);
            root.put("tick", 0);
            root.put("created_at", Instant.now().toString());

            root.set("mindmap", MAPPER.valueToTree(mindmap));
            root.set("memory", MAPPER.valueToTree(memory));
            if (caps != null) {
                root.set("caps", MAPPER.valueToTree(caps));
            }

            String json = MAPPER.writeValueAsString(root);

            String sha = sha256(json);
            ObjectNode withSha = (ObjectNode) MAPPER.readTree(json);
            withSha.put("sha", sha);
            withSha.put("inception_sha", sha);

            return MAPPER.writeValueAsString(withSha);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize connectome", e);
        }
    }

    public static void write(OutputStream out,
                              MindMapStoreSnapshot mindmap,
                              MemoryStoreSnapshot memory,
                              CapsEngineSnapshot caps,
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
