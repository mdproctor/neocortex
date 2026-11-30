package io.casehub.neocortex.mindmap.testing;

import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ConsolidationArtifactTest {

    @Test
    void goalOutcomeDetectedCarriesFields() {
        var now = Instant.now();
        var artifact = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "goal-1", "Learn Spanish",
                EmotionType.SATISFACTION, 0.72, "completed", now);
        assertThat(artifact.tenantId()).isEqualTo("t1");
        assertThat(artifact.agentId()).isEqualTo("agent-1");
        assertThat(artifact.goalNodeId()).isEqualTo("goal-1");
        assertThat(artifact.goalName()).isEqualTo("Learn Spanish");
        assertThat(artifact.outcomeEmotion()).isEqualTo(EmotionType.SATISFACTION);
        assertThat(artifact.emotionIntensity()).isEqualTo(0.72);
        assertThat(artifact.goalStatus()).isEqualTo("completed");
        assertThat(artifact.timestamp()).isEqualTo(now);
    }
}
