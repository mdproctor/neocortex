package io.casehub.neocortex.cognition.prompt;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.neocortex.cognition.character.CharacterSource;
import io.casehub.neocortex.cognition.core.CognitionConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class CognitiveSystemPromptRendererTest {

    private static final CognitionConfig CONFIG = CognitionConfig.none();

    @ParameterizedTest
    @ValueSource(strings = {"goal", "goals", "strategy", "strategies", "belief", "beliefs",
                            "plan", "plans", "objective", "objectives"})
    void patternMatchesCognitiveKeywords(String keyword) {
        assertThat(CognitiveSystemPromptRenderer.COGNITIVE_KEYWORDS.matcher(keyword).find())
                .as("'%s' should match", keyword).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"strategic", "planned", "planning", "believer", "objectively",
                            "goalkeeper", "subgoal", "unplanned"})
    void patternRejectsNonKeywords(String word) {
        assertThat(CognitiveSystemPromptRenderer.COGNITIVE_KEYWORDS.matcher(word).find())
                .as("'%s' should not match", word).isFalse();
    }

    @Test
    void patternIsCaseInsensitive() {
        for (var keyword : new String[]{"GOAL", "Strategy", "BELIEF", "Plan", "OBJECTIVE"}) {
            assertThat(CognitiveSystemPromptRenderer.COGNITIVE_KEYWORDS.matcher(keyword).find())
                    .as("'%s' should match case-insensitively", keyword).isTrue();
        }
    }

    @Test
    void renderWarnsOncePerAgentForCognitiveKeywords() {
        var renderer = new CognitiveSystemPromptRenderer(CONFIG, CharacterSource.BRIEFED);
        var descriptor = AgentDescriptor.builder()
                .agentId("test-agent").name("Test").slot("s").tenancyId("t")
                .briefing("This agent has a goal to help people.")
                .build();

        renderer.render(descriptor, null);
        renderer.render(descriptor, null);

        assertThat(renderer.cognitiveWarningCount()).isEqualTo(1);
    }

    @Test
    void renderDoesNotWarnForCleanBriefing() {
        var renderer = new CognitiveSystemPromptRenderer(CONFIG, CharacterSource.BRIEFED);
        var descriptor = AgentDescriptor.builder()
                .agentId("clean-agent").name("Clean").slot("s").tenancyId("t")
                .briefing("A warm Southern socialite who is sharper than her manner suggests.")
                .build();

        renderer.render(descriptor, null);

        assertThat(renderer.cognitiveWarningCount()).isZero();
    }

    @Test
    void emergentModeAlsoWarns() {
        var renderer = new CognitiveSystemPromptRenderer(CONFIG, CharacterSource.EMERGENT);
        var descriptor = AgentDescriptor.builder()
                .agentId("emergent-agent").name("Emergent").slot("s").tenancyId("t")
                .briefing("This agent has a strategy for solving problems.")
                .build();

        renderer.render(descriptor, null);

        assertThat(renderer.cognitiveWarningCount()).isEqualTo(1);
    }

    @Test
    void differentAgentsWarnedSeparately() {
        var renderer = new CognitiveSystemPromptRenderer(CONFIG, CharacterSource.BRIEFED);
        var agent1 = AgentDescriptor.builder()
                .agentId("agent-1").name("Agent1").slot("s").tenancyId("t")
                .briefing("Has a goal to succeed.")
                .build();
        var agent2 = AgentDescriptor.builder()
                .agentId("agent-2").name("Agent2").slot("s").tenancyId("t")
                .briefing("Has a belief about the world.")
                .build();

        renderer.render(agent1, null);
        renderer.render(agent2, null);

        assertThat(renderer.cognitiveWarningCount()).isEqualTo(2);
    }

    @Test
    void nullBriefingDoesNotWarn() {
        var renderer = new CognitiveSystemPromptRenderer(CONFIG, CharacterSource.BRIEFED);
        var descriptor = AgentDescriptor.builder()
                .agentId("null-agent").name("Null").slot("s").tenancyId("t")
                .build();

        renderer.render(descriptor, null);

        assertThat(renderer.cognitiveWarningCount()).isZero();
    }

    @Test
    void wordBoundaryPreventsPartialMatches() {
        var renderer = new CognitiveSystemPromptRenderer(CONFIG, CharacterSource.BRIEFED);
        var descriptor = AgentDescriptor.builder()
                .agentId("boundary-agent").name("Boundary").slot("s").tenancyId("t")
                .briefing("This agent is strategic and planned with clear objectives.")
                .build();

        renderer.render(descriptor, null);

        assertThat(renderer.cognitiveWarningCount())
                .as("'strategic' and 'planned' should not match; 'objectives' should")
                .isEqualTo(1);
    }
}
