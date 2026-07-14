package com.null_codes.echoes.ambient;

import java.util.List;

public record AmbientSignificance(double score, MemoryTier tier, List<String> reasons) {
  public AmbientSignificance {
    score = Math.max(0.0D, score);
    tier = tier == null ? MemoryTier.TRACE : tier;
    reasons = List.copyOf(reasons);
  }
}
