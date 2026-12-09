package io.casehub.neocortex.cognition.world;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Objects;

public record ConnectomeMetadata(
        String instance,
        int tick,
        String sha,
        @Nullable String parentSha,
        String inceptionSha,
        @Nullable String forkedFrom,
        @Nullable Integer forkTick,
        Instant createdAt
) {
    public ConnectomeMetadata {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(sha, "sha");
        Objects.requireNonNull(inceptionSha, "inceptionSha");
        Objects.requireNonNull(createdAt, "createdAt");
        if (tick < 0) throw new IllegalArgumentException("tick must be >= 0");
    }

    public static ConnectomeMetadata incepted(String instance, String sha, Instant createdAt) {
        return new ConnectomeMetadata(instance, 0, sha, null, sha, null, null, createdAt);
    }

    public boolean isIncepted() {
        return tick == 0 && parentSha == null;
    }
}
