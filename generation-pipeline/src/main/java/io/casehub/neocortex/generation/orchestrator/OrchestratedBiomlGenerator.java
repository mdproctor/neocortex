package io.casehub.neocortex.generation.orchestrator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import io.casehub.neocortex.generation.Passage;
import io.casehub.neocortex.generation.PeriodSpec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.logging.Logger;
import java.util.stream.Collectors;

public class OrchestratedBiomlGenerator {

    private static final Logger LOG = Logger.getLogger(OrchestratedBiomlGenerator.class.getName());
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int MAX_RETRIES = 3;
    private static final int DEFAULT_CONCURRENCY = 10;

    private final ChatModel chatModel;
    private final int concurrencyLimit;

    public OrchestratedBiomlGenerator(ChatModel chatModel) {
        this(chatModel, DEFAULT_CONCURRENCY);
    }

    public OrchestratedBiomlGenerator(ChatModel chatModel, int concurrencyLimit) {
        this.chatModel = chatModel;
        this.concurrencyLimit = concurrencyLimit;
    }

    public String generate(String inventoryJson, List<PeriodSpec> periods, List<Passage> passages) {
        String condensedInventory = InventoryCondenser.condenseWithRelationships(inventoryJson);
        String subject            = extractSubject(inventoryJson);

        // L0: Event discovery (parallel across periods) + prose (parallel across all events)
        var allEventSkeletons = new ArrayList<EventSkeleton>();
        var allEventProse     = new HashMap<String, String>();
        var skeletonsByPeriod = new HashMap<String, List<EventSkeleton>>();

        var discoveryFutures = new HashMap<String, CompletableFuture<List<EventSkeleton>>>();
        var semaphore        = new Semaphore(concurrencyLimit);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (PeriodSpec period : periods) {
                List<Passage> periodPassages = PassageRouter.forPeriod(passages, period);
                discoveryFutures.put(period.id(), CompletableFuture.supplyAsync(() -> {
                    semaphore.acquireUninterruptibly();
                    try {
                        return discoverEvents(condensedInventory, period, periodPassages);
                    } finally {
                        semaphore.release();
                    }
                }, executor));
            }

            for (var entry : discoveryFutures.entrySet()) {
                List<EventSkeleton> skeletons = entry.getValue().join();
                skeletonsByPeriod.put(entry.getKey(), skeletons);
                allEventSkeletons.addAll(skeletons);
            }
        }

        // Build all event briefs across all periods, then run prose in one parallel batch
        var allBriefs            = new ArrayList<ContentBrief>();
        var briefToSkeletonIndex = new ArrayList<EventSkeleton>();
        var briefToPeriodId      = new ArrayList<String>();
        for (PeriodSpec period : periods) {
            List<EventSkeleton> skeletons = skeletonsByPeriod.getOrDefault(period.id(), List.of());
            for (EventSkeleton s : skeletons) {
                allBriefs.add(buildEventBrief(s, inventoryJson, allEventSkeletons, passages));
                briefToSkeletonIndex.add(s);
                briefToPeriodId.add(period.id());
            }
        }

        List<String> allFragments = executeProseCallsParallel(allBriefs, "event", subject);

        var eventFragmentsByPeriod = new HashMap<String, List<String>>();
        for (PeriodSpec period : periods) {
            eventFragmentsByPeriod.put(period.id(), new ArrayList<>());
        }
        for (int i = 0; i < allFragments.size(); i++) {
            String frag = allFragments.get(i);
            if (frag != null) {
                eventFragmentsByPeriod.get(briefToPeriodId.get(i)).add(frag);
                allEventProse.put(briefToSkeletonIndex.get(i).id(), frag);
            }
        }

        String condensedEvents = condenseEvents(allEventSkeletons, allEventProse);

        // L1: Inner state discovery + prose
        List<InnerStateSkeleton> innerStates = discoverInnerStates(condensedInventory, condensedEvents, passages);
        List<String> cognitiveFragments = executeProseCallsParallel(
                innerStates.stream().map(s -> buildInnerStateBrief(s, condensedEvents, inventoryJson, passages)).toList(),
                innerStates.stream().map(InnerStateSkeleton::type).toList(),
                subject).stream().filter(Objects::nonNull).toList();

        String condensedInnerStates = condenseInnerStates(innerStates);

        // L2: Reflection + relationship discovery + prose
        List<ReflectionSkeleton> reflections = discoverReflections(condensedInventory, condensedEvents, condensedInnerStates, passages);
        List<String> reflectionFragments = executeProseCallsParallel(
                reflections.stream().map(s -> buildReflectionBrief(s, condensedEvents, condensedInnerStates, inventoryJson, passages)).toList(),
                "reflection", subject).stream().filter(Objects::nonNull).toList();

