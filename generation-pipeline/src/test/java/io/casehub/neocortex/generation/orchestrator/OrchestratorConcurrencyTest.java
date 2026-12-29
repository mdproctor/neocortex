package io.casehub.neocortex.generation.orchestrator;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import io.casehub.neocortex.generation.PeriodSpec;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertTrue;

class OrchestratorConcurrencyTest {

    private static final PeriodSpec BEAGLE = new PeriodSpec(
            "beagle", LocalDate.of(1831, 12, 27), LocalDate.of(1836, 10, 2),
            "Beagle voyage");

    private static final String INVENTORY = """
            {"subject": "charles-darwin", "entities": [
              {"id": "charles-darwin", "name": "Charles Darwin", "type": "person",
               "aliases": [], "relationships": []}
            ]}""";

    private static final String MULTI_EVENT_DISCOVERY = """
            [
              {"id":"e1","description":"Event 1","when":"1832","participants":["charles-darwin"],"confidence":"stated"},
              {"id":"e2","description":"Event 2","when":"1833","participants":["charles-darwin"],"confidence":"stated"},
              {"id":"e3","description":"Event 3","when":"1834","participants":["charles-darwin"],"confidence":"stated"},
              {"id":"e4","description":"Event 4","when":"1835","participants":["charles-darwin"],"confidence":"stated"},
              {"id":"e5","description":"Event 5","when":"1836","participants":["charles-darwin"],"confidence":"stated"}
            ]""";

    private static final String EVENT_PROSE_TEMPLATE = """
            @event %s
              when: %s
              description: %s
              @participant charles-darwin
                role: subject
                psych
                  felt: curiosity
            """;

