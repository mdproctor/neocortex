package io.casehub.neocortex.cognition.world;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectomeTest {

    private static final Instant NOW = Instant.parse("2026-12-09T12:00:00Z");

    private static WorldSnapshot minimalSnapshot() {
        return new WorldSnapshot(1, "tenant-1", NOW,
                new WorldSnapshot.CoreCounters(0, 0L),
                List.of(), Map.of(), List.of());
    }

    @Test
    void inceptedMetadata_hasSelfReferencingSha() {
        var meta = ConnectomeMetadata.incepted("darwin.0", "abc123", NOW);
        assertThat(meta.isIncepted()).isTrue();
        assertThat(meta.inceptionSha()).isEqualTo(meta.sha());
        assertThat(meta.parentSha()).isNull();
        assertThat(meta.tick()).isZero();
        assertThat(meta.forkedFrom()).isNull();
        assertThat(meta.forkTick()).isNull();
    }

    @Test
    void livedMetadata_isNotIncepted() {
        var meta = new ConnectomeMetadata("darwin.0", 500, "sha-500",
                "sha-200", "sha-0", null, null, NOW);
        assertThat(meta.isIncepted()).isFalse();
        assertThat(meta.parentSha()).isEqualTo("sha-200");
    }

    @Test
    void forkedMetadata_carriesLineage() {
        var meta = new ConnectomeMetadata("darwin.1", 500, "sha-fork",
                "sha-500", "sha-0", "darwin.0", 500, NOW);
        assertThat(meta.isIncepted()).isFalse();
        assertThat(meta.forkedFrom()).isEqualTo("darwin.0");
        assertThat(meta.forkTick()).isEqualTo(500);
    }

    @Test
    void negativeTick_rejected() {
        assertThatThrownBy(() ->
                new ConnectomeMetadata("x", -1, "s", null, "s", null, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sha_isDeterministic() {
        var snapshot = minimalSnapshot();
        assertThat(ConnectomeWriter.computeSha(snapshot))
                .isEqualTo(ConnectomeWriter.computeSha(snapshot));
    }

    @Test
    void sha_changesWithContent() {
        var a = new WorldSnapshot(1, "tenant-a", NOW,
                new WorldSnapshot.CoreCounters(0, 0L), List.of(), Map.of(), List.of());
        var b = new WorldSnapshot(1, "tenant-b", NOW,
                new WorldSnapshot.CoreCounters(0, 0L), List.of(), Map.of(), List.of());
        assertThat(ConnectomeWriter.computeSha(a))
                .isNotEqualTo(ConnectomeWriter.computeSha(b));
    }

    @Test
    void connectome_roundTrips() {
        var snapshot = minimalSnapshot();
        var sha = ConnectomeWriter.computeSha(snapshot);
        var meta = ConnectomeMetadata.incepted("darwin.0", sha, NOW);
        var connectome = new Connectome(meta, snapshot);

        var json = ConnectomeWriter.write(connectome);
        var restored = ConnectomeWriter.read(json);

        assertThat(restored.metadata().instance()).isEqualTo("darwin.0");
        assertThat(restored.metadata().sha()).isEqualTo(sha);
        assertThat(restored.metadata().isIncepted()).isTrue();
        assertThat(restored.snapshot().tenantId()).isEqualTo("tenant-1");
    }
}
