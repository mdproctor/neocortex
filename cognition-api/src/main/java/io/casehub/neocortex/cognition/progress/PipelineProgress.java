package io.casehub.neocortex.cognition.progress;

@FunctionalInterface
public interface PipelineProgress {
    PipelineProgress NOOP = (name, description, totalItems) -> ProgressScope.NOOP;

    ProgressScope beginStage(String name, String description, int totalItems);
}
