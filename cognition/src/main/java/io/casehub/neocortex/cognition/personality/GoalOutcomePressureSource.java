package io.casehub.neocortex.cognition.personality;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.DispositionValue;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

@ApplicationScoped
public class GoalOutcomePressureSource
        implements TraitPressureSource<ConsolidationArtifact.GoalOutcomeDetected> {

    private static final Set<EmotionType> AUXILIARY_EMOTIONS =
            Set.of(EmotionType.RELIEF, EmotionType.DISAPPOINTMENT, EmotionType.DISTRESS);

    @Override
    public Class<ConsolidationArtifact.GoalOutcomeDetected> eventType() {
        return ConsolidationArtifact.GoalOutcomeDetected.class;
    }

    @Override
    public List<TraitActivation> translate(
            ConsolidationArtifact.GoalOutcomeDetected event,
            AgentDescriptor descriptor) {
        var profile = descriptor.disposition().dispositionProfile();
        if (profile == null || profile.isEmpty()) {
            return List.of();
        }
        var sorted = profile.stream()
                .sorted(Comparator.comparingDouble(DispositionValue::weight).reversed())
                .toList();

        boolean activateDominant;
        if (event.outcomeEmotion() == EmotionType.SATISFACTION) {
            activateDominant = true;
        } else if (AUXILIARY_EMOTIONS.contains(event.outcomeEmotion())) {
            activateDominant = false;
        } else {
            activateDominant = "completed".equals(event.goalStatus());
        }

        if (activateDominant) {
            return List.of(new TraitActivation(sorted.getFirst().term()));
        }
        var target = sorted.size() > 1 ? sorted.get(1) : sorted.getFirst();
        return List.of(new TraitActivation(target.term()));
    }
}
