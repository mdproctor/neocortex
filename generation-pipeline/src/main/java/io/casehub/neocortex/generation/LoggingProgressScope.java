package io.casehub.neocortex.generation;

import io.casehub.neocortex.cognition.progress.ProgressScope;

import java.util.logging.Logger;

class LoggingProgressScope implements ProgressScope {

    private final String name;
    private final Logger log;
    private final int depth;
    private final int totalItems;


    LoggingProgressScope(String name, Logger log, int depth, int totalItems) {
        this.name       = name;
        this.log        = log;
        this.depth      = depth;
        this.totalItems = totalItems;
    }

    @Override
    public void item(int current, int succeeded, int failed, String detail) {
        String prefix      = "  ".repeat(depth);
        String denominator = totalItems > 0 ? String.valueOf(totalItems) : String.valueOf(succeeded + failed);
        log.info(prefix + "[" + name + " " + current + "/" + denominator + "] " + detail);
    }

    @Override
    public ProgressScope beginSubStage(String name, String description, int totalItems) {
        String prefix = "  ".repeat(depth);
        log.info(prefix + "[" + name + "] " + description
                 + (totalItems > 0 ? " (" + totalItems + " items)" : ""));
        return new LoggingProgressScope(name, log, depth + 1, totalItems);
    }

    @Override
    public void close() {
    }
}
