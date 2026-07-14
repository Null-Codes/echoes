package com.null_codes.echoes.ambient;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class AmbientMemoryClusterer {
  private final double radiusBlocks;
  private final long timeWindowMillis;
  private final int maxEvents;
  private final AmbientSignificanceScorer scorer;

  public AmbientMemoryClusterer(
      double radiusBlocks, long timeWindowMillis, int maxEvents, AmbientSignificanceScorer scorer) {
    this.radiusBlocks = Math.max(1.0D, radiusBlocks);
    this.timeWindowMillis = Math.max(1L, timeWindowMillis);
    this.maxEvents = Math.max(1, maxEvents);
    this.scorer = scorer;
  }

  public AmbientMemoryCluster clusterAround(Echo anchor, List<Echo> candidates, long nowMillis) {
    List<Echo> related =
        candidates.stream()
            .filter(candidate -> sameWorld(anchor, candidate))
            .filter(
                candidate ->
                    Math.abs(candidate.createdAtMillis() - anchor.createdAtMillis())
                        <= timeWindowMillis)
            .filter(
                candidate ->
                    distanceSquared(anchor.location(), candidate.location())
                        <= radiusBlocks * radiusBlocks)
            .sorted(Comparator.comparingLong(Echo::createdAtMillis).thenComparing(Echo::id))
            .limit(maxEvents)
            .toList();
    if (related.isEmpty()) {
      related = List.of(anchor);
    }
    EchoLocation center = center(related);
    long start =
        related.stream().mapToLong(Echo::createdAtMillis).min().orElse(anchor.createdAtMillis());
    long end =
        related.stream().mapToLong(Echo::createdAtMillis).max().orElse(anchor.createdAtMillis());
    AmbientSignificance significance = scorer.score(anchor, related.size(), nowMillis);
    UUID id =
        UUID.nameUUIDFromBytes(
            (anchor.id() + ":" + related.size()).getBytes(StandardCharsets.UTF_8));
    return new AmbientMemoryCluster(
        id,
        center,
        start,
        end,
        AmbientMemoryCluster.participantNames(related),
        related,
        significance);
  }

  private EchoLocation center(List<Echo> echoes) {
    Echo first = echoes.getFirst();
    double x =
        echoes.stream()
            .mapToDouble(echo -> echo.location().x())
            .average()
            .orElse(first.location().x());
    double y =
        echoes.stream()
            .mapToDouble(echo -> echo.location().y())
            .average()
            .orElse(first.location().y());
    double z =
        echoes.stream()
            .mapToDouble(echo -> echo.location().z())
            .average()
            .orElse(first.location().z());
    return new EchoLocation(
        first.location().worldId(), first.location().worldName(), x, y, z, 0.0F, 0.0F);
  }

  private boolean sameWorld(Echo first, Echo second) {
    return first.location().worldId().equals(second.location().worldId());
  }

  private double distanceSquared(EchoLocation first, EchoLocation second) {
    double dx = first.x() - second.x();
    double dy = first.y() - second.y();
    double dz = first.z() - second.z();
    return dx * dx + dy * dy + dz * dz;
  }
}
