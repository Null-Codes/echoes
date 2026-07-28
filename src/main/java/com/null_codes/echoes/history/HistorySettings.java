package com.null_codes.echoes.history;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

public record HistorySettings(
    boolean enabled,
    Set<HistoryEventType> enabledTypes,
    int batchSize,
    int maximumQueueSize,
    int flushIntervalTicks,
    int retentionDays,
    int cleanupIntervalMinutes,
    double explorationDistanceBlocks,
    double minimumCombatDamage) {

  public HistorySettings {
    enabledTypes = Set.copyOf(enabledTypes);
    batchSize = clamp(batchSize, 1, 5_000);
    maximumQueueSize = clamp(maximumQueueSize, batchSize, 100_000);
    flushIntervalTicks = clamp(flushIntervalTicks, 1, 20 * 60);
    retentionDays = clamp(retentionDays, 0, 36500);
    cleanupIntervalMinutes = clamp(cleanupIntervalMinutes, 1, 7 * 24 * 60);
    explorationDistanceBlocks = clamp(explorationDistanceBlocks, 16.0D, 4096.0D);
    minimumCombatDamage = clamp(minimumCombatDamage, 0.0D, 1000.0D);
  }

  public static HistorySettings from(FileConfiguration config) {
    EnumSet<HistoryEventType> types = EnumSet.noneOf(HistoryEventType.class);
    ConfigurationSection enabledTypes = config.getConfigurationSection("history.enabled-types");
    if (enabledTypes != null) {
      for (HistoryEventType type : HistoryEventType.values()) {
        String key = type.name().toLowerCase(Locale.ROOT);
        if (enabledTypes.getBoolean(key, false)) {
          types.add(type);
        }
      }
    }
    return new HistorySettings(
        config.getBoolean("history.enabled", true),
        types,
        config.getInt("history.storage.batch-size", 100),
        config.getInt("history.storage.maximum-queue-size", 10_000),
        config.getInt("history.storage.flush-interval-ticks", 20),
        config.getInt("history.retention.days", 365),
        config.getInt("history.retention.cleanup-interval-minutes", 60),
        config.getDouble("history.capture.exploration-distance-blocks", 256.0D),
        config.getDouble("history.capture.minimum-combat-damage", 2.0D));
  }

  public boolean records(HistoryEventType type) {
    return enabled && type != HistoryEventType.EXPLOSION && enabledTypes.contains(type);
  }

  private static int clamp(int value, int minimum, int maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  private static double clamp(double value, double minimum, double maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }
}
