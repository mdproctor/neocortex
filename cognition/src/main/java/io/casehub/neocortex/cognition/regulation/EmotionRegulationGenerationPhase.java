package io.casehub.neocortex.cognition.regulation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.neocortex.cognition.appraisal.AppraisalResult;
import io.casehub.neocortex.cognition.coping.CopingStrategy;
import io.casehub.neocortex.cognition.core.CognitionTickContext;
import io.casehub.neocortex.cognition.drive.DriveAxis;
import io.casehub.neocortex.cognition.prompt.observation.RegulationTracker;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.cognitive.index.RegulationDefaults;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentSessionInit;
import io.casehub.platform.agent.session.SessionPipeline;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Asks a sub-model to choose and describe an emotion regulation strategy after appraisal.
 *
 * <p>The prompt text carries no citations (a model does not need one to follow a rule, and an
 * unsupported one is a false statement in the prompt; {@code PromptCitationTest} checks this). The
 * sources behind the rules, as classified in {@code docs/research/2026-11-29-citation-audit.md}:
 * <ul>
 *   <li>The five strategies of the process model: Gross 1998 (not checked against the source).</li>
 *   <li>The social strategies: Zaki &amp; Williams 2013 (not checked).</li>
 *   <li>High intensity favours distraction, low-to-moderate intensity favours reappraisal: Petter et
 *       al. 2025, <i>Emotion</i> 25(5) (supported); Sheppes et al. 2011 (supported).</li>
 *   <li>Personality preferences (neuroticism → response modulation, openness → cognitive change,
 *       conscientiousness → situation selection): design choice. Petter et al. 2025 models choice by
 *       intensity, not personality, and does not support these rules.</li>
 *   <li>Cognitive load constraining the choice: design choice.</li>
 *   <li>Personality-derived regulation capacities: Barańczuk 2019 (record confirmed; the correlations
 *       not checked).</li>
 *   <li>Temporal staging: Gross 2015 extended process model (not checked).</li>
 *   <li>Shame compounding and serial regulation fatigue: design choice. Gross &amp; John 2003 concerns
 *       habitual reappraisal and suppression, not shame, and does not support it.</li>
 *   <li>Avoidant withdrawal from shame (compass of shame): Nathanson 1992 (not checked).</li>
 *   <li>Pure suppression leaving the self-evaluation unaddressed: partly Webb, Miles &amp; Sheeran 2012
 *       (suppressing the experience of emotion was ineffective, d = −0.04; suppressing its expression
 *       worked, d = 0.32); the reading for self-evaluation is a design choice.</li>
 * </ul>
 */
public class EmotionRegulationGenerationPhase {

    private static final Logger LOG = Logger.getLogger(EmotionRegulationGenerationPhase.class.getName());
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String SOCIAL_STRATEGIES_PROMPT = """
                                        Social regulation strategies:
                                        
                                        6. SOCIAL_SUPPORT_SEEKING — Seek comfort, reassurance, or advice from \
                                        a specific person present. Intrinsic: regulates YOUR emotions through \
                                        social connection. Produces a goal to approach the target agent.
                                        7. SOCIAL_SHARING — Share your emotional experience with another person \
                                        for relief through disclosure. Intrinsic. Not advice-seeking.
                                        8. SOCIAL_WITHDRAWAL — Remove yourself from social interaction to \
                                        self-regulate alone. Intrinsic. Produces an avoidance goal.
                                        9. CO_REGULATION — Actively comfort or soothe a person you observe \
                                        to be in distress. Extrinsic: regulates THEIR emotions.
                                        10. DELIBERATE_PROVOCATION — Intentionally provoke an emotional response \
                                        in another person for strategic purposes. Extrinsic. Rare.
                                        
                                        For social strategies (6-10), set targetAgentId to one of the available \
                                        agents listed in the context. For non-social strategies (1-5), set \
                                        targetAgentId to null.
                                        
                                        """;

    static final String SYSTEM_PROMPT = """
                                        You are a character's emotion regulation system — the part that decides \
                                        whether and how to regulate emotional responses after appraisal.

                                        The five regulation strategies (process model):

                                        1. SITUATION_SELECTION — Avoid or approach situations likely to trigger \
                                        specific emotions. Environmental strategy: produces a goal directive.
                                        2. SITUATION_MODIFICATION — Change an existing situation to alter its \
                                        emotional impact. Environmental strategy: produces a goal directive.
                                        3. ATTENTIONAL_DEPLOYMENT — Redirect attention away from (distraction) \
                                        or toward (concentration) emotional aspects. Internal strategy.
                                        4. COGNITIVE_CHANGE — Reappraise the meaning of the situation to change \
                                        its emotional impact. Internal strategy.
                                        5. RESPONSE_MODULATION — Suppress or amplify the emotional expression \
                                        after it has been generated. Internal strategy.

                                        """ + SOCIAL_STRATEGIES_PROMPT + """
                                        Strategy selection factors:
                                        - High intensity emotions favor ATTENTIONAL_DEPLOYMENT (distraction) \
                                        because cognitive resources are overwhelmed
                                        - Low-to-moderate intensity favors COGNITIVE_CHANGE (reappraisal) \
                                        because it requires cognitive capacity
                                        - Personality shapes preference: high neuroticism → more RESPONSE_MODULATION, \
                                        high openness → more COGNITIVE_CHANGE, high conscientiousness → more SITUATION_SELECTION
                                        - Cognitive load constrains strategy: HIGH load → prefer ATTENTIONAL_DEPLOYMENT \
                                        or RESPONSE_MODULATION (low cognitive cost); LOW load → COGNITIVE_CHANGE \
                                        or SITUATION_SELECTION are viable (require deliberation)
                                        
                                        Respond with JSON only:
                                        {
                                          "strategy": "STRATEGY_NAME",
                                          "targetEmotions": ["emotion1"],
                                          "targetDrives": ["drive1"],
                                          "peakOriginalIntensity": 0.85,
                                          "regulatedIntensity": 0.4,
                                          "effectiveness": 0.6,
                                          "narrative": "Second-person present-tense description of the regulation",
                                          "regulationAxis": "AXIS_NAME or null",
                                          "environmentalDirective": "directive text or null",
                                          "targetAgentId": "agent-id or null"
                                        }
                                        
                                        Rules:
                                        - regulationAxis and environmentalDirective are REQUIRED for SITUATION_SELECTION \
                                        and SITUATION_MODIFICATION, null for all others
                                        - regulationAxis must be one of: CURIOSITY, COMPETENCE, AFFILIATION, AUTONOMY
                                        - targetAgentId is REQUIRED for social strategies (6-10), null for intrapersonal (1-5)
                                        - narrative should be vivid, second-person, present tense ("You feel the pull...")
                                        - effectiveness is 0.0-1.0 (how much the regulation reduces emotional intensity)
                                        - regulatedIntensity = peakOriginalIntensity * (1 - effectiveness)""";

