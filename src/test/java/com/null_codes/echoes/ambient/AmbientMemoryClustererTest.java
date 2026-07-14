package com.null_codes.echoes.ambient;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AmbientMemoryClustererTest {
  @Test
  void clustersOnlyNearbyEventsWithinTimeWindow() {
    UUID world = UUID.randomUUID();
    Echo anchor = echo(world, 0, 0, 1_000L);
    Echo nearby = echo(world, 4, 0, 1_100L);
    Echo distant = echo(world, 100, 0, 1_100L);
    Echo old = echo(world, 2, 0, 100L);
    AmbientMemoryClusterer clusterer =
        new AmbientMemoryClusterer(
            10.0D,
            500L,
            8,
            new AmbientSignificanceScorer(
                new AmbientMemorySettings(0L, 100_000L, 0, 1, 2, 3, 4, 8)));

    AmbientMemoryCluster cluster =
        clusterer.clusterAround(anchor, List.of(anchor, nearby, distant, old), 2_000L);

    assertEquals(List.of(anchor, nearby), cluster.echoes());
  }

  private static Echo echo(UUID world, double x, double z, long createdAt) {
    return new Echo(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "victim",
        null,
        null,
        EchoType.DEATH,
        "ghost",
        createdAt,
        new EchoLocation(world, "world", x, 64, z, 0, 0),
        List.of());
  }
}
