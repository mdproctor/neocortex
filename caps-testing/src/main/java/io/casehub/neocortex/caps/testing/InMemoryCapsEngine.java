package io.casehub.neocortex.caps.testing;

/**
 * The in-memory CAPS engine for tests. The implementation lives in caps-engine
 * ({@link io.casehub.neocortex.caps.engine.VolatileCapsEngine}) so the cognition pipeline can use it
 * as its default engine; this name is kept for existing tests.
 */
public class InMemoryCapsEngine extends io.casehub.neocortex.caps.engine.VolatileCapsEngine {

    public InMemoryCapsEngine() {
        super();
    }
}
