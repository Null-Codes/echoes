package com.null_codes.echoes.investigation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InvestigationSessionTest {
  @Test
  void selectsEchoesRelativeToVisiblePage() {
    InvestigationSession session =
        new InvestigationSession(UUID.randomUUID(), UUID.randomUUID(), 100L, 1.0D);
    Echo first = echo(1_000L);
    Echo second = echo(2_000L);
    EchoQuery query = EchoQuery.firstPage(8);

    session.applyResult(new EchoQueryResult(query, List.of(first, second), false));

    assertTrue(session.selectVisible(2));
    assertEquals(second, session.selectedEcho());
    assertFalse(session.selectVisible(3));
  }

  @Test
  void expiresAfterConfiguredInactivity() {
    InvestigationSession session =
        new InvestigationSession(UUID.randomUUID(), UUID.randomUUID(), 100L, 1.0D);

    assertFalse(session.isExpired(150L, 100L));
    assertTrue(session.isExpired(200L, 100L));

    session.touch(190L);
    assertFalse(session.isExpired(250L, 100L));
  }

  @Test
  void cleanupIsIdempotentAndClearsReplayDataset() {
    InvestigationSession session =
        new InvestigationSession(UUID.randomUUID(), UUID.randomUUID(), 100L, 1.0D);
    session.setReplayDataset(List.of(echo(1_000L)));
    session.playbackState(InvestigationPlaybackState.PLAYING);

    session.cleanup();
    session.cleanup();

    assertEquals(List.of(), session.replayDataset());
    assertEquals(InvestigationPlaybackState.STOPPED, session.playbackState());
  }

  @Test
  void generationRejectsStaleAsyncResults() {
    InvestigationSession session =
        new InvestigationSession(UUID.randomUUID(), UUID.randomUUID(), 100L, 1.0D);

    long first = session.nextGeneration();
    long second = session.nextGeneration();

    assertFalse(session.isCurrent(first));
    assertTrue(session.isCurrent(second));
    assertNull(session.selectedEcho());
  }

  private static Echo echo(long createdAt) {
    return new Echo(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "victim",
        null,
        null,
        EchoType.DEATH,
        "ghost",
        createdAt,
        new EchoLocation(UUID.randomUUID(), "world", 0, 64, 0, 0, 0),
        List.of());
  }
}
