package com.null_codes.echoes.ambient;

public record AmbientMemorySettings(
    long minimumAgeMillis,
    long maximumAgeMillis,
    double minimumScore,
    double traceThreshold,
    double memoryThreshold,
    double majorThreshold,
    double historicThreshold,
    int maximumClusterEvents) {
  public AmbientMemorySettings {
    minimumAgeMillis = Math.max(0L, minimumAgeMillis);
    maximumAgeMillis = Math.max(minimumAgeMillis, maximumAgeMillis);
    minimumScore = Math.max(0.0D, minimumScore);
    traceThreshold = Math.max(0.0D, traceThreshold);
    memoryThreshold = Math.max(traceThreshold, memoryThreshold);
    majorThreshold = Math.max(memoryThreshold, majorThreshold);
    historicThreshold = Math.max(majorThreshold, historicThreshold);
    maximumClusterEvents = Math.max(1, maximumClusterEvents);
  }

  public MemoryTier tierFor(double score) {
    if (score >= historicThreshold) {
      return MemoryTier.HISTORIC_EVENT;
    }
    if (score >= majorThreshold) {
      return MemoryTier.MAJOR_MEMORY;
    }
    if (score >= memoryThreshold) {
      return MemoryTier.MEMORY;
    }
    return MemoryTier.TRACE;
  }
}
