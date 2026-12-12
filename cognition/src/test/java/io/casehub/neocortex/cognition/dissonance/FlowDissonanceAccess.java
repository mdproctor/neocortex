package io.casehub.neocortex.cognition.dissonance;

import io.casehub.neocortex.mindmap.MindMapStore;

/** Reaches the package-private constructor that takes a config instead of a CDI {@code Instance}. */
public final class FlowDissonanceAccess {

    private FlowDissonanceAccess() {}

    public static DissonanceDetectionPhase create(MindMapStore store, DissonanceDetectionConfig config) {
        return new DissonanceDetectionPhase(store, config);
    }
}