    private final @Nullable SessionPipeline sessionPipeline;
    private final @Nullable CognitiveLoadEstimator loadEstimator;
    private final boolean socialRegulationEnabled;

    public EmotionRegulationGenerationPhase(@Nullable SessionPipeline sessionPipeline) {
        this(sessionPipeline, null);
    }

    public EmotionRegulationGenerationPhase(@Nullable SessionPipeline sessionPipeline,
                                             @Nullable CognitiveLoadEstimator loadEstimator) {
        this.sessionPipeline = sessionPipeline;
        this.loadEstimator = loadEstimator;
        this.socialRegulationEnabled = socialRegulationEnabled();
    }

    /** Property that turns social regulation strategies (seeking support, venting) on or off. */
    public static final String SOCIAL_REGULATION_PROPERTY = "casehub.cognition.regulation.social.enabled";
    /** Former application-specific name of {@link #SOCIAL_REGULATION_PROPERTY}; still read as a fallback. */
    @Deprecated
    static final String LEGACY_SOCIAL_REGULATION_PROPERTY = "manor.regulation.social.enabled";

    static boolean socialRegulationEnabled() {
        var config = ConfigProvider.getConfig();
        return config.getOptionalValue(SOCIAL_REGULATION_PROPERTY, Boolean.class)
                     .or(() -> config.getOptionalValue(LEGACY_SOCIAL_REGULATION_PROPERTY, Boolean.class))
                     .orElse(true);
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                       AppraisalResult appraisal,
                                                       List<EmotionRegulationResult> history) {
        return generate(context, appraisal, history, 1.0, 0.0);
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                       AppraisalResult appraisal,
                                                       List<EmotionRegulationResult> history,
                                                       double regulationEffort) {
        return generate(context, appraisal, history, regulationEffort, 0.0);
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                       AppraisalResult appraisal,
                                                       List<EmotionRegulationResult> history,
                                                       double regulationEffort,
                                                       double regulationFatigue) {
        return generate(context, appraisal, history, regulationEffort, regulationFatigue, null);
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                       AppraisalResult appraisal,
                                                       List<EmotionRegulationResult> history,
                                                       double regulationEffort,
                                                       double regulationFatigue,
                                                       @Nullable StrategyFailureSignal failureSignal) {
        return generate(context, appraisal, history, regulationEffort, regulationFatigue, failureSignal, null);
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                       AppraisalResult appraisal,
                                                       List<EmotionRegulationResult> history,
                                                       double regulationEffort,
                                                       double regulationFatigue,
                                                       @Nullable StrategyFailureSignal failureSignal,
                                                       @Nullable EmotionRegulationStrategy pinnedStrategy) {
        if (sessionPipeline == null) return null;

        try {
            String response = invokeLlm(context, appraisal, history, regulationEffort,
                    regulationFatigue, failureSignal, pinnedStrategy);
            if (response == null) return null;
            return parseResponse(response, appraisal);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Emotion regulation generation failed", e);
            return null;
        }
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                      AppraisalResult appraisal,
                                                      List<EmotionRegulationResult> history,
                                                      double regulationEffort,
                                                      double regulationFatigue,
                                                      @Nullable StrategyFailureSignal failureSignal,
                                                      @Nullable EmotionRegulationStrategy pinnedStrategy,
                                                      @Nullable DispositionAxes axes,
                                                      @Nullable EmotionType dominantEmotionType) {
        if (sessionPipeline == null) {return null;}
        try {
            String response = invokeLlm(context, appraisal, history, regulationEffort,
                                        regulationFatigue, failureSignal, pinnedStrategy, axes, dominantEmotionType);
            if (response == null) {return null;}
            return parseResponse(response, appraisal);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Emotion regulation generation failed", e);
            return null;
        }
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                      AppraisalResult appraisal,
                                                      List<EmotionRegulationResult> history,
                                                      double regulationEffort,
                                                      double regulationFatigue,
                                                      @Nullable StrategyFailureSignal failureSignal,
                                                      @Nullable EmotionRegulationStrategy pinnedStrategy,
                                                      @Nullable DispositionAxes axes,
                                                      @Nullable EmotionType dominantEmotionType,
                                                      @Nullable RegulationDefaults regulationDefaults,
                                                      @Nullable ShameContext shameContext) {
        return generate(context, appraisal, history, regulationEffort, regulationFatigue,
                failureSignal, pinnedStrategy, axes, dominantEmotionType, regulationDefaults,
                shameContext, null);
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                      AppraisalResult appraisal,
                                                      List<EmotionRegulationResult> history,
                                                      double regulationEffort,
                                                      double regulationFatigue,
                                                      @Nullable StrategyFailureSignal failureSignal,
                                                      @Nullable EmotionRegulationStrategy pinnedStrategy,
                                                      @Nullable DispositionAxes axes,
                                                      @Nullable EmotionType dominantEmotionType,
                                                      @Nullable RegulationDefaults regulationDefaults,
                                                      @Nullable ShameContext shameContext,
                                                      @Nullable String situationContext) {
        if (sessionPipeline == null) return null;
        var effectiveStrategy = pinnedStrategy;
        if (shameContext != null && shameContext.isSurfaceLevel()) {
            effectiveStrategy = EmotionRegulationStrategy.RESPONSE_MODULATION;
        }
        try {
            String response = invokeLlm(context, appraisal, history, regulationEffort,
                    regulationFatigue, failureSignal, effectiveStrategy, axes, dominantEmotionType,
                    regulationDefaults, shameContext, situationContext);
            if (response == null) return null;
            return parseResponse(response, appraisal);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Emotion regulation generation failed", e);
            return null;
        }
    }

