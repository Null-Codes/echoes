package com.null_codes.echoes.ambient;

import com.null_codes.echoes.model.Echo;

public final class PublicHistoryFilter {
  private final boolean participantNamesPublic;

  public PublicHistoryFilter(boolean participantNamesPublic) {
    this.participantNamesPublic = participantNamesPublic;
  }

  public String actorName(Echo echo, boolean viewerMaySeeNames) {
    if (participantNamesPublic || viewerMaySeeNames) {
      return echo.victimName();
    }
    return "an adventurer";
  }

  public String combatName(Echo echo, boolean viewerMaySeeNames) {
    if (echo.killerName() == null || echo.killerName().isBlank()) {
      return "the world";
    }
    if (participantNamesPublic || viewerMaySeeNames) {
      return echo.killerName();
    }
    return "another adventurer";
  }
}
