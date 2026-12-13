package io.casehub.neocortex.generation;

import io.casehub.neocortex.cognition.progress.PipelineProgress;
import io.casehub.neocortex.cognition.progress.ProgressScope;

import java.util.logging.Logger;

public class LoggingPipelineProgress implements PipelineProgress {

    private static final Logger LOG = Logger.getLogger(
            LoggingPipelineProgress.class.getName());

    @Override
    public ProgressScope beginStage(String name, String description, int totalItems) {
        LOG.info("[" + name + "] " + description
                 + (totalItems > 0 ? " (" + totalItems + " items)" : ""));
        return new LoggingProgressScope(name, LOG, 1, totalItems);
    }
}
