package io.casehub.neocortex.cognition.progress;

public interface ProgressScope extends AutoCloseable {
    ProgressScope NOOP = new ProgressScope() {
        @Override public void item(int current, int succeeded, int failed, String detail) {}
        @Override public ProgressScope beginSubStage(String name, String description, int totalItems) { return this; }
        @Override public void close() {}
    };

    void item(int current, int succeeded, int failed, String detail);
    ProgressScope beginSubStage(String name, String description, int totalItems);
    @Override void close();
}
