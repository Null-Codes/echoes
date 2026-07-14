package com.null_codes.echoes.ambient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class PlayerMemoryState {
  private final Map<UUID, Long> recentlyShown = new LinkedHashMap<>();
  private long lastDiscoveryMillis;
  private int lastCellX = Integer.MIN_VALUE;
  private int lastCellZ = Integer.MIN_VALUE;
  private long generation;

  public long nextGeneration() {
    return ++generation;
  }

  public boolean isCurrent(long expectedGeneration) {
    return generation == expectedGeneration;
  }

  public boolean shouldCheck(int cellX, int cellZ, long nowMillis, long cooldownMillis) {
    if (nowMillis - lastDiscoveryMillis < cooldownMillis
        && cellX == lastCellX
        && cellZ == lastCellZ) {
      return false;
    }
    lastDiscoveryMillis = nowMillis;
    lastCellX = cellX;
    lastCellZ = cellZ;
    return true;
  }

  public boolean recentlyShown(UUID memoryId, long nowMillis, long cooldownMillis) {
    prune(nowMillis, cooldownMillis);
    Long shownAt = recentlyShown.get(memoryId);
    return shownAt != null && nowMillis - shownAt < cooldownMillis;
  }

  public void remember(UUID memoryId, long nowMillis, int maxEntries) {
    recentlyShown.put(memoryId, nowMillis);
    while (recentlyShown.size() > Math.max(1, maxEntries)) {
      UUID first = recentlyShown.keySet().iterator().next();
      recentlyShown.remove(first);
    }
  }

  public void clear() {
    recentlyShown.clear();
  }

  private void prune(long nowMillis, long cooldownMillis) {
    recentlyShown.entrySet().removeIf(entry -> nowMillis - entry.getValue() > cooldownMillis);
  }
}