    public @Nullable EmotionRegulationResult generate(CognitionTickContext context,
                                                      AppraisalResult appraisal,
                                                      List<EmotionRegulationResult> history,
                                                      double regulationEffort,
                                                      double regulationFatigue,
                                                      @Nullable StrategyFailureSignal failureSignal,
                                                      @Nullable EmotionRegulationStrategy pinnedStrategy,
                                                      @Nullable DispositionAxes axes,
                                                      @Nullable EmotionType dominantEmotionType,
                                                      @Nullable RegulationDefaults regulationDefaults,
                                                      @Nullable ShameContext shameContext,
                                                      @Nullable String situationContext,
                                                      @Nullable Map<String, RegulationTracker.TrajectoryResult> distressTrajectories) {
        if (sessionPipeline == null) return null;
        var effectiveStrategy = pinnedStrategy;
        if (shameContext != null && shameContext.isSurfaceLevel()) {
            effectiveStrategy = EmotionRegulationStrategy.RESPONSE_MODULATION;
        }
        try {
            String response = invokeLlm(context, appraisal, history, regulationEffort,
                    regulationFatigue, failureSignal, effectiveStrategy, axes, dominantEmotionType,
                    regulationDefaults, shameContext, situationContext, distressTrajectories);
            if (response == null) return null;
            return parseResponse(response, appraisal);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Emotion regulation generation failed", e);
            return null;
        }
    }

    public @Nullable EmotionRegulationResult generateForCoping(CognitionTickContext context,
                                                               AppraisalResult appraisal,
                                                               List<EmotionRegulationResult> history,
                                                               double regulationEffort,
                                                               double regulationFatigue,
                                                               CopingStrategy copingStrategy,
                                                               EmotionRegulationStrategy regulationTarget,
                                                               String reinterpretedNarrative) {
        if (sessionPipeline == null) {return null;}
        try {
            String response = invokeLlmForCoping(context, appraisal, history, regulationEffort,
                                                 regulationFatigue, copingStrategy, regulationTarget, reinterpretedNarrative);
            if (response == null) {return null;}
            return parseResponse(response, appraisal);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Coping-routed regulation generation failed", e);
            return null;
        }
    }


    private String systemPrompt() {
        if (socialRegulationEnabled) return SYSTEM_PROMPT;
        return SYSTEM_PROMPT.replace(SOCIAL_STRATEGIES_PROMPT, "")
                .replace("- targetAgentId is REQUIRED for social strategies (6-10), null for intrapersonal (1-5)",
                        "- Social regulation is disabled; choose only strategies 1-5 and set targetAgentId to null");
    }

