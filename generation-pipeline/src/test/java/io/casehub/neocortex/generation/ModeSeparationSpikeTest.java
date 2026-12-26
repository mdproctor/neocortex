package io.casehub.neocortex.generation;

import dev.langchain4j.model.chat.ChatModel;
import io.casehub.neocortex.generation.bioml.BiomlGenerator;
import io.casehub.neocortex.generation.bioml.BiomlParser;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Mode-separation spike: compares single-call BioML generation (current)
 * against orchestrator-assembled brief → fresh LLM call (proposed).
 *
 * <p>Tagged llm-eval: requires real LLM access. Run with {@code -Pllm-eval}.
 *
 * <p>The test generates content for the Darwin-FitzRoy slavery confrontation
 * two ways, then compares psychological richness of the output.
 */
@Tag("llm-eval")
class ModeSeparationSpikeTest {

    private static final Logger LOG = Logger.getLogger(ModeSeparationSpikeTest.class.getName());

    static final String SITUATION_PROMPT = """
            You are a cognitive model author producing a BioML fragment for \
            ONE specific situation. You receive a brief describing who is \
            involved, what happened, and the emotional context. Produce a \
            single @event block with detailed @participant psych annotations.

            Focus entirely on psychological richness: felt emotions, \
            behavioral patterns, coping mechanisms, contrasts between \
            public and private responses, and triggers. Include computed \
            appraisal and emotion values.

            BioML format: indentation-based (2 spaces), @event with \
            @participant sub-blocks, each with psych blocks containing \
            felt, pattern, mechanism, behavioral, contrast, trigger, and \
            computed sub-blocks (appraisal key=value, emotion name(value)).

            Respond with valid BioML fragment only — no commentary.""";

    @Test
    void compareSingleCallVsBriefedCall() throws Exception {
        Path projectRoot = Path.of("").toAbsolutePath().getParent();
        Path biomlPath = projectRoot.resolve("biographies/darwin/darwin-cognitive.bioml");
        Path inventoryPath = projectRoot.resolve("biographies/darwin/inventory-entity-focused.json");
        assumeTrue(Files.exists(biomlPath), "Darwin BioML fixture not found");
        assumeTrue(Files.exists(inventoryPath), "Darwin inventory not found");

        ChatModel chatModel = createChatModel();
        assumeTrue(chatModel != null, "No LLM access — skipping spike");

        // --- Approach A: current single-call BiomlGenerator ---
        String inventory = Files.readString(inventoryPath);
        var generator = new BiomlGenerator(chatModel);
        String singleCallOutput;
        try {
            singleCallOutput = generator.generateBioml(inventory, "beagle-voyage");
        } catch (Exception e) {
            LOG.warning("Single-call generation failed: " + e.getMessage());
            singleCallOutput = null;
        }

        // --- Approach B: brief-assembled → fresh call ---
        var doc = BiomlParser.parse(Files.readString(biomlPath));
        var brief = SituationBriefAssembler.assemble(doc, "slavery-confrontation-with-fitzroy");
        String renderedBrief = brief.render();

        String userPrompt = "Generate a detailed BioML @event block for this situation:\n\n"
                + renderedBrief
                + "\nProduce the @event block with @participant psych annotations "
                + "for every participant. Be exhaustive in psychological detail.";

        String briefedOutput = invokeFresh(chatModel, SITUATION_PROMPT, userPrompt);

        // --- Compare ---
        LOG.info("\n========== MODE SEPARATION SPIKE RESULTS ==========");
        LOG.info("\n--- Approach A: Single-call BioML (full period) ---");
        if (singleCallOutput != null) {
            var statsA = countPsychAnnotations(singleCallOutput, "slavery-confrontation");
            LOG.info("Psych blocks: " + statsA.psychBlocks);
            LOG.info("Felt items: " + statsA.feltItems);
            LOG.info("Mechanisms: " + statsA.mechanisms);
            LOG.info("Participant count: " + statsA.participants);
            LOG.info("Output length: " + singleCallOutput.length());
        } else {
            LOG.info("(generation failed)");
        }

        LOG.info("\n--- Approach B: Briefed fresh call (single situation) ---");
        if (briefedOutput != null) {
            var statsB = countPsychAnnotations(briefedOutput, null);
            LOG.info("Psych blocks: " + statsB.psychBlocks);
            LOG.info("Felt items: " + statsB.feltItems);
            LOG.info("Mechanisms: " + statsB.mechanisms);
            LOG.info("Participant count: " + statsB.participants);
            LOG.info("Output length: " + briefedOutput.length());
        } else {
            LOG.info("(generation failed)");
        }

        LOG.info("\n--- Brief used ---");
        LOG.info(renderedBrief);
        LOG.info("====================================================\n");

        // Write outputs for manual inspection
        Path outputDir = projectRoot.resolve("biographies/darwin/spike-mode-separation");
        Files.createDirectories(outputDir);
        if (singleCallOutput != null) {
            Files.writeString(outputDir.resolve("approach-a-single-call.bioml"), singleCallOutput);
        }
        if (briefedOutput != null) {
            Files.writeString(outputDir.resolve("approach-b-briefed.bioml"), briefedOutput);
        }
        Files.writeString(outputDir.resolve("brief-used.md"), renderedBrief);
    }

