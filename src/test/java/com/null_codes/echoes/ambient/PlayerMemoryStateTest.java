package com.null_codes.echoes.ambient;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerMemoryStateTest {
  @Test
  void suppressesRepeatedCellsAndRecentlyShownMemories() {
    PlayerMemoryState state = new PlayerMemoryState();
    UUID memory = UUID.randomUUID();

    assertTrue(state.shouldCheck(1, 1, 1_000L, 500L));
    assertFalse(state.shouldCheck(1, 1, 1_100L, 500L));
    assertTrue(state.shouldCheck(2, 1, 1_100L, 500L));

    state.remember(memory, 2_000L, 8);

    assertTrue(state.recentlyShown(memory, 2_100L, 1_000L));
    assertFalse(state.recentlyShown(memory, 4_000L, 1_000L));
  }
}
