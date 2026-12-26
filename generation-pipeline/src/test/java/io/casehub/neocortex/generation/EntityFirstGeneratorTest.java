package io.casehub.neocortex.generation;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class EntityFirstGeneratorTest {

    private static final String VALID_INVENTORY = """
            {"subject": "Darwin", "entities": [], "relationships": [], "omissions": []}
            """;

    @Test
    void sourcePassagesIncludedInUserPrompt() {
        var capturedRequest = new AtomicReference<ChatRequest>();
        ChatModel model = stubChatModel(request -> {
            capturedRequest.set(request);
            return VALID_INVENTORY;
        });

        var passages = List.of(
                new Passage("Emma Wedgwood was Darwin's first cousin and lifelong confidante."),
                new Passage("Syms Covington served as Darwin's servant and specimen collector on the Beagle.")
        );

        var generator = new EntityFirstGenerator(model);
        generator.generateInventory("Charles Darwin", passages);

        assertNotNull(capturedRequest.get());
        var userMsg = capturedRequest.get().messages().stream()
                .filter(m -> m instanceof UserMessage)
                .map(m -> ((UserMessage) m).singleText())
                .findFirst().orElseThrow();
        assertTrue(userMsg.contains("Emma Wedgwood"), "Source text should appear in user prompt");
        assertTrue(userMsg.contains("Syms Covington"), "All passages should appear in user prompt");
    }

    @Test
    void noPassagesPreservesExistingBehaviour() {
        var capturedRequest = new AtomicReference<ChatRequest>();
        ChatModel model = stubChatModel(request -> {
            capturedRequest.set(request);
            return VALID_INVENTORY;
        });

        var generator = new EntityFirstGenerator(model);
        generator.generateInventory("Charles Darwin");

        assertNotNull(capturedRequest.get());
        var userMsg = capturedRequest.get().messages().stream()
                .filter(m -> m instanceof UserMessage)
                .map(m -> ((UserMessage) m).singleText())
                .findFirst().orElseThrow();
        assertTrue(userMsg.contains("Charles Darwin"));
        assertFalse(userMsg.contains("Source material"), "No source section without passages");
    }

    @Test
    void emptyPassagesProducesSamePromptAsNoPassages() {
        var withoutPassages = new AtomicReference<ChatRequest>();
        var withEmptyPassages = new AtomicReference<ChatRequest>();

        new EntityFirstGenerator(stubChatModel(r -> {
            withoutPassages.set(r);
            return VALID_INVENTORY;
        })).generateInventory("Charles Darwin");

        new EntityFirstGenerator(stubChatModel(r -> {
            withEmptyPassages.set(r);
            return VALID_INVENTORY;
        })).generateInventory("Charles Darwin", List.of());

        var msg1 = withoutPassages.get().messages().stream()
                .filter(m -> m instanceof UserMessage)
                .map(m -> ((UserMessage) m).singleText())
                .findFirst().orElseThrow();
        var msg2 = withEmptyPassages.get().messages().stream()
                .filter(m -> m instanceof UserMessage)
                .map(m -> ((UserMessage) m).singleText())
                .findFirst().orElseThrow();
        assertEquals(msg1, msg2, "Empty passage list should produce identical prompt");
    }

    private static ChatModel stubChatModel(java.util.function.Function<ChatRequest, String> handler) {
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                String text = handler.apply(request);
                return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
            }
        };
    }
}
