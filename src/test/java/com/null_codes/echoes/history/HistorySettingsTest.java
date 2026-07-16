package com.null_codes.echoes.history;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;

class HistorySettingsTest {
  @Test
  void constrainsQueueAndRetentionSettings() {
    HistorySettings settings =
        new HistorySettings(true, Set.of(HistoryEventType.CUSTOM), 0, 0, 0, -1, 0, 1, -1);

    assertEquals(1, settings.batchSize());
    assertEquals(1, settings.maximumQueueSize());
    assertEquals(0, settings.retentionDays());
    assertEquals(16.0D, settings.explorationDistanceBlocks());
    assertEquals(0.0D, settings.minimumCombatDamage());
  }
}
