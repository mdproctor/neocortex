package io.casehub.neocortex.generation.bioml;

public interface FixScript {

    boolean matches(String key);

    Result apply(String key, String value);

    record Result(Action action, String key, String value) {}

    enum Action { RENAME, DROP }

    static FixScript rename(String fromKey, String toKey) {
        return new FixScript() {
            @Override
            public boolean matches(String key) {
                return key.equals(fromKey);
            }

            @Override
            public Result apply(String key, String value) {
                return new Result(Action.RENAME, toKey, value);
            }
        };
    }

    static FixScript drop(String targetKey) {
        return new FixScript() {
            @Override
            public boolean matches(String key) {
                return key.equals(targetKey);
            }

            @Override
            public Result apply(String key, String value) {
                return new Result(Action.DROP, null, null);
            }
        };
    }
}
