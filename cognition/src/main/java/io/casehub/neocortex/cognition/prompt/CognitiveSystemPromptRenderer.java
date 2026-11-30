package io.casehub.neocortex.cognition.prompt;

import io.casehub.neocortex.cognition.character.CharacterSource;
import io.casehub.neocortex.cognition.core.CognitionConfig;
import io.casehub.eidos.api.AgentConstraint;
import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentPromptContext;
import io.casehub.eidos.api.ConstraintSeverity;
import io.casehub.eidos.api.SystemPromptRenderer;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The system prompt of a character run by the cognition pipeline.
 *
 * <p>In {@link CharacterSource#EMERGENT} mode (the default) it holds the character's name, the
 * personality facets of its disposition profile as a description, its hard constraints (guardrails on
 * the agent as software) and the description of the mind it has; no author text that tells the
 * character who it is: the descriptor's briefing and voice are left out, and their presence is logged
 * once per agent at INFO. In {@link CharacterSource#BRIEFED} mode it renders exactly what it rendered
 * before the switch existed: the briefing, and with a voice the personality block and voice fields.
 */
public class CognitiveSystemPromptRenderer implements SystemPromptRenderer {

    private static final System.Logger LOG = System.getLogger(CognitiveSystemPromptRenderer.class.getName());

    private final CognitionConfig config;
    private final CharacterSource source;
    static final Pattern COGNITIVE_KEYWORDS = Pattern.compile(
            "\\b(goals?|strateg(?:y|ies)|beliefs?|plans?|objectives?)\\b", Pattern.CASE_INSENSITIVE);

    private final java.util.Set<String> noticed = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.Set<String> warnedCognitive = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** An {@link CharacterSource#EMERGENT} renderer. */
    public CognitiveSystemPromptRenderer(CognitionConfig config) {
        this(config, CharacterSource.EMERGENT);
    }

    public CognitiveSystemPromptRenderer(CognitionConfig config, CharacterSource source) {
        this.config = config;
        this.source = java.util.Objects.requireNonNull(source, "source");
        if (source == CharacterSource.BRIEFED) {
            LOG.log(System.Logger.Level.INFO, "System prompt renderer running BRIEFED: descriptor briefings and voice reach the prompt");
        }
    }

    public CharacterSource characterSource() {
        return source;
    }

    @Override
    public RenderedPrompt render(AgentDescriptor descriptor, AgentPromptContext context) {
        warnIfBriefingContainsCognitiveData(descriptor);
        if (source == CharacterSource.EMERGENT) {
            return renderEmergent(descriptor);
        }
        var sb = new StringBuilder();

        sb.append("# ").append(descriptor.name()).append("\n\n");

        var voice = descriptor.voice();
        if (voice != null) {
            if (descriptor.briefing() != null && !descriptor.briefing().isBlank()) {
                sb.append(descriptor.briefing()).append("\n\n");
            }

            if (descriptor.disposition() != null) {
                renderPersonality(sb, descriptor.disposition());
            }

            if (voice.personas() != null && !voice.personas().isEmpty()) {
                if (hasBaseVoiceContent(voice)) {
                    sb.append("## Voice (base)\n\n");
                    renderVoiceFields(sb, voice);
                }
                for (var entry : voice.personas().entrySet()) {
                    sb.append("## Voice: ").append(entry.getKey()).append("\n\n");
                    renderVoiceFields(sb, entry.getValue());
                }
            } else {
                sb.append("## Voice\n\n");
                renderVoiceFields(sb, voice);
            }
        } else {
            if (descriptor.briefing() != null && !descriptor.briefing().isBlank()) {
                sb.append(descriptor.briefing()).append("\n\n");
            }
        }

        appendHardConstraintsAndMind(sb, descriptor);
        var content = sb.toString().stripTrailing();
        var hash    = shortHash(content);
        return new RenderedPrompt(content, RenderFormat.MARKDOWN, hash, hash, false);
    }

    private RenderedPrompt renderEmergent(AgentDescriptor descriptor) {
        boolean hasBriefing = descriptor.briefing() != null && !descriptor.briefing().isBlank();
        if ((hasBriefing || descriptor.voice() != null) && noticed.add(descriptor.agentId() + "\u0000" + descriptor.tenancyId())) {
            LOG.log(System.Logger.Level.INFO,
                    "Character source EMERGENT: agent {0} has {1}; left out of the system prompt",
                    descriptor.agentId(),
                    hasBriefing && descriptor.voice() != null ? "a briefing and a voice"
                            : hasBriefing ? "a briefing" : "a voice");
        }
        var sb = new StringBuilder();
        sb.append("# ").append(descriptor.name()).append("\n\n");
        if (descriptor.disposition() != null && descriptor.disposition().dispositionProfile() != null
            && !descriptor.disposition().dispositionProfile().isEmpty()) {
            renderPersonality(sb, descriptor.disposition());
        }
        appendHardConstraintsAndMind(sb, descriptor);
        var content = sb.toString().stripTrailing();
        var hash    = shortHash(content);
        return new RenderedPrompt(content, RenderFormat.MARKDOWN, hash, hash, false);
    }

    int cognitiveWarningCount() {
        return warnedCognitive.size();
    }

    private void warnIfBriefingContainsCognitiveData(AgentDescriptor descriptor) {
        String briefing = descriptor.briefing();
        if (briefing == null || briefing.isBlank()) {
            return;
        }
        Matcher m = COGNITIVE_KEYWORDS.matcher(briefing);
        if (m.find() && warnedCognitive.add(descriptor.agentId() + "\u0000" + descriptor.tenancyId())) {
            LOG.log(System.Logger.Level.WARNING,
                    "Agent {0} briefing contains cognitive keywords ({1}); "
                    + "these belong in the cognitive pipeline, not in the eidos briefing",
                    descriptor.agentId(), m.group(1));
        }
    }

    private void appendHardConstraintsAndMind(StringBuilder sb, AgentDescriptor descriptor) {
        var hardConstraints = descriptor.constraints() != null
                              ? descriptor.constraints().stream()
                                          .filter(c -> c.severity() == ConstraintSeverity.HARD)
                                          .toList()
                              : List.<AgentConstraint>of();
        if (!hardConstraints.isEmpty()) {
            sb.append("## Prime Directives\n\n");
            for (var c : hardConstraints) {
                sb.append("- ").append(c.description()).append("\n");
            }
            sb.append("\n");
        }

        sb.append("## Your Mind\n\n");
        sb.append(CognitivePreambleGenerator.generate(config)).append("\n");
    }

    private static void renderPersonality(StringBuilder sb, io.casehub.eidos.api.AgentDisposition disposition) {
        sb.append("## Personality\n\n");
        if (disposition.dispositionProfile() != null && !disposition.dispositionProfile().isEmpty()) {
            var sorted = disposition.dispositionProfile().stream()
                                    .sorted(java.util.Comparator.comparingDouble(io.casehub.eidos.api.DispositionValue::weight).reversed())
                                    .toList();
            for (var trait : sorted) {
                sb.append("- ").append(trait.term())
                  .append(" (").append(String.format("%.1f", trait.weight())).append(")\n");
            }
        }
        sb.append("\n");
    }

    private static void renderVoiceFields(StringBuilder sb, io.casehub.eidos.api.AgentVoiceProfile voice) {
        if (voice.description() != null && !voice.description().isBlank()) {
            sb.append(voice.description()).append("\n");
        }
        if (voice.register() != null) {
            sb.append("Register: ").append(voice.register()).append("\n");
        }
        if (voice.accent() != null) {
            sb.append("Accent: ").append(voice.accent()).append("\n");
        }
        if (voice.catchphrases() != null && !voice.catchphrases().isEmpty()) {
            sb.append("Signature catchphrases: ").append(
                    voice.catchphrases().stream()
                         .map(c -> "\"" + c + "\"")
                         .collect(Collectors.joining(", "))
            ).append("\n");
        }
        if (voice.speechPatterns() != null && !voice.speechPatterns().isEmpty()) {
            sb.append("Speech patterns: ").append(String.join(", ", voice.speechPatterns())).append("\n");
        }
        if (voice.vocabularyUses() != null && !voice.vocabularyUses().isEmpty()) {
            sb.append("Vocabulary: ").append(
                    voice.vocabularyUses().stream()
                         .map(w -> "\"" + w + "\"")
                         .collect(Collectors.joining(", "))
            ).append("\n");
        }
        if (voice.vocabularyAvoids() != null && !voice.vocabularyAvoids().isEmpty()) {
            sb.append("Avoids: ").append(
                    voice.vocabularyAvoids().stream()
                         .map(w -> "\"" + w + "\"")
                         .collect(Collectors.joining(", "))
            ).append("\n");
        }
        if (voice.quirks() != null && !voice.quirks().isEmpty()) {
            sb.append("Quirks: ").append(String.join(", ", voice.quirks())).append("\n");
        }
        sb.append("\n");
    }

    private static boolean hasBaseVoiceContent(io.casehub.eidos.api.AgentVoiceProfile voice) {
        return voice.register() != null || voice.accent() != null
               || (voice.catchphrases() != null && !voice.catchphrases().isEmpty())
               || (voice.speechPatterns() != null && !voice.speechPatterns().isEmpty())
               || (voice.vocabularyUses() != null && !voice.vocabularyUses().isEmpty())
               || (voice.vocabularyAvoids() != null && !voice.vocabularyAvoids().isEmpty())
               || (voice.quirks() != null && !voice.quirks().isEmpty());
    }

    private static String shortHash(String input) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes())).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
