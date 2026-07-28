package com.null_codes.echoes.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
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

  @Test
  void readsEnabledTypesFromBooleanMap() {
    YamlConfiguration config = new YamlConfiguration();
    config.set("history.enabled-types.block_place", true);
    config.set("history.enabled-types.block_break", false);
    config.set("history.enabled-types.explosion", true);

    HistorySettings settings = HistorySettings.from(config);

    assertTrue(settings.records(HistoryEventType.BLOCK_PLACE));
    assertFalse(settings.records(HistoryEventType.BLOCK_BREAK));
    assertFalse(settings.records(HistoryEventType.EXPLOSION));
    assertFalse(settings.records(HistoryEventType.CUSTOM));
  }
}
