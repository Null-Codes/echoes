package com.null_codes.echoes.ambient;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoType;
import java.util.ArrayList;
import java.util.List;

public final class AmbientSignificanceScorer {
  private final AmbientMemorySettings settings;

  public AmbientSignificanceScorer(AmbientMemorySettings settings) {
    this.settings = settings;
  }

  public AmbientSignificance score(Echo echo, int relatedEventCount, long nowMillis) {
    double score = baseScore(echo.type());
    List<String> reasons = new ArrayList<>();
    reasons.add("event type " + echo.type().name().toLowerCase() + "=" + Math.round(score));
    if (echo.killerUuid() != null) {
      score += 12.0D;
      reasons.add("recorded combat participant=12");
    }
    if (!echo.replayFrames().isEmpty()) {
      score += Math.min(12.0D, echo.replayFrames().size() / 5.0D);
      reasons.add("recorded replay frames");
    }
    if (relatedEventCount > 1) {
      double clusterScore = Math.min(28.0D, (relatedEventCount - 1) * 7.0D);
      score += clusterScore;
      reasons.add("nearby related echoes=" + relatedEventCount);
    }
    long ageMillis = Math.max(0L, nowMillis - echo.createdAtMillis());
    if (ageMillis >= settings.minimumAgeMillis() * 4L) {
      score += 6.0D;
      reasons.add("aged memory");
    }
    return new AmbientSignificance(score, settings.tierFor(score), reasons);
  }

  private double baseScore(EchoType type) {
    return switch (type) {
      case PVP_DEATH -> 70.0D;
      case PVE_DEATH -> 52.0D;
      case ENVIRONMENTAL_DEATH -> 38.0D;
      case ADMIN -> 60.0D;
      case MILESTONE -> 68.0D;
      case DEATH -> 42.0D;
    };
  }
}
