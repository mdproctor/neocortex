package io.casehub.neocortex.cognition.appraisal;

import io.casehub.neocortex.cognition.character.EmergentLint;
import io.casehub.neocortex.cognition.usermodel.RelationalTrust;
import io.casehub.neocortex.cognition.usermodel.UserProfile;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.cognitive.HabituationConfig;
import io.casehub.neocortex.cognitive.index.ConflictInterpretation;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.RelationalSchema;
import io.casehub.neocortex.memory.mood.MoodState;
import io.casehub.neocortex.memory.relationship.QualitySignal;
import io.casehub.neocortex.mindmap.AppraisalWeights;
import io.casehub.neocortex.session.testing.StubPipelines;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentSession;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fixes 1–4 on the appraisal prompt (first real-model run, findings 1, 2, 3, 6; report
 * {@code 2026-11-29-where-personality-and-relationship-act.md}).
 */
class LlmAppraisalPromptFixesTest {

    static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    /** A strategy whose model records the system prompt and user message and replies {@code reply}. */
    static final class Recording {
        final List<String> users = new ArrayList<>();
        final List<String> systems = new ArrayList<>();
        final LlmAppraisalStrategy strategy;

        Recording(String reply, boolean relationshipAware) {
            var pipeline = StubPipelines.create(init -> {
                systems.add(init.systemPrompt());
                return new AgentSession() {
                    @Override public Multi<AgentEvent> query(String prompt) {
                        users.add(prompt);
                        return Multi.createFrom().item(new AgentEvent.TextDelta(reply));
                    }

                    @Override public Uni<Void> interrupt() {return Uni.createFrom().voidItem();}

                    @Override public void close(Duration timeout) {}
                };
            });
            strategy = relationshipAware ? new LlmAppraisalStrategy(pipeline, true) : new LlmAppraisalStrategy(pipeline);
        }
    }

    static final String REPLY = """
            {"narrative": "x", "dimensions": {"relevance": 0.6, "conduciveness": -0.4, "controllability": 0.5}}""";

    static AppraisalContext context(List<Drive> drives, List<PersonalityFacet> facets, AppraisalWeights weights,
                                    RelationalSchema schema, PartnerStanding standing) {
        var mood = new MoodState("a", "t", T0, -0.123456789, 0.2, 0.1, "prior", null, null, Map.of());
        return new AppraisalContext("ava", PerceivedSituation.passThrough("Sam dismissed your idea"), drives, weights,
                                    HabituationConfig.defaults(), HabituationState.empty(), mood,
                                    new DispositionAxes("assertive", "flexible", "bold", "autonomous", "confrontational"),
                                    schema, facets, null, null, null, standing);
    }

    // ------------------------------------------------------------------ fix 1

    @Test
    void theSameInputsInAnyInsertionOrderGiveAByteIdenticalPrompt() {
        var d1 = new Drive("curiosity", DriveCategory.BASELINE, 0.123456789012345, "");
        var d2 = new Drive("affiliation", DriveCategory.BASELINE, 0.7200000000000001, "");
        var d3 = new Drive("autonomy", DriveCategory.BASELINE, 1.0 / 3.0, "");
        var f1 = new PersonalityFacet("Hostility", 0.81, null);
        var f2 = new PersonalityFacet("Anxiousness", 0.6666666, "situational [usual 0.62]");
        var a = new Recording(REPLY, false);
        var b = new Recording(REPLY, false);
        a.strategy.appraise(context(List.of(d1, d2, d3), List.of(f1, f2), null, null, null));
        b.strategy.appraise(context(List.of(d3, d1, d2), List.of(f2, f1), null, null, null));
        assertThat(a.users.get(0)).isEqualTo(b.users.get(0));
        assertThat(a.users.get(0)).contains("Drives:\n- affiliation: 0.72\n- autonomy: 0.33\n- curiosity: 0.12\n");
        assertThat(a.users.get(0)).contains("- Anxiousness (0.67)").contains("- Hostility (0.81)");
        assertThat(a.users.get(0).indexOf("Anxiousness")).isLessThan(a.users.get(0).indexOf("Hostility"));
        assertThat(a.users.get(0)).doesNotContainPattern("\\d\\.\\d{3,}");
    }

    // ------------------------------------------------------------------ fix 2