    @Test
    void proseCallsParallelWithinLayer() {
        ChatModel mock = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                String systemText = extractSystem(request);
                if (systemText.contains("cataloguer of biographical events")) {
                    return respond(MULTI_EVENT_DISCOVERY);
                }
                if (systemText.contains("@event")) {
                    try { Thread.sleep(50); } catch (InterruptedException ignored) {}
                    return respond(String.format(EVENT_PROSE_TEMPLATE, "e1", "1832", "Event prose"));
                }
                if (systemText.contains("cataloguer of psychological inner states")) {
                    return respond("[]");
                }
                if (systemText.contains("cataloguer of meta-cognitive")) {
                    return respond("[]");
                }
                if (systemText.contains("cataloguer of significant interpersonal")) {
                    return respond("[]");
                }
                return respond("");
            }
        };

        long start = System.currentTimeMillis();
        var generator = new OrchestratedBiomlGenerator(mock);
        generator.generate(INVENTORY, List.of(BEAGLE), List.of());
        long elapsed = System.currentTimeMillis() - start;

        assertTrue(elapsed < 400,
                "5 calls at 50ms should complete in ~50ms parallel, not " + elapsed + "ms serial");
    }

    @Test
    void concurrencyBoundedToLimit() {
        var maxConcurrent = new AtomicInteger(0);
        var currentConcurrent = new AtomicInteger(0);

        ChatModel mock = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                String systemText = extractSystem(request);
                if (systemText.contains("cataloguer of biographical events")) {
                    return respond(MULTI_EVENT_DISCOVERY);
                }
                if (systemText.contains("@event")) {
                    int current = currentConcurrent.incrementAndGet();
                    maxConcurrent.updateAndGet(max -> Math.max(max, current));
                    try { Thread.sleep(30); } catch (InterruptedException ignored) {}
                    currentConcurrent.decrementAndGet();
                    return respond(String.format(EVENT_PROSE_TEMPLATE, "e1", "1832", "Event"));
                }
                if (systemText.contains("cataloguer of")) {
                    return respond("[]");
                }
                return respond("");
            }
        };

        var generator = new OrchestratedBiomlGenerator(mock, 2);
        generator.generate(INVENTORY, List.of(BEAGLE), List.of());

        assertTrue(maxConcurrent.get() <= 2,
                "Max concurrent should be ≤ 2 (limit), was " + maxConcurrent.get());
    }

    @Test
    void crossLayerBarriersRespected() {
        var callOrder = new java.util.concurrent.CopyOnWriteArrayList<String>();

        ChatModel mock = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                String systemText = extractSystem(request);
                if (systemText.contains("cataloguer of biographical events")) {
                    callOrder.add("L0-discovery");
                    return respond("[{\"id\":\"e1\",\"description\":\"E1\",\"when\":\"1832\",\"participants\":[\"charles-darwin\"],\"confidence\":\"stated\"}]");
                }
                if (systemText.contains("@event")) {
                    callOrder.add("L0-prose");
                    return respond(String.format(EVENT_PROSE_TEMPLATE, "e1", "1832", "E1"));
                }
                if (systemText.contains("cataloguer of psychological inner states")) {
                    callOrder.add("L1-discovery");
                    return respond("[]");
                }
                if (systemText.contains("cataloguer of meta-cognitive")) {
                    callOrder.add("L2-reflection-discovery");
                    return respond("[]");
                }
                if (systemText.contains("cataloguer of significant interpersonal")) {
                    callOrder.add("L2-relationship-discovery");
                    return respond("[]");
                }
                return respond("");
            }
        };

        var generator = new OrchestratedBiomlGenerator(mock);
        generator.generate(INVENTORY, List.of(BEAGLE), List.of());

        int l0DiscoveryIdx = callOrder.indexOf("L0-discovery");
        int l0ProseIdx = callOrder.indexOf("L0-prose");
        int l1DiscoveryIdx = callOrder.indexOf("L1-discovery");
        int l2ReflectionIdx = callOrder.indexOf("L2-reflection-discovery");

        assertTrue(l0DiscoveryIdx < l0ProseIdx, "L0 discovery before L0 prose");
        assertTrue(l0ProseIdx < l1DiscoveryIdx, "L0 prose before L1 discovery");
        assertTrue(l1DiscoveryIdx < l2ReflectionIdx, "L1 discovery before L2 discovery");
    }


    @Test
    void l0DiscoveryCallsRunInParallelAcrossPeriods() {
        var periods = List.of(
                BEAGLE,
                new PeriodSpec("london", java.time.LocalDate.of(1836, 10, 3),
                               java.time.LocalDate.of(1842, 9, 1), "London years"),
                new PeriodSpec("down-house", java.time.LocalDate.of(1842, 9, 2),
                               java.time.LocalDate.of(1859, 11, 23), "Down House"));

        var maxConcurrentDiscovery     = new AtomicInteger(0);
        var currentConcurrentDiscovery = new AtomicInteger(0);

        ChatModel mock = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                String systemText = extractSystem(request);
                if (systemText.contains("cataloguer of biographical events")) {
                    int current = currentConcurrentDiscovery.incrementAndGet();
                    maxConcurrentDiscovery.updateAndGet(max -> Math.max(max, current));
                    try {Thread.sleep(80);} catch (InterruptedException ignored) {}
                    currentConcurrentDiscovery.decrementAndGet();
                    return respond("[{\"id\":\"e1\",\"description\":\"E1\",\"when\":\"1832\",\"participants\":[\"charles-darwin\"],\"confidence\":\"stated\"}]");
                }
                if (systemText.contains("@event")) {
                    return respond(String.format(EVENT_PROSE_TEMPLATE, "e1", "1832", "Event prose"));
                }
                if (systemText.contains("cataloguer of")) {
                    return respond("[]");
                }
                return respond("");
            }
        };

        long start     = System.currentTimeMillis();
        var  generator = new OrchestratedBiomlGenerator(mock);
        generator.generate(INVENTORY, periods, List.of());
        long elapsed = System.currentTimeMillis() - start;

        assertTrue(maxConcurrentDiscovery.get() >= 2,
                   "Discovery calls should run concurrently across periods, max was " + maxConcurrentDiscovery.get());
        assertTrue(elapsed < 400,
                   "3 discovery calls at 80ms should overlap, not take " + elapsed + "ms");
    }

    private static String extractSystem(ChatRequest request) {
        return request.messages().stream()
                .filter(m -> m instanceof dev.langchain4j.data.message.SystemMessage)
                .map(m -> ((dev.langchain4j.data.message.SystemMessage) m).text())
                .findFirst().orElse("");
    }

    private static ChatResponse respond(String text) {
        return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
    }
}
