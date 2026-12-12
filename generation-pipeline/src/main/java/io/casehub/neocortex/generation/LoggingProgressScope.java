package io.casehub.neocortex.generation;

import io.casehub.neocortex.cognition.progress.ProgressScope;

import java.util.logging.Logger;

class LoggingProgressScope implements ProgressScope {

    private final String name;
    private final Logger log;
    private final int depth;

    LoggingProgressScope(String name, Logger log, int depth) {
        this.name = name;
        this.log = log;
        this.depth = depth;
    }

    @Override
    public void item(int current, int succeeded, int failed, String detail) {
        String prefix = "  ".repeat(depth);
        int total = succeeded + failed;
        log.info(prefix + "[" + name + " " + current + "/" + total + "] " + detail);
    }

    @Override
    public ProgressScope beginSubStage(String name, String description, int totalItems) {
        String prefix = "  ".repeat(depth);
        log.info(prefix + "[" + name + "] " + description
                + (totalItems > 0 ? " (" + totalItems + " items)" : ""));
        return new LoggingProgressScope(name, log, depth + 1);
    }

    @Override
    public void close() {
    }
}
