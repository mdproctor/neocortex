package io.casehub.neocortex.generation.bioml;

import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentInvocationResult;
import io.casehub.platform.agent.AgentProvider;
import io.casehub.platform.agent.AgentSession;
import io.casehub.platform.agent.AgentSessionConfig;
import io.casehub.platform.agent.AgentSessionInit;
import io.smallrye.mutiny.Multi;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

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
        AgentProvider provider = new AgentProvider() {
            @Override public Multi<AgentEvent> invoke(AgentSessionConfig config) { return Multi.createFrom().empty(); }
            @Override public AgentSession openSession(AgentSessionInit init) { return null; }
            @Override public AgentInvocationResult invokeBlocking(String systemPrompt, String userPrompt, Duration timeout) {
                callCount.incrementAndGet();
                return AgentInvocationResult.from("", null);
            }
        };

        var generator = new BiomlGenerator(provider);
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
        AgentProvider provider = new AgentProvider() {
            @Override public Multi<AgentEvent> invoke(AgentSessionConfig config) { return Multi.createFrom().empty(); }
            @Override public AgentSession openSession(AgentSessionInit init) { return null; }
            @Override public AgentInvocationResult invokeBlocking(String systemPrompt, String userPrompt, Duration timeout) {
                callCount.incrementAndGet();
                return AgentInvocationResult.from(truncated, null);
            }
        };

        var generator = new BiomlGenerator(provider);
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

    private static AgentProvider stubProvider(String response) {
        return new AgentProvider() {
            @Override public Multi<AgentEvent> invoke(AgentSessionConfig config) { return Multi.createFrom().empty(); }
            @Override public AgentSession openSession(AgentSessionInit init) { return null; }
            @Override public AgentInvocationResult invokeBlocking(String systemPrompt, String userPrompt, Duration timeout) {
                return AgentInvocationResult.from(response, null);
            }
        };
    }
}