    @Test
    void theAppraisalBiasesBlockIsGoneAndTheFacetsAndAxesStay() {
        var r = new Recording(REPLY, false);
        var weights = new AppraisalWeights(1.5, 0.6, 1.4, 0.6, 1.4);
        r.strategy.appraise(context(List.of(), List.of(new PersonalityFacet("Emotional Lability", 0.9, null)), weights,
                                    null, null));
        String user = r.users.get(0);
        assertThat(user).doesNotContain("Appraisal biases").doesNotContain("Weight urgency")
                        .doesNotContain("fear onset").doesNotContain("internal-standards evaluation");
        assertThat(user).contains("Personality traits:\n- Emotional Lability (0.90)");
        assertThat(user).contains("Disposition:").contains("Risk appetite: bold");
    }

    // ------------------------------------------------------------------ fix 3a

    static PartnerStanding afterBetrayal() {
        var t = RelationalTrust.prior();
        for (int i = 0; i < 5; i++) {t = t.after(QualitySignal.POSITIVE, 0.6, 0.7, ConflictInterpretation.NEUTRAL, T0);}
        t = t.after(QualitySignal.NEGATIVE, 0.85, 0.7, ConflictInterpretation.NEUTRAL, T0);
        t = t.after(QualitySignal.NEGATIVE, 0.35, 0.7, ConflictInterpretation.NEUTRAL, T0);
        var profile = new UserProfile("ava", "sam", "t", "acquaintance", 0.25, 8, 5, 3, 0, T0, T0, null, null, null,
                                      null, null, Map.of(), t);
        return new PartnerStanding("sam", profile, t);
    }

    @Test
    void theRelationshipIsDescribedInGradedTermsNotByARoleWord() {
        var r = new Recording(REPLY, true);
        var standing = afterBetrayal();
        var schema = new RelationalSchema("sam", "threat", standing.trust().signed(), 0.0, 0.0, 0.0, null);
        r.strategy.appraise(context(List.of(), null, null, schema, standing));
        String user = r.users.get(0);
        assertThat(user).contains("Relationship with sam:");
        assertThat(user).doesNotContain("Role").doesNotContain("threat");
        // Trust on the signed scale the relational schema holds (2 × trust − 1), with the band wording.
        assertThat(user).contains(String.format(java.util.Locale.ROOT, "- Trust: %.2f. You are wary of sam.",
                                                standing.trust().signed()));
        // The betrayal is named: a bad exchange from trust above the prior, not yet recovered from.
        assertThat(user).contains("You trusted sam until they betrayed you, and that trust has not come back.");
        assertThat(user).doesNotContain("let you down").doesNotContain("(0 none, 1 complete)");
        // How well known and how warmly held is not shown to the appraisal (it lifted the appraised value of a
        // good act from a distrusted partner back to the no-relationship level; follow-up wording run).
        assertThat(user).doesNotContain("You know sam").doesNotContain("warmth");
        assertThat(EmergentLint.checkSubModelPrompt("appraisal", user, null).findings()).isEmpty();
        assertThat(r.systems.get(0)).doesNotContain("The role");
    }

    /**
     * The block is the wording measured, on one small model, to lower the appraised value of a repair act from a
     * partner who betrayed the character (follow-up wording run, cell x2: conduciveness 0.34 against 0.62 with no
     * block, n = 5 each), at the state it was measured on.
     */
    @Test
    void atTheMeasuredStateTheBlockIsTheMeasuredWording() {
        var r = new Recording(REPLY, true);
        var t = new RelationalTrust(0.27, 0.57, 9, T0, 0.62);
        var profile = new UserProfile("ava", "sam", "t", "acquaintance", 0.24, 9, 6, 3, 0, T0, T0, null, null, null,
                                      null, null, Map.of(), t);
        var schema = new RelationalSchema("sam", "threat", t.signed(), 0.0, 0.0, 0.0, null);
        r.strategy.appraise(context(List.of(), null, null, schema, new PartnerStanding("sam", profile, t)));
        String user = r.users.get(0);
        String block = user.substring(user.indexOf("Relationship with sam:"));
        int end = block.indexOf("\n\n");
        if (end >= 0) {block = block.substring(0, end);}
        assertThat(block).isEqualTo("Relationship with sam:\n"
                                    + "- Trust: -0.46. You are wary of sam. You trusted sam until they betrayed you, "
                                    + "and that trust has not come back.\n"
                                    + "- Intimacy: 0.00\n"
                                    + "- Utility: 0.00");
    }

    @Test
    void withOnlyTheSchemaTheTrustIsDescribedFromItsValue() {
        var r = new Recording(REPLY, false);
        r.strategy.appraise(context(List.of(), null, null, new RelationalSchema("penelope", "prey", 0.1, 0.0, 0.9, 0.0,
                                                                               "She inherited everything you built."), null));
        String user = r.users.get(0);
        assertThat(user).doesNotContain("prey").doesNotContain("Role");
        assertThat(user).contains("- Trust: 0.10. You are unsure how far penelope can be trusted.");
        assertThat(user).contains("She inherited everything you built.");
    }