        List<RelationshipSkeleton> relationships = discoverRelationships(condensedInventory, condensedEvents, condensedInnerStates, passages);
        List<String> relationshipFragments = executeProseCallsParallel(
                relationships.stream().map(s -> buildRelationshipBrief(s, condensedEvents, condensedInnerStates, inventoryJson, passages)).toList(),
                "relationship", subject).stream().filter(Objects::nonNull).toList();

        return BiomlMergeAssembler.merge(subject, periods, eventFragmentsByPeriod,
                                         cognitiveFragments, reflectionFragments, relationshipFragments);
    }

    // --- Discovery calls ---

    private List<EventSkeleton> discoverEvents(String condensedInventory, PeriodSpec period, List<Passage> passages) {
        String userPrompt = buildDiscoveryUserPrompt(
                "Enumerate all significant events for the " + period.id() + " period (" +
                        period.start() + " to " + period.end() + ": " + period.description() + ").",
                condensedInventory, passages);
        return discoverWithRetry(DiscoveryPrompts.L0_SYSTEM, userPrompt, "L0",
                DiscoveryParser::parseEvents);
    }

    private List<InnerStateSkeleton> discoverInnerStates(String condensedInventory, String condensedEvents, List<Passage> passages) {
        String userPrompt = buildDiscoveryUserPrompt(
                "Enumerate all goals, beliefs, and fears held by the subject.\n\nEvents discovered so far:\n" + condensedEvents,
                condensedInventory, passages);
        return discoverWithRetry(DiscoveryPrompts.L1_SYSTEM, userPrompt, "L1",
                DiscoveryParser::parseInnerStates);
    }

    private List<ReflectionSkeleton> discoverReflections(String condensedInventory, String condensedEvents,
                                                          String condensedInnerStates, List<Passage> passages) {
        String userPrompt = buildDiscoveryUserPrompt(
                "Enumerate all reflections and meta-cognitive patterns.\n\nEvents:\n" + condensedEvents +
                        "\n\nInner states:\n" + condensedInnerStates,
                condensedInventory, passages);
        return discoverWithRetry(DiscoveryPrompts.L2_REFLECTION_SYSTEM, userPrompt, "L2-reflection",
                DiscoveryParser::parseReflections);
    }

    private List<RelationshipSkeleton> discoverRelationships(String condensedInventory, String condensedEvents,
                                                              String condensedInnerStates, List<Passage> passages) {
        String userPrompt = buildDiscoveryUserPrompt(
                "Identify which relationships are psychologically significant.\n\nEvents:\n" + condensedEvents +
                        "\n\nInner states:\n" + condensedInnerStates,
                condensedInventory, passages);
        return discoverWithRetry(DiscoveryPrompts.L2_RELATIONSHIP_SYSTEM, userPrompt, "L2-relationship",
                DiscoveryParser::parseRelationships);
    }

    private <T> List<T> discoverWithRetry(String systemPrompt, String userPrompt, String layer,
                                           java.util.function.Function<String, List<T>> parser) {
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            String response = callLlm(systemPrompt, userPrompt);
            if (response == null || response.isBlank()) {
                LOG.warning(layer + " discovery empty response (attempt " + attempt + ")");
                continue;
            }
            try {
                return parser.apply(response);
            } catch (DiscoveryParseException e) {
                LOG.warning(layer + " discovery parse failed (attempt " + attempt + "): " + e.getMessage());
            }
        }
        LOG.warning(layer + " discovery failed after " + MAX_RETRIES + " attempts");
        return List.of();
    }

    // --- Brief building ---

    private ContentBrief buildEventBrief(EventSkeleton skeleton, String inventoryJson,
                                         List<EventSkeleton> otherEvents, List<Passage> passages) {
        var situationBrief = EventBriefAssembler.assemble(skeleton, inventoryJson, otherEvents, passages);
        return new ContentBrief("event", ProsePrompts.EVENT_SYSTEM,
                "Generate BioML @event block for: " + skeleton.id() + "\n\n" + situationBrief.render());
    }

    private ContentBrief buildInnerStateBrief(InnerStateSkeleton skeleton, String condensedEvents,
                                               String inventoryJson, List<Passage> passages) {
        var brief = InnerStateBriefAssembler.assemble(skeleton, condensedEvents, inventoryJson, passages);
        return new ContentBrief(skeleton.type(), ProsePrompts.systemPromptFor(skeleton.type()),
                "Generate BioML @" + skeleton.type() + " block for: " + skeleton.id() + "\n\n" + brief.userPrompt());
    }

    private ContentBrief buildReflectionBrief(ReflectionSkeleton skeleton, String condensedEvents,
                                               String condensedInnerStates, String inventoryJson, List<Passage> passages) {
        var brief = ReflectionBriefAssembler.assemble(skeleton, condensedEvents, condensedInnerStates, inventoryJson, passages);
        return new ContentBrief("reflection", ProsePrompts.REFLECTION_SYSTEM,
                "Generate BioML @reflection block for: " + skeleton.id() + "\n\n" + brief.userPrompt());
    }

    private ContentBrief buildRelationshipBrief(RelationshipSkeleton skeleton, String condensedEvents,
                                                 String condensedInnerStates, String inventoryJson, List<Passage> passages) {
        var brief = RelationshipBriefAssembler.assemble(skeleton, condensedEvents, condensedInnerStates, inventoryJson, passages);
        return new ContentBrief("relationship", ProsePrompts.RELATIONSHIP_SYSTEM,
                "Generate BioML @relationship block for: " + skeleton.entityA() + " → " + skeleton.entityB() + "\n\n" + brief.userPrompt());
    }

    // --- Prose execution ---

    private List<String> executeProseCallsParallel(List<ContentBrief> briefs, String contentType, String subject) {
        return executeProseCallsParallel(briefs,
                briefs.stream().map(b -> contentType).toList(), subject);
    }

    private List<String> executeProseCallsParallel(List<ContentBrief> briefs, List<String> contentTypes, String subject) {
        if (briefs.isEmpty()) return List.of();
        var semaphore = new Semaphore(concurrencyLimit);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<CompletableFuture<String>>();
            for (int i = 0; i < briefs.size(); i++) {
                ContentBrief brief = briefs.get(i);
                String type = contentTypes.get(i);
                futures.add(CompletableFuture.supplyAsync(() -> {
                    semaphore.acquireUninterruptibly();
                    try {
                        return invokeProseWithRetry(brief, type, subject);
                    } finally {
                        semaphore.release();
                    }
                }, executor));
            }
            return futures.stream()
                    .map(CompletableFuture::join)
                    .toList();
        }
    }

    private String invokeProseWithRetry(ContentBrief brief, String contentType, String subject) {
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            String response = callLlm(brief.systemPrompt(), brief.userPrompt());
            if (response == null || response.isBlank()) {
                LOG.warning("Empty prose response for " + contentType + " (attempt " + attempt + ")");
                continue;
            }
            var check = MinimumContentChecker.check(response, contentType);
            if (check.passed()) {
                return response.strip();
            }
            LOG.warning("Quality check failed for " + contentType + ": " + check.reason() + " (attempt " + attempt + ")");
        }
        LOG.warning("Max retries exhausted for " + contentType + " — skipping item");
        return null;
    }

    // --- LLM call mechanics ---

    private String callLlm(String systemPrompt, String userPrompt) {
        try {
            var request = ChatRequest.builder()
                    .messages(List.of(
                            SystemMessage.from(systemPrompt),
                            UserMessage.from(userPrompt)))
                    .build();
            var response = chatModel.chat(request);
            return response.aiMessage().text();
        } catch (Exception e) {
            LOG.warning("LLM call failed: " + e.getMessage());
            return null;
        }
    }

    // --- Condensation ---

    private String condenseEvents(List<EventSkeleton> skeletons, Map<String, String> proseByEventId) {
        return skeletons.stream()
                .map(s -> EventCondenser.condense(s, proseByEventId.getOrDefault(s.id(), "")))
                .collect(Collectors.joining("\n"));
    }

    private String condenseInnerStates(List<InnerStateSkeleton> skeletons) {
        return skeletons.stream()
                .map(InnerStateCondenser::condense)
                .collect(Collectors.joining("\n"));
    }

    // --- Utilities ---

    private String buildDiscoveryUserPrompt(String task, String condensedInventory, List<Passage> passages) {
        var sb = new StringBuilder();
        sb.append(task).append("\n\n");
        sb.append("Entity inventory:\n").append(condensedInventory).append("\n");
        if (passages != null && !passages.isEmpty()) {
            sb.append("\nSource passages:\n");
            for (var passage : passages) {
                sb.append("---\n").append(passage.text()).append("\n");
            }
            sb.append("---\n");
        }
        return sb.toString();
    }

    private static String extractSubject(String inventoryJson) {
        try {
            JsonNode root = MAPPER.readTree(inventoryJson);
            return root.path("subject").asText("unknown");
        } catch (Exception e) {
            return "unknown";
        }
    }
}
