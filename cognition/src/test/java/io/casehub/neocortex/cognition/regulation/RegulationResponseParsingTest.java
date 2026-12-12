package io.casehub.neocortex.cognition.regulation;

import io.casehub.neocortex.cognition.appraisal.AppraisalResult;
import io.casehub.neocortex.cognitive.CognitiveEmotion;
import io.casehub.neocortex.cognitive.EmotionType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The regulation sub-model's JSON may leave numeric fields out. A missing field is not 0.0: that
 * read as "regulated to nothing" (total suppression) or "failed completely".
 */
class RegulationResponseParsingTest {

    private static final AppraisalResult ANGRY = new AppraisalResult(List.of(
            new CognitiveEmotion(EmotionType.values()[0], 0.8, "sam", Instant.EPOCH, io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC, new io.casehub.neocortex.cognitive.PadProjection(-0.5, 0.5, 0.2)),
            new CognitiveEmotion(EmotionType.values()[0], 0.3, "sam", Instant.EPOCH, io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC, new io.casehub.neocortex.cognitive.PadProjection(-0.5, 0.5, 0.2))), List.of(), null);

    private static EmotionRegulationResult parse(String json) throws Exception {
        return EmotionRegulationGenerationPhase.parseResponse(json, ANGRY, true);
    }

    @Test
    void missingRegulatedIntensityIsRecoveredFromEffectivenessNotZero() throws Exception {
        var r = parse("{\"strategy\":\"COGNITIVE_CHANGE\",\"peakOriginalIntensity\":0.8,\"effectiveness\":0.25}");
        assertThat(r.regulatedIntensity()).isCloseTo(0.6, within(1e-9));
        assertThat(r.effectiveness()).isEqualTo(0.25);
    }

    @Test
    void missingEffectivenessIsRecoveredFromRegulatedIntensity() throws Exception {
        var r = parse("{\"strategy\":\"COGNITIVE_CHANGE\",\"peakOriginalIntensity\":0.8,\"regulatedIntensity\":0.4}");
        assertThat(r.effectiveness()).isCloseTo(0.5, within(1e-9));
    }

    @Test
    void missingPeakIsTheAppraisalsStrongestEmotion() throws Exception {
        var r = parse("{\"strategy\":\"COGNITIVE_CHANGE\",\"effectiveness\":0.5}");
        assertThat(r.peakOriginalIntensity()).isEqualTo(0.8);
        assertThat(r.regulatedIntensity()).isCloseTo(0.4, within(1e-9));
    }

    @Test
    void replyWithNeitherOutcomeNumberIsNoRegulation() throws Exception {
        assertThat(parse("{\"strategy\":\"COGNITIVE_CHANGE\",\"peakOriginalIntensity\":0.8}")).isNull();
    }

    @Test
    void completeReplyIsReadAsGiven() throws Exception {
        var r = parse("{\"strategy\":\"COGNITIVE_CHANGE\",\"peakOriginalIntensity\":0.7,"
                      + "\"regulatedIntensity\":0.2,\"effectiveness\":0.6}");
        assertThat(r.peakOriginalIntensity()).isEqualTo(0.7);
        assertThat(r.regulatedIntensity()).isEqualTo(0.2);
        assertThat(r.effectiveness()).isEqualTo(0.6);
    }
}
