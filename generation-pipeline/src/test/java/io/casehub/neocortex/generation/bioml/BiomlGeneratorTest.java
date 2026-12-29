package io.casehub.neocortex.generation.bioml;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomlGeneratorTest {

    private static final String VALID_BIOML = """
            @bioml
              version: 1
              subject: test
              subject-name: "Test"
              sources: test-source
            
            @entity darwin
              type: person
              canonical: "Charles Darwin"
              confidence: stated
            """;

    private static final String INVENTORY = """
            {"subject": "test", "entities": [{"id": "darwin", "name": "Charles Darwin", "type": "person"}]}
            """;

    @Test
    void returnsValidBioml() {
        var generator = new BiomlGenerator(stubProvider(VALID_BIOML));
        String result = generator.generateBioml(INVENTORY, "early-life");
        assertNotNull(result);
        assertTrue(result.contains("@bioml"));
    }

    @Test
    void retriesOnEmptyResponseAndThrows() {
        var callCount = new AtomicInteger(0);
        ChatModel model = stubChatModel(ignored -> {
            callCount.incrementAndGet();
            return "";
        });

        var generator = new BiomlGenerator(model);
        var ex = assertThrows(BiomlGenerationException.class,
                () -> generator.generateBioml(INVENTORY, "early-life"));
        assertEquals(3, ex.attempts());
        assertFalse(ex.truncated());
        assertEquals(3, callCount.get());
    }

    @Test
    void retriesOnTruncatedResponseAndThrows() {
        // No trailing newline = truncated
        String truncated = "@bioml\n  version: 1\n  subject: test\n  subject-name: \"Test\"\n  sources: test-source\n\n@entity darwin\n  type: person\n  @period early-life\n    @event childhood\n      when: 1820\n      description:\n        Darwin showed early int";

        var callCount = new AtomicInteger(0);
        ChatModel model = stubChatModel(ignored -> {
            callCount.incrementAndGet();
            return truncated;
        });

        var generator = new BiomlGenerator(model);
        var ex = assertThrows(BiomlGenerationException.class,
                () -> generator.generateBioml(INVENTORY, "early-life"));
        assertTrue(ex.truncated());
        assertEquals(3, callCount.get());
    }

    @Test
    void neverReturnsNull() {
        var generator = new BiomlGenerator(stubProvider(VALID_BIOML));
        String result = generator.generateBioml(INVENTORY, "early-life");
        assertNotNull(result);
    }

    @Test
    void sourcePassagesIncludedInUserPrompt() {
        var capturedRequest = new java.util.concurrent.atomic.AtomicReference<ChatRequest>();
        ChatModel model = stubChatModel(request -> {
            capturedRequest.set(request);
            return VALID_BIOML;
        });

        var passages = java.util.List.of(
                new io.casehub.neocortex.generation.Passage("Darwin suffered from chronic illness throughout his adult life."),
                new io.casehub.neocortex.generation.Passage("His relationship with FitzRoy was deeply strained by the slavery debate.")
                                        );

        var generator = new BiomlGenerator(model);
        generator.generateBioml(INVENTORY, "early-life", passages);

        assertNotNull(capturedRequest.get());
        var userMsg = capturedRequest.get().messages().stream()
                                     .filter(m -> m instanceof dev.langchain4j.data.message.UserMessage)
                                     .map(m -> ((dev.langchain4j.data.message.UserMessage) m).singleText())
                                     .findFirst().orElseThrow();
        assertTrue(userMsg.contains("chronic illness"), "Source text should appear in user prompt");
        assertTrue(userMsg.contains("slavery debate"), "All passages should appear in user prompt");
    }

    @Test
    void emptyPassagesProducesSamePromptAsNoPassages() {
        var withoutPassages   = new java.util.concurrent.atomic.AtomicReference<ChatRequest>();
        var withEmptyPassages = new java.util.concurrent.atomic.AtomicReference<ChatRequest>();

        ChatModel model1 = stubChatModel(request -> {
            withoutPassages.set(request);
            return VALID_BIOML;
        });
        ChatModel model2 = stubChatModel(request -> {
            withEmptyPassages.set(request);
            return VALID_BIOML;
        });

        new BiomlGenerator(model1).generateBioml(INVENTORY, "early-life");
        new BiomlGenerator(model2).generateBioml(INVENTORY, "early-life", java.util.List.of());

        var msg1 = withoutPassages.get().messages().stream()
                                  .filter(m -> m instanceof dev.langchain4j.data.message.UserMessage)
                                  .map(m -> ((dev.langchain4j.data.message.UserMessage) m).singleText())
                                  .findFirst().orElseThrow();
        var msg2 = withEmptyPassages.get().messages().stream()
                                    .filter(m -> m instanceof dev.langchain4j.data.message.UserMessage)
                                    .map(m -> ((dev.langchain4j.data.message.UserMessage) m).singleText())
                                    .findFirst().orElseThrow();
        assertEquals(msg1, msg2, "Empty passage list should produce identical prompt");
    }


    @Test
    void condenseInventoryRetainsSignificance() {
        String inventory = """
                           {"subject": "darwin", "entities": [
                             {"id": "sulivan", "name": "Bartholomew Sulivan", "type": "person",
                              "significance": "Close friend from the Beagle voyage",
                              "confidence": "stated"},
                             {"id": "london", "name": "London", "type": "place",
                              "significance": "Where Darwin settled after the voyage",
                              "confidence": "stated"}
                           ]}""";
        String condensed = BiomlGenerator.condenseInventory(inventory);
        assertTrue(condensed.contains("\"significance\""), "Significance should be retained");
        assertTrue(condensed.contains("Close friend from the Beagle voyage"));
        assertTrue(condensed.contains("Where Darwin settled after the voyage"));
    }

    @Test
    void condenseInventoryOmitsConfidenceAndAliases() {
        String inventory = """
                           {"subject": "darwin", "entities": [
                             {"id": "sulivan", "name": "Bartholomew Sulivan", "type": "person",
                              "significance": "Close friend",
                              "aliases": ["B.J. Sulivan", "Sullivan"],
                              "confidence": "stated",
                              "confidence_reason": "well documented"}
                           ]}""";
        String condensed = BiomlGenerator.condenseInventory(inventory);
        assertFalse(condensed.contains("\"confidence\""), "Confidence should be stripped");
        assertFalse(condensed.contains("\"aliases\""), "Aliases should be stripped");
        assertFalse(condensed.contains("confidence_reason"), "Confidence reason should be stripped");
    }

    @Test
    void condenseInventoryHandlesMissingSignificance() {
        String inventory = """
                           {"subject": "darwin", "entities": [
                             {"id": "darwin", "name": "Charles Darwin", "type": "person"}
                           ]}""";
        String condensed = BiomlGenerator.condenseInventory(inventory);
        assertTrue(condensed.contains("\"darwin\""));
        assertTrue(condensed.contains("Charles Darwin"));
        assertFalse(condensed.contains("\"significance\""), "No significance to retain");
    }

    private static ChatModel stubChatModel(java.util.function.Function<ChatRequest, String> handler) {
        return new ChatModel() {
            @Override public ChatResponse doChat(ChatRequest request) {
                String text = handler.apply(request);
                return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
            }
        };
    }

    private static ChatModel stubProvider(String response) {
        return stubChatModel(ignored -> response);
    }
}
