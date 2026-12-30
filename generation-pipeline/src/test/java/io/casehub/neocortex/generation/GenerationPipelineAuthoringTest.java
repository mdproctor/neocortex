package io.casehub.neocortex.generation;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.generation.orchestrator.OrchestratedBiomlGenerator;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GenerationPipelineAuthoringTest {

    private static final String TENANT = "authoring-test";
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "pipeline"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return false; }
    };

    private static final PeriodSpec BEAGLE = new PeriodSpec(
            "beagle", LocalDate.of(1831, 12, 27), LocalDate.of(1836, 10, 2),
            "Beagle voyage");

    private static final String INVENTORY = """
            {"subject": "charles-darwin", "entities": [
              {"id": "charles-darwin", "name": "Charles Darwin", "type": "person",
               "aliases": ["Darwin"], "relationships": [
                 {"target": "robert-fitzroy", "type": "captain"}
               ]},
              {"id": "robert-fitzroy", "name": "Robert FitzRoy", "type": "person",
               "aliases": ["FitzRoy"], "relationships": [
                 {"target": "charles-darwin", "type": "naturalist"}
               ]}
            ]}""";

    private static final String L0_DISCOVERY = """
            [{"id":"slavery-argument","description":"Darwin and FitzRoy clash over slavery",
              "when":"1833","where":"HMS Beagle",
              "participants":["charles-darwin","robert-fitzroy"],
              "confidence":"stated"}]""";

    private static final String L0_EVENT_PROSE = """
            @event slavery-argument
              when: 1833
              where: HMS Beagle
              description: Darwin and FitzRoy clash over slavery
              @participant charles-darwin
                role: naturalist
                psych
                  felt: moral outrage, disgust, fear of confrontation
                  pattern: idealism challenged by authority
                  mechanism: deep moral conviction clashing with social deference
              @participant robert-fitzroy
                role: captain
                psych
                  felt: indignation, wounded authority
                  pattern: authority challenged by subordinate
            """;

    private static final String L1_DISCOVERY = """
            [{"id":"earn-approval","type":"goal","content":"Earn father's approval",
              "holder":"charles-darwin","scope":"life","periodRef":null,
              "relatedEventIds":["slavery-argument"]}]""";

    private static final String L1_GOAL_PROSE = """
            @goal earn-approval
              content: Earn father's approval through scientific achievement
              holder: charles-darwin
              confidence: inferred
              evidence-weight: strong
            """;

    private static final String L2_REFLECTION_DISCOVERY = """
            [{"id":"moral-courage","patternDescription":"Standing up despite social cost",
              "relatedEventIds":["slavery-argument"],
              "relatedInnerStateIds":["earn-approval"]}]""";

    private static final String L2_RELATIONSHIP_DISCOVERY = """
            [{"entityA":"charles-darwin","entityB":"robert-fitzroy",
              "type":"captain-companion",
              "keyEventIds":["slavery-argument"],
              "arcDescription":"Collaboration to conflict"}]""";

    private static final String L2_REFLECTION_PROSE = """
            @reflection moral-courage
              content: Standing up for moral convictions despite social cost
              holder: charles-darwin
              evidence-weight: moderate
            """;

    private static final String L2_RELATIONSHIP_PROSE = """
            @relationship charles-darwin
              target: robert-fitzroy
              type: captain-companion
              description: Collaboration evolving into conflict
              psych
                felt: gratitude, anxiety about moods, intellectual respect
                pattern: warm companionship to sudden eruptions
                mechanism: mutual dependence exposed irreconcilable differences
            """;

    @Test
    void authoringPathCreatesNodesEdgesAndMemories() {
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var caps = new InMemoryCapsEngine();
        var registry = new CognitiveDefaultsRegistry();
        var config = new GenerationConfig(TENANT, "darwin-agent",
                "Charles Darwin", "charles-darwin",
                0, false, false);
        var orchestrator = new OrchestratedBiomlGenerator(cannedResponseModel());

        var pipeline = new GenerationPipeline(
                orchestrator, mindMap, memory, caps, null, null,
                registry, config, null);

        var result = pipeline.generate(INVENTORY, List.of(BEAGLE), List.of());

        assertThat(result.entitiesCreated()).as("entities from BioML compilation").isGreaterThan(0);
        assertThat(result.memoriesCreated()).as("memories from BioML compilation").isGreaterThan(0);

        var nodes = mindMap.search(MindMapQuery.of(TENANT, 10000));
        assertThat(nodes).as("mind map nodes populated").isNotEmpty();
    }

    @Test
    void authoringPathProducesParsableBioml() {
        var orchestrator = new OrchestratedBiomlGenerator(cannedResponseModel());
        String bioml = orchestrator.generate(INVENTORY, List.of(BEAGLE), List.of());

        var validation = io.casehub.neocortex.generation.bioml.BiomlParser.validate(bioml);
        assertThat(validation.valid()).as("orchestrator output is valid BioML").isTrue();

        var doc = io.casehub.neocortex.generation.bioml.BiomlParser.parse(bioml);
        assertThat(doc.periods()).as("periods present").isNotEmpty();
        assertThat(doc.cognitiveEntries()).as("cognitive entries present").isNotEmpty();
    }

    @Test
    void authoringNotAvailableWithoutOrchestrator() {
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var caps = new InMemoryCapsEngine();
        var registry = new CognitiveDefaultsRegistry();
        var config = new GenerationConfig(TENANT, "darwin-agent",
                "Charles Darwin", "charles-darwin",
                0, false, false);

        var pipeline = new GenerationPipeline(
                mindMap, memory, caps, null, null,
                registry, config, null);

        assertThrows(IllegalStateException.class, () ->
                pipeline.generate(INVENTORY, List.of(BEAGLE), List.of()));
    }

    private ChatModel cannedResponseModel() {
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return respondToRequest(request);
            }
        };
    }

    private static ChatResponse respondToRequest(ChatRequest request) {
        String systemText = request.messages().stream()
                .filter(m -> m instanceof dev.langchain4j.data.message.SystemMessage)
                .map(m -> ((dev.langchain4j.data.message.SystemMessage) m).text())
                .findFirst().orElse("");

        if (systemText.contains("cataloguer of biographical events")) return respond(L0_DISCOVERY);
        if (systemText.contains("cataloguer of psychological inner states")) return respond(L1_DISCOVERY);
        if (systemText.contains("cataloguer of meta-cognitive")) return respond(L2_REFLECTION_DISCOVERY);
        if (systemText.contains("cataloguer of significant interpersonal")) return respond(L2_RELATIONSHIP_DISCOVERY);
        if (systemText.contains("@event")) return respond(L0_EVENT_PROSE);
        if (systemText.contains("@goal")) return respond(L1_GOAL_PROSE);
        if (systemText.contains("@reflection")) return respond(L2_REFLECTION_PROSE);
        if (systemText.contains("@relationship")) return respond(L2_RELATIONSHIP_PROSE);
        return respond("");
    }

    private static ChatResponse respond(String text) {
        return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
    }
}