    private String invokeFresh(ChatModel chatModel, String systemPrompt, String userPrompt) {
        try {
            var messages = new java.util.ArrayList<dev.langchain4j.data.message.ChatMessage>();
            messages.add(dev.langchain4j.data.message.SystemMessage.from(systemPrompt));
            messages.add(dev.langchain4j.data.message.UserMessage.from(userPrompt));
            var response = chatModel.chat(dev.langchain4j.model.chat.request.ChatRequest.builder()
                    .messages(messages).build());
            return response.aiMessage().text();
        } catch (Exception e) {
            LOG.warning("Fresh LLM call failed: " + e.getMessage());
            return null;
        }
    }

    record PsychStats(int psychBlocks, int feltItems, int mechanisms, int participants) {}

    static PsychStats countPsychAnnotations(String bioml, String eventFilter) {
        String[] lines = bioml.split("\n");
        int psychBlocks = 0;
        int feltItems = 0;
        int mechanisms = 0;
        int participants = 0;
        boolean inRelevantEvent = eventFilter == null;

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("@event ")) {
                inRelevantEvent = eventFilter == null || trimmed.contains(eventFilter);
            }
            if (!inRelevantEvent) continue;

            if (trimmed.equals("psych")) psychBlocks++;
            if (trimmed.startsWith("felt:")) {
                feltItems += trimmed.substring(5).split(",").length;
            }
            if (trimmed.startsWith("mechanism:")) mechanisms++;
            if (trimmed.startsWith("@participant ")) participants++;
        }
        return new PsychStats(psychBlocks, feltItems, mechanisms, participants);
    }

    private ChatModel createChatModel() {
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey == null || apiKey.isBlank()) return null;
        try {
            var clazz = Class.forName("io.casehub.platform.agent.claude.AnthropicNativeChatModel");
            var clientClass = Class.forName("com.anthropic.client.AnthropicClient");
            var okHttpClass = Class.forName("com.anthropic.client.okhttp.AnthropicOkHttpClient");

            var builder = okHttpClass.getMethod("builder");
            var builderObj = builder.invoke(null);
            builderObj.getClass().getMethod("apiKey", String.class).invoke(builderObj, apiKey);
            var client = builderObj.getClass().getMethod("build").invoke(builderObj);

            var ctor = clazz.getConstructor(clientClass, String.class);
            return (ChatModel) ctor.newInstance(client, "claude-sonnet-4-20250514");
        } catch (Exception e) {
            LOG.info("Cannot create ChatModel: " + e.getMessage());
            return null;
        }
    }
}