    // ------------------------------------------------------------------ fix 3b (declaration)

    @Test
    void onlyARelationshipAwareStrategyWithTheBlockPresentDeclaresThatItReadTheRelationship() {
        var standing = afterBetrayal();
        var schema = new RelationalSchema("sam", "threat", standing.trust().signed(), 0.0, 0.0, 0.0, null);
        var withBlock = context(List.of(), null, null, schema, standing);
        var withoutBlock = context(List.of(), null, null, null, null);
        assertThat(new Recording(REPLY, true).strategy.readsRelationship(withBlock)).isTrue();
        assertThat(new Recording(REPLY, true).strategy.readsRelationship(withoutBlock)).isFalse();
        assertThat(new Recording(REPLY, false).strategy.readsRelationship(withBlock)).isFalse();
        AppraisalStrategy scripted = c -> AppraisalResult.empty();
        assertThat(scripted.readsRelationship(withBlock)).isFalse();
    }

    // ------------------------------------------------------------------ fix 4 (parse)

    @Test
    void thePromptAsksWhetherTheOutcomeIsStillToComeAndTheReplyIsReadTolerantly() {
        var past = new Recording("""
                {"narrative": "gone", "dimensions": {"relevance": 0.9, "conduciveness": -0.85,
                  "controllability": 0.05, "urgency": 0.3, "still-to-come": 0.05}}""", false);
        var result = past.strategy.appraise(context(List.of(), null, null, null, null));
        assertThat(past.systems.get(0)).contains("\"still-to-come\"");
        assertThat(result.secDimensions()).containsEntry(SecDimensions.STILL_TO_COME, 0.05);
        assertThat(result.emotions()).extracting("type").contains(EmotionType.DISTRESS).doesNotContain(EmotionType.FEAR);

        // absent (older replies, scripted models) and non-numeric: as before the check existed
        for (var reply : new String[]{
                "{\"dimensions\": {\"relevance\": 0.9, \"conduciveness\": -0.85, \"controllability\": 0.05}}",
                "{\"dimensions\": {\"relevance\": 0.9, \"conduciveness\": -0.85, \"controllability\": 0.05, \"still-to-come\": \"soon\"}}"}) {
            var r = new Recording(reply, false).strategy.appraise(context(List.of(), null, null, null, null));
            assertThat(r.secDimensions()).doesNotContainKey(SecDimensions.STILL_TO_COME);
            assertThat(r.emotions()).extracting("type").contains(EmotionType.FEAR);
        }
    }

    // ------------------------------------------------------------------ origin tags and the system prompt

    // A facet's origin that is only a provenance tag ("eidos") is not a description of the trait and is
    // not printed; a real description (several words, e.g. the situational marker) still is.
    @Test
    void aFacetOriginThatIsOnlyATagIsNotPrinted() {
        var r = new Recording(REPLY, false);
        r.strategy.appraise(context(List.of(), List.of(new PersonalityFacet("Hostility", 0.81, "eidos"),
                                                       new PersonalityFacet("Anxiousness", 0.7, "situational [usual 0.62]"),
                                                       new PersonalityFacet("Callousness", 0.6, " ")),
                                    null, null, null));
        String user = r.users.get(0);
        assertThat(user).containsPattern("- Hostility \\(0\\.81\\)(\\n|$)").doesNotContain("eidos");
        assertThat(user).contains("- Anxiousness (0.70): situational [usual 0.62]");
        assertThat(user).containsPattern("- Callousness \\(0\\.60\\)(\\n|$)");
    }

    // The system prompt describes the relationship block as it is shown: signed trust with a sentence, an
    // unrecovered betrayal, intimacy, utility and a description; how well the other is known and how close
    // the character feels are not shown (follow-up of the where-it-acts report).
    @Test
    void theSystemPromptDescribesTheRelationshipBlockAsShown() {
        var r = new Recording(REPLY, true);
        r.strategy.appraise(context(List.of(), List.of(), null, null, afterBetrayal()));
        String system = r.systems.get(0);
        assertThat(system).doesNotContain("how well they know them").doesNotContain("how close they feel");
        assertThat(system).contains("intimacy").contains("utility").contains("betrayal");
        assertThat(system).doesNotContain("grounding descriptions");
    }
}
