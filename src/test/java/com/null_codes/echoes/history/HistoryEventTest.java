package com.null_codes.echoes.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HistoryEventTest {
  @Test
  void normalizesContentAndClampsSignificance() {
    HistoryEvent event =
        HistoryEvent.create(
            HistoryEventType.BLOCK_PLACE,
            10L,
            UUID.randomUUID(),
            " world ",
            1,
            2,
            3,
            null,
            " ",
            " STONE ",
            " placed stone ",
            120.0D,
            Map.of("key", "value"));

    assertEquals("world", event.worldName());
    assertEquals("STONE", event.subject());
    assertEquals("placed stone", event.summary());
    assertEquals(100.0D, event.significance());
  }

  @Test
  void requiresWorldIdentity() {
    assertThrows(
        NullPointerException.class,
        () ->
            HistoryEvent.create(
                HistoryEventType.CUSTOM,
                0L,
                null,
                null,
                0,
                0,
                0,
                null,
                null,
                null,
                null,
                0,
                Map.of()));
  }
}
