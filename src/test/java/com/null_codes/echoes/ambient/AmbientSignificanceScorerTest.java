package com.null_codes.echoes.ambient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AmbientSignificanceScorerTest {
  @Test
  void pvpEchoScoresAsMajorMemoryWithReasons() {
    AmbientSignificanceScorer scorer = new AmbientSignificanceScorer(settings());
    Echo echo = echo(EchoType.PVP_DEATH, UUID.randomUUID(), 1_000L);

    AmbientSignificance score = scorer.score(echo, 3, 10_000L);

    assertTrue(score.score() >= 100.0D);
    assertEquals(MemoryTier.HISTORIC_EVENT, score.tier());
    assertTrue(score.reasons().stream().anyMatch(reason -> reason.contains("nearby related")));
  }

  @Test
  void publicFilterAnonymizesParticipantNamesByDefault() {
    PublicHistoryFilter filter = new PublicHistoryFilter(false);
    Echo echo = echo(EchoType.DEATH, null, 1_000L);

    assertEquals("an adventurer", filter.actorName(echo, false));
    assertEquals("victim", filter.actorName(echo, true));
  }

  private static AmbientMemorySettings settings() {
    return new AmbientMemorySettings(0L, 100_000L, 25.0D, 25.0D, 45.0D, 75.0D, 100.0D, 8);
  }

  private static Echo echo(EchoType type, UUID killer, long createdAt) {
    return new Echo(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "victim",
        killer,
        killer == null ? null : "killer",
        type,
        "ghost",
        createdAt,
        null,
        new EchoLocation(UUID.randomUUID(), "world", 0, 64, 0, 0, 0),
        List.of(),
        Map.of(),
        0,
        0);
  }
}
