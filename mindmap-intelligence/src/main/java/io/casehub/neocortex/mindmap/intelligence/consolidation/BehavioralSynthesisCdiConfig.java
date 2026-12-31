package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration for behavioral attractor synthesis during consolidation.
 *
 * Literature grounding:
 * - EMA retention: Rescorla-Wagner α=0.3-0.4 for single trials (Rescorla & Wagner, 1972).
 *   Consolidation batches multiple experiences, justifying α=0.5 (faster convergence).
 * - Reinforcement boost: Power law of practice (Newell & Rosenbloom, 1981) — logarithmic
 *   scaling produces diminishing returns consistent with progressive chunking.
 * - Boost cap 0.5: Limits reinforcement boost to 50% above settler output, preventing
 *   runaway strength from repetitive but low-quality experiences.
 */
@ConfigMapping(prefix = "casehub.mindmap.consolidation.behavioral")
public interface BehavioralSynthesisCdiConfig {

    @WithDefault("0.5")
    double emaRetention();

    @WithDefault("0.5")
    double reinforcementBoostCap();

    @WithDefault("20")
    int reinforcementScale();

    @WithDefault("20")
    int maxPerPass();

    /**
     * How many crystallised attractors per agent are marked {@code prompt-eligible}. Design
     * heuristic: a handful of standing tendencies, in line with working-memory limits of about
     * four chunks (Cowan 2001); it bounds what a prompt renderer can show.
     */
    @WithDefault("5")
    int promptTopK();

    /**
     * Strength multiplier applied to competing attractors sharing the same dominant-input
     * when a different attractor is strengthened. Models counter-habit displacement: a
     * consistently different response to the same trigger weakens the old response.
     * At 0.95, an unreinforced competing attractor halves after ~14 consolidation cycles.
     */
    @WithDefault("0.95")
    double displacementDecay();

    @WithDefault("false")
    boolean outcomeFeedbackEnabled();

    @WithDefault("0.8")
    double outcomeEmaRetention();

    @WithDefault("0.5")
    double cautionFloor();

    default BehavioralSynthesisConfig toRecord() {
        return new BehavioralSynthesisConfig(
            emaRetention(), reinforcementBoostCap(), reinforcementScale(),
            maxPerPass(), promptTopK(), displacementDecay(),
            outcomeFeedbackEnabled(), outcomeEmaRetention(), cautionFloor());
    }
}