    private String invokeLlm(CognitionTickContext context, AppraisalResult appraisal,
                              List<EmotionRegulationResult> history, double regulationEffort,
                              double regulationFatigue,
                              @Nullable StrategyFailureSignal failureSignal,
                              @Nullable EmotionRegulationStrategy pinnedStrategy) {
        var session = sessionPipeline.openSession("emotion-regulation-" + context.agentId(), AgentSessionInit.of(systemPrompt()));
        var loadEstimate = (loadEstimator != null)
                ? loadEstimator.estimate(context.agentId(), context.tenantId())
                : null;
        var userMessage = buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                regulationFatigue, failureSignal, pinnedStrategy);
        var responseText = new StringBuilder();
        session.query(userMessage).subscribe().asStream()
                .filter(e -> e instanceof AgentEvent.TextDelta)
                .map(e -> ((AgentEvent.TextDelta) e).text())
                .forEach(responseText::append);
        return responseText.isEmpty() ? null : responseText.toString();
    }

    private String invokeLlm(CognitionTickContext context, AppraisalResult appraisal,
                             List<EmotionRegulationResult> history, double regulationEffort,
                             double regulationFatigue,
                             @Nullable StrategyFailureSignal failureSignal,
                             @Nullable EmotionRegulationStrategy pinnedStrategy,
                             @Nullable DispositionAxes axes,
                             @Nullable EmotionType dominantEmotionType) {
        var session = sessionPipeline.openSession("emotion-regulation-" + context.agentId(), AgentSessionInit.of(systemPrompt()));
        var loadEstimate = (loadEstimator != null)
                           ? loadEstimator.estimate(context.agentId(), context.tenantId())
                           : null;
        var userMessage = buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                                           regulationFatigue, failureSignal, pinnedStrategy, axes, dominantEmotionType);
        var responseText = new StringBuilder();
        session.query(userMessage).subscribe().asStream()
               .filter(e -> e instanceof AgentEvent.TextDelta)
               .map(e -> ((AgentEvent.TextDelta) e).text())
               .forEach(responseText::append);
        return responseText.isEmpty() ? null : responseText.toString();
    }

    private String invokeLlm(CognitionTickContext context, AppraisalResult appraisal,
                             List<EmotionRegulationResult> history, double regulationEffort,
                             double regulationFatigue,
                             @Nullable StrategyFailureSignal failureSignal,
                             @Nullable EmotionRegulationStrategy pinnedStrategy,
                             @Nullable DispositionAxes axes,
                             @Nullable EmotionType dominantEmotionType,
                             @Nullable RegulationDefaults regulationDefaults,
                             @Nullable ShameContext shameContext) {
        var session = sessionPipeline.openSession("emotion-regulation-" + context.agentId(), AgentSessionInit.of(systemPrompt()));
        var loadEstimate = (loadEstimator != null)
                           ? loadEstimator.estimate(context.agentId(), context.tenantId())
                           : null;
        var userMessage = buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                                           regulationFatigue, failureSignal, pinnedStrategy, axes,
                                           dominantEmotionType, regulationDefaults, shameContext, null);
        var responseText = new StringBuilder();
        session.query(userMessage).subscribe().asStream()
               .filter(e -> e instanceof AgentEvent.TextDelta)
               .map(e -> ((AgentEvent.TextDelta) e).text())
               .forEach(responseText::append);
        return responseText.isEmpty() ? null : responseText.toString();
    }

    private String invokeLlm(CognitionTickContext context, AppraisalResult appraisal,
                             List<EmotionRegulationResult> history, double regulationEffort,
                             double regulationFatigue,
                             @Nullable StrategyFailureSignal failureSignal,
                             @Nullable EmotionRegulationStrategy pinnedStrategy,
                             @Nullable DispositionAxes axes,
                             @Nullable EmotionType dominantEmotionType,
                             @Nullable RegulationDefaults regulationDefaults,
                             @Nullable ShameContext shameContext,
                             @Nullable String situationContext) {
        var session = sessionPipeline.openSession("emotion-regulation-" + context.agentId(), AgentSessionInit.of(systemPrompt()));
        var loadEstimate = (loadEstimator != null)
                           ? loadEstimator.estimate(context.agentId(), context.tenantId())
                           : null;
        var userMessage = buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                                           regulationFatigue, failureSignal, pinnedStrategy, axes,
                                           dominantEmotionType, regulationDefaults, shameContext,
                                           situationContext);
        var responseText = new StringBuilder();
        session.query(userMessage).subscribe().asStream()
               .filter(e -> e instanceof AgentEvent.TextDelta)
               .map(e -> ((AgentEvent.TextDelta) e).text())
               .forEach(responseText::append);
        return responseText.isEmpty() ? null : responseText.toString();
    }

    private String invokeLlm(CognitionTickContext context, AppraisalResult appraisal,
                             List<EmotionRegulationResult> history, double regulationEffort,
                             double regulationFatigue,
                             @Nullable StrategyFailureSignal failureSignal,
                             @Nullable EmotionRegulationStrategy pinnedStrategy,
                             @Nullable DispositionAxes axes,
                             @Nullable EmotionType dominantEmotionType,
                             @Nullable RegulationDefaults regulationDefaults,
                             @Nullable ShameContext shameContext,
                             @Nullable String situationContext,
                             @Nullable Map<String, RegulationTracker.TrajectoryResult> distressTrajectories) {
        var session = sessionPipeline.openSession("emotion-regulation-" + context.agentId(), AgentSessionInit.of(systemPrompt()));
        var loadEstimate = (loadEstimator != null)
                           ? loadEstimator.estimate(context.agentId(), context.tenantId())
                           : null;
        var userMessage = buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                                           regulationFatigue, failureSignal, pinnedStrategy, axes,
                                           dominantEmotionType, regulationDefaults, shameContext,
                                           situationContext, distressTrajectories);
        var responseText = new StringBuilder();
        session.query(userMessage).subscribe().asStream()
               .filter(e -> e instanceof AgentEvent.TextDelta)
               .map(e -> ((AgentEvent.TextDelta) e).text())
               .forEach(responseText::append);
        return responseText.isEmpty() ? null : responseText.toString();
    }

    private String invokeLlmForCoping(CognitionTickContext context, AppraisalResult appraisal,
                                      List<EmotionRegulationResult> history, double regulationEffort,
                                      double regulationFatigue,
                                      CopingStrategy copingStrategy,
                                      EmotionRegulationStrategy regulationTarget,
                                      String reinterpretedNarrative) {
        var session = sessionPipeline.openSession("emotion-regulation-" + context.agentId(), AgentSessionInit.of(systemPrompt()));
        var loadEstimate = (loadEstimator != null)
                           ? loadEstimator.estimate(context.agentId(), context.tenantId())
                           : null;
        var userMessage = buildCopingAwareMessage(context, appraisal, history, regulationEffort, loadEstimate,
                                                  regulationFatigue, copingStrategy, regulationTarget, reinterpretedNarrative);
        var responseText = new StringBuilder();
        session.query(userMessage).subscribe().asStream()
               .filter(e -> e instanceof AgentEvent.TextDelta)
               .map(e -> ((AgentEvent.TextDelta) e).text())
               .forEach(responseText::append);
        return responseText.isEmpty() ? null : responseText.toString();
    }


    static String buildUserMessage(CognitionTickContext context, AppraisalResult appraisal,
                                     List<EmotionRegulationResult> history, double regulationEffort,
                                     @Nullable CognitiveLoadEstimate loadEstimate,
                                     double regulationFatigue,
                                     @Nullable StrategyFailureSignal failureSignal) {
        return buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                regulationFatigue, failureSignal, null);
    }

    static String buildUserMessage(CognitionTickContext context, AppraisalResult appraisal,
                                   List<EmotionRegulationResult> history, double regulationEffort,
                                   @Nullable CognitiveLoadEstimate loadEstimate,
                                   double regulationFatigue,
                                   @Nullable StrategyFailureSignal failureSignal,
                                   @Nullable EmotionRegulationStrategy pinnedStrategy) {return buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate, regulationFatigue, failureSignal, pinnedStrategy, null, null, null, null, null);}

    static String buildUserMessage(CognitionTickContext context, AppraisalResult appraisal,
                                   List<EmotionRegulationResult> history, double regulationEffort,
                                   @Nullable CognitiveLoadEstimate loadEstimate,
                                   double regulationFatigue,
                                   @Nullable StrategyFailureSignal failureSignal,
                                   @Nullable EmotionRegulationStrategy pinnedStrategy,
                                   @Nullable DispositionAxes axes,
                                   @Nullable EmotionType dominantEmotionType) {
        return buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                regulationFatigue, failureSignal, pinnedStrategy, axes, dominantEmotionType, null, null, null);
    }

    static String buildUserMessage(CognitionTickContext context, AppraisalResult appraisal,
                                   List<EmotionRegulationResult> history, double regulationEffort,
                                   @Nullable CognitiveLoadEstimate loadEstimate,
                                   double regulationFatigue,
                                   @Nullable StrategyFailureSignal failureSignal,
                                   @Nullable EmotionRegulationStrategy pinnedStrategy,
                                   @Nullable DispositionAxes axes,
                                   @Nullable EmotionType dominantEmotionType,
                                   @Nullable RegulationDefaults regulationDefaults,
                                   @Nullable ShameContext shameContext,
                                   @Nullable String situationContext) {
        return buildUserMessage(context, appraisal, history, regulationEffort, loadEstimate,
                                regulationFatigue, failureSignal, pinnedStrategy, axes, dominantEmotionType,
                                regulationDefaults, shameContext, situationContext, null);
    }

    static String buildUserMessage(CognitionTickContext context, AppraisalResult appraisal,
                                   List<EmotionRegulationResult> history, double regulationEffort,
                                   @Nullable CognitiveLoadEstimate loadEstimate,
                                   double regulationFatigue,
                                   @Nullable StrategyFailureSignal failureSignal,
                                   @Nullable EmotionRegulationStrategy pinnedStrategy,
                                   @Nullable DispositionAxes axes,
                                   @Nullable EmotionType dominantEmotionType,
                                   @Nullable RegulationDefaults regulationDefaults,
                                   @Nullable ShameContext shameContext,
                                   @Nullable String situationContext,
                                   @Nullable Map<String, RegulationTracker.TrajectoryResult> distressTrajectories) {
        var sb = new StringBuilder();

        if (pinnedStrategy != null) {
            sb.append("Strategy: ").append(pinnedStrategy.name())
              .append(" (personality-derived — generate the embodied experience for this strategy)\n\n");
        }

        sb.append("Regulation effort: ").append(String.format("%.2f", regulationEffort))
          .append(" (0=negligible, 1=maximum urgency)\n\n");

        if (regulationFatigue > 0.7) {
            sb.append("Your reappraisal capacity is depleted. Trying to reframe the situation ")
              .append("no longer works — the cognitive effort required for COGNITIVE_CHANGE has ")
              .append("run dry. SITUATION_SELECTION requires environmental assessment you can't ")
              .append("sustain. Only ATTENTIONAL_DEPLOYMENT remains as a regulation tool — ")
              .append("shifting your focus is reflexive and doesn't require the cognitive ")
              .append("resources you've exhausted. You MUST choose ATTENTIONAL_DEPLOYMENT.\n\n");
        } else if (regulationFatigue > 0.5) {
            sb.append("Your reappraisal capacity is running low. COGNITIVE_CHANGE requires ")
              .append("deliberate effort to find alternative interpretations — each attempt is ")
              .append("slower and less convincing than the last. You can still try, but the ")
              .append("cognitive work feels heavy. ATTENTIONAL_DEPLOYMENT and ")
              .append("RESPONSE_MODULATION require less effort.\n\n");
        } else if (regulationFatigue > 0.01) {
            sb.append("Regulation fatigue: ").append(String.format("%.0f%%", regulationFatigue * 100))
              .append(" — repeated regulation is depleting capacity\n\n");
        }

        if (loadEstimate != null) {
            sb.append("Cognitive load: ").append(loadEstimate.level().name())
              .append(" (drives=").append(loadEstimate.activeDrives())
              .append(", goals=").append(loadEstimate.activeGoals())
              .append(", ToM targets=").append(loadEstimate.mentalModelTargets())
              .append(")\n\n");
            if (loadEstimate.level() == CognitiveLoadLevel.HIGH) {
                sb.append("Under HIGH cognitive load, you cannot hold the multi-step reasoning ")
                  .append("chain needed for COGNITIVE_CHANGE or the environmental assessment ")
                  .append("needed for SITUATION_SELECTION/MODIFICATION. These strategies require ")
                  .append("deliberation you don't have capacity for right now. Only ")
                  .append("ATTENTIONAL_DEPLOYMENT (automatic attention shift) and ")
                  .append("RESPONSE_MODULATION (expression control) are executable — they're ")
                  .append("reflexive, not deliberative. You MUST choose one of these two.\n\n");
            }
        }

        if (failureSignal != null) {
            if (failureSignal.breakthrough()) {
                sb.append("⚠ BREAKTHROUGH: ").append(failureSignal.failingStrategy().name())
                  .append(" has failed entirely — effectiveness dropped to ")
                  .append(String.format("%.2f", failureSignal.currentEffectiveness()))
                  .append(". The held-back emotion is breaking through. Choose a different strategy.\n\n");
            } else {
                sb.append("⚠ STRATEGY FAILING: ").append(failureSignal.failingStrategy().name())
                  .append(" effectiveness declined from ")
                  .append(String.format("%.2f", failureSignal.initialEffectiveness()))
                  .append(" to ").append(String.format("%.2f", failureSignal.currentEffectiveness()))
                  .append(" over ").append(failureSignal.consecutiveDeclines())
                  .append(" ticks. Consider switching strategies.\n\n");
            }
        }

        if (pinnedStrategy == null && axes != null) {
            sb.append("Personality disposition (predictor did not pin a strategy — use these to ")
              .append("select a personality-congruent regulation):\n")
              .append("  conflict-mode: ").append(axes.conflictMode()).append("\n")
              .append("  social-orient: ").append(axes.socialOrient()).append("\n")
              .append("  risk-appetite: ").append(axes.riskAppetite()).append("\n")
              .append("  autonomy: ").append(axes.autonomy()).append("\n")
              .append("  rule-following: ").append(axes.ruleFollowing()).append("\n\n");
        }

        if (pinnedStrategy == null && regulationDefaults != null) {
            sb.append("Regulation capacities (personality-derived):\n")
              .append("  reappraisal: ").append(capacityLabel(regulationDefaults.reappraisalCapacity()))
              .append(" (").append(String.format("%.2f", regulationDefaults.reappraisalCapacity())).append(")\n")
              .append("  suppression: ").append(capacityLabel(regulationDefaults.suppressionCapacity()))
              .append(" (").append(String.format("%.2f", regulationDefaults.suppressionCapacity())).append(")\n")
              .append("  redirect tendency: ").append(capacityLabel(regulationDefaults.redirectTendency()))
              .append(" (").append(String.format("%.2f", regulationDefaults.redirectTendency())).append(")\n\n");
        }

        if (pinnedStrategy == null && regulationDefaults != null) {
            double reap = regulationDefaults.reappraisalCapacity();
            double supp = regulationDefaults.suppressionCapacity();
            double redir = regulationDefaults.redirectTendency();
            boolean isControllableNegLocal = dominantEmotionType != null
                    && RegulationStrategyPredictor.emotionCategory(dominantEmotionType)
                            == RegulationStrategyPredictor.EmotionCategory.CONTROLLABLE_NEGATIVE;
            boolean temporalStagingApplies = isControllableNegLocal && reap >= 0.40;
            if (!temporalStagingApplies) {
                double max = Math.max(reap, Math.max(supp, redir));
                boolean tied = (max == reap && max == supp)
                            || (max == reap && max == redir)
                            || (max == supp && max == redir);
                if (!tied && max >= 0.6) {
                    if (max == supp) {
                        sb.append("Your instinct is to control the outward expression. You feel the ")
                          .append("emotion fully inside but your face stays steady, your voice stays ")
                          .append("level. You manage the display, not the feeling. Choose ")
                          .append("RESPONSE_MODULATION.\n\n");
                    } else if (max == reap) {
                        sb.append("Your instinct is to step back and reframe. You search for an ")
                          .append("alternative interpretation — why might this not mean what it first ")
                          .append("seemed? The reappraisal comes naturally. Choose COGNITIVE_CHANGE.\n\n");
                    } else {
                        sb.append("Your instinct is to shift what you're focusing on. Not to leave, ")
                          .append("not to suppress — but to redirect attention away from the triggering ")
                          .append("stimulus. Choose ATTENTIONAL_DEPLOYMENT.\n\n");
                    }
                }
            }
        }

        if (pinnedStrategy == null && context.regulationContext() != null
                && context.regulationContext().interactingAgents() != null
                && !context.regulationContext().interactingAgents().isEmpty()) {
            sb.append("Available agents: ")
              .append(String.join(", ", context.regulationContext().interactingAgents()))
              .append("\n");
            if (regulationDefaults != null) {
                sb.append("Social regulation tendency: ")
                  .append(capacityLabel(regulationDefaults.socialRegulationTendency()))
                  .append(" (").append(String.format("%.2f", regulationDefaults.socialRegulationTendency()))
                  .append(")\n");
            }
            if (distressTrajectories != null && !distressTrajectories.isEmpty()) {
                sb.append("Distress trajectories (for extrinsic regulation — co-regulation or provocation):\n");
                for (var agentId : context.regulationContext().interactingAgents()) {
                    var trajectory = distressTrajectories.get(agentId);
                    if (trajectory != null) {
                        sb.append("  ").append(agentId).append(": ").append(trajectory.trajectory().name())
                          .append(" (Δ").append(String.format("%+.2f", trajectory.delta())).append(")\n");
                    }
                }
            }
            sb.append("\n");
        }

        boolean isControllableNeg = dominantEmotionType != null
                && RegulationStrategyPredictor.emotionCategory(dominantEmotionType)
                        == RegulationStrategyPredictor.EmotionCategory.CONTROLLABLE_NEGATIVE;
        boolean isSelfConscious = dominantEmotionType != null
                && RegulationStrategyPredictor.emotionCategory(dominantEmotionType)
                        == RegulationStrategyPredictor.EmotionCategory.SELF_CONSCIOUS;

        if ((pinnedStrategy == null || pinnedStrategy == EmotionRegulationStrategy.COGNITIVE_CHANGE)
                && isControllableNeg && regulationDefaults != null
                && regulationDefaults.reappraisalCapacity() >= 0.40) {
            String impulseStrategy = regulationDefaults.redirectTendency() > regulationDefaults.suppressionCapacity()
                    ? "avoidance/withdrawal (redirect)" : "suppression (response modulation)";
            sb.append("Temporal staging (extended process model): This personality's ")
              .append("first impulse for controllable emotions is ").append(impulseStrategy)
              .append(". But the personality also has reappraisal capacity (")
              .append(String.format("%.2f", regulationDefaults.reappraisalCapacity()))
              .append("). The regulation should show TEMPORAL PROGRESSION: ")
              .append("the impulse manages the immediate emotional response (personality-congruent), ")
              .append("then cognitive flexibility engages for sustained processing (reappraisal). ")
              .append("Both phases should be visible in the narrative — the first response AND ")
              .append("the reflective shift that follows. Choose COGNITIVE_CHANGE as the strategy ")
              .append("to reflect the endpoint of this progression.\n\n");
        }

        if (isSelfConscious && shameContext != null) {
            if (shameContext.isSurfaceLevel()) {
                sb.append("Surface-level shame processing: This personality has high grandiosity (")
                  .append(String.format("%.2f", shameContext.grandiosity()))
                  .append(") and high callousness (")
                  .append(String.format("%.2f", shameContext.callousness()))
                  .append("). Shame does not penetrate deeply — the character deflects, ")
                  .append("externalises blame, or dismisses the self-evaluation. ")
                  .append("Regulation should reflect shallow engagement, not deep processing.\n\n");
            } else {
                if (shameContext.isCompounding()) {
                    sb.append("Shame compounding: ").append(shameContext.episodeCount())
                      .append(" shame episodes in recent history. Each repeated episode compounds ")
                      .append("the self-evaluative weight — prior wounds reopen alongside the current ")
                      .append("one. Serial regulation fatigue: habitual strategies show diminishing ")
                      .append("returns after repeated use on the same emotion. Each attempt at the ")
                      .append("same approach produces weaker emotional control and stronger rebound. ")
                      .append("The character should be shifting toward a DIFFERENT regulation mode ")
                      .append("than their default — the default is failing.\n\n");
                }
                if (shameContext.isRelationallyCharged()) {
                    sb.append("Relationally charged shame: The subject (")
                      .append(shameContext.relationalRole() != null ? shameContext.relationalRole() : "close other")
                      .append(", intimacy=").append(String.format("%.2f", shameContext.relationalCloseness()))
                      .append(") makes this shame relationally loaded. ")
                      .append("Failing in the eyes of someone the character values deeply ")
                      .append("amplifies the self-evaluative weight.\n\n");
                }
            }
        }

        if (pinnedStrategy == null && isSelfConscious
                && (shameContext == null || !shameContext.isSurfaceLevel())) {
            boolean isAvoidant = axes != null && "avoiding".equals(axes.conflictMode());
            if (isAvoidant && shameContext != null && shameContext.isCompounding()) {
                sb.append("Avoidant shame — exhausted withdrawal: ")
                  .append("This avoidant personality's default shame response is withdrawal, ")
                  .append("but after ").append(shameContext.episodeCount())
                  .append(" episodes, momentary withdrawal is no longer sufficient — the character ")
                  .append("keeps stepping back but the shame follows. The avoidance pattern ")
                  .append("must escalate to full SITUATION_SELECTION: avoiding the triggering ")
                  .append("context entirely, restructuring their environment so the shame-producing ")
                  .append("situation cannot recur. Choose SITUATION_SELECTION.\n\n");
            } else if (isAvoidant) {
                sb.append("Avoidant shame response (compass of shame): ")
                  .append("The avoidant personality's natural response to shame is full withdrawal ")
                  .append("from the triggering context — not just redirecting attention, but ")
                  .append("removing themselves from the situation that exposed their failure. ")
                  .append("Choose SITUATION_SELECTION. The character steps away from the context ")
                  .append("that produced the shame, reorganizing their environment to avoid ")
                  .append("re-exposure. This is the avoidant personality's instinctive and ")
                  .append("most executable strategy for self-evaluative emotions.\n\n");
            } else {
                sb.append("Self-conscious emotion guidance: Shame and remorse are self-evaluative — ")
                  .append("the emotion IS about the self's failure against its own standards. ")
                  .append("Pure suppression leaves the self-evaluation unaddressed. ")
                  .append("Temporal containment is adaptive: ride out the emotional wave with ")
                  .append("self-soothing or attentional strategies, not forced cognitive restructuring. ")
                  .append("This is staged regulation where containment enables later reappraisal.\n\n");
            }
        }

        if (situationContext != null && !situationContext.isBlank()) {
            sb.append("Situation: ").append(situationContext).append("\n\n");
        }

        sb.append("Current emotions (post-appraisal):\n");
        for (var emotion : appraisal.emotions()) {
            sb.append("- ").append(emotion.type().name())
              .append(": intensity=").append(String.format("%.2f", emotion.intensity()))
              .append(", subject=").append(emotion.subjectId())
              .append("\n");
        }

        if (!history.isEmpty()) {
            sb.append("\nRecent regulation history:\n");
            for (var prev : history) {
                sb.append("- ").append(prev.strategy().name())
                  .append(" on ").append(String.join(", ", prev.targetEmotions()))
                  .append(": effectiveness=").append(String.format("%.2f", prev.effectiveness()))
                  .append("\n");
            }
        }

        return sb.toString();
    }


    private static String capacityLabel(double capacity) {
        if (capacity >= 0.75) return "strong";
        if (capacity >= 0.5) return "moderate";
        if (capacity >= 0.3) return "low";
        return "minimal";
    }

    static String buildCopingAwareMessage(CognitionTickContext context, AppraisalResult appraisal,
                                          List<EmotionRegulationResult> history, double regulationEffort,
                                          @Nullable CognitiveLoadEstimate loadEstimate,
                                          double regulationFatigue,
                                          CopingStrategy copingStrategy,
                                          EmotionRegulationStrategy regulationTarget,
                                          String reinterpretedNarrative) {
        var sb = new StringBuilder();

        sb.append("COPING-ROUTED REGULATION — strategy is pre-selected. Do NOT choose a different strategy.\n\n");
        sb.append("Coping strategy: ").append(copingStrategy.name()).append("\n");
        sb.append("Regulation target: ").append(regulationTarget.name())
          .append(" (execute this strategy — assess effectiveness, regulated intensity, and produce experiential narrative)\n\n");

        sb.append("Coping-produced reinterpretation:\n").append(reinterpretedNarrative).append("\n\n");

        sb.append("Regulation effort: ").append(String.format("%.2f", regulationEffort))
          .append(" (0=negligible, 1=maximum urgency)\n\n");

        if (regulationFatigue > 0.01) {
            sb.append("Regulation fatigue: ").append(String.format("%.0f%%", regulationFatigue * 100))
              .append(" — factor this into effectiveness assessment\n\n");
        }

        if (loadEstimate != null) {
            sb.append("Cognitive load: ").append(loadEstimate.level().name())
              .append(" (drives=").append(loadEstimate.activeDrives())
              .append(", goals=").append(loadEstimate.activeGoals())
              .append(", ToM targets=").append(loadEstimate.mentalModelTargets())
              .append(")\n\n");
        }

        sb.append("Current emotions (post-appraisal):\n");
        for (var emotion : appraisal.emotions()) {
            sb.append("- ").append(emotion.type().name())
              .append(": intensity=").append(String.format("%.2f", emotion.intensity()))
              .append(", subject=").append(emotion.subjectId())
              .append("\n");
        }

        if (!history.isEmpty()) {
            sb.append("\nRecent regulation history:\n");
            for (var prev : history) {
                sb.append("- ").append(prev.strategy().name())
                  .append(" on ").append(String.join(", ", prev.targetEmotions()))
                  .append(": effectiveness=").append(String.format("%.2f", prev.effectiveness()))
                  .append("\n");
            }
        }

        return sb.toString();
    }


    /**
     * Parses the model's regulation JSON. Numeric fields the model leaves out are not read as 0.0:
     * a missing {@code regulatedIntensity} once meant "regulated to nothing" (total suppression)
     * and a missing {@code effectiveness} meant "failed completely". Instead a missing peak is the
     * appraisal's strongest emotion; the regulated intensity and effectiveness are recovered from
     * each other by the definition the prompt states ({@code regulated = peak * (1 - effectiveness)});
     * when both are missing there is no usable regulation and the result is null.
     */
    static @Nullable EmotionRegulationResult parseResponse(String response, @Nullable AppraisalResult appraisal,
                                                           boolean socialRegulationEnabled) throws Exception {
        var jsonStart = response.indexOf('{');
        var jsonEnd = response.lastIndexOf('}');
        if (jsonStart < 0 || jsonEnd <= jsonStart) return null;

        var json = response.substring(jsonStart, jsonEnd + 1);
        var root = MAPPER.readTree(json);

        var strategyName = root.path("strategy").asText(null);
        if (strategyName == null) return null;

        EmotionRegulationStrategy strategy;
        try {
            strategy = EmotionRegulationStrategy.valueOf(strategyName);
        } catch (IllegalArgumentException e) {
            return null;
        }

        var targetEmotions = extractStringList(root, "targetEmotions");
        var targetDrives = extractStringList(root, "targetDrives");
        Double peakField = number(root, "peakOriginalIntensity");
        Double regulatedField = number(root, "regulatedIntensity");
        Double effectivenessField = number(root, "effectiveness");
        if (regulatedField == null && effectivenessField == null) return null;
        double peakOriginalIntensity = peakField != null ? peakField : strongest(appraisal);
        double effectiveness;
        double regulatedIntensity;
        if (regulatedField != null && effectivenessField != null) {
            regulatedIntensity = regulatedField;
            effectiveness = effectivenessField;
        } else if (regulatedField != null) {
            regulatedIntensity = regulatedField;
            effectiveness = peakOriginalIntensity > 0
                    ? Math.max(0.0, Math.min(1.0, 1.0 - regulatedIntensity / peakOriginalIntensity)) : 0.0;
        } else {
            effectiveness = effectivenessField;
            regulatedIntensity = peakOriginalIntensity * (1.0 - Math.max(0.0, Math.min(1.0, effectiveness)));
        }
        String narrative = root.path("narrative").asText("");

        DriveAxis regulationAxis = null;
        String axisName = root.path("regulationAxis").asText(null);
        if (axisName != null && !axisName.equals("null")) {
            try {
                regulationAxis = DriveAxis.valueOf(axisName);
            } catch (IllegalArgumentException ignored) {}
        }

        String environmentalDirective = root.path("environmentalDirective").asText(null);
        if ("null".equals(environmentalDirective)) environmentalDirective = null;

        String targetAgentId = root.path("targetAgentId").asText(null);
        if ("null".equals(targetAgentId)) targetAgentId = null;

        var result = new EmotionRegulationResult(
                strategy, targetEmotions, targetDrives,
                peakOriginalIntensity, regulatedIntensity, effectiveness,
                narrative, regulationAxis, environmentalDirective, targetAgentId);
        return !socialRegulationEnabled && result.isSocialStrategy() ? null : result;
    }

    private @Nullable EmotionRegulationResult parseResponse(String response, @Nullable AppraisalResult appraisal)
            throws Exception {
        return parseResponse(response, appraisal, socialRegulationEnabled);
    }

    private static @Nullable Double number(JsonNode root, String field) {
        var node = root.path(field);
        if (node.isNumber()) return node.asDouble();
        if (node.isTextual()) {
            try {
                return Double.parseDouble(node.asText().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static double strongest(@Nullable AppraisalResult appraisal) {
        if (appraisal == null) return 0.0;
        double max = 0.0;
        for (var e : appraisal.emotions()) max = Math.max(max, e.intensity());
        return max;
    }

    private static List<String> extractStringList(JsonNode root, String field) {
        var node = root.path(field);
        if (!node.isArray()) return List.of();
        var result = new ArrayList<String>();
        for (JsonNode item : node) {
            if (item.isTextual()) result.add(item.asText());
        }
        return List.copyOf(result);
    }
}
