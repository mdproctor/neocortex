package io.casehub.neocortex.cognition.world;

import java.util.Objects;

public record Connectome(ConnectomeMetadata metadata, WorldSnapshot snapshot) {
    public Connectome {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(snapshot, "snapshot");
    }
}
