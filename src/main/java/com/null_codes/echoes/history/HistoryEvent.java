package com.null_codes.echoes.history;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record HistoryEvent(
    UUID id,
    HistoryEventType type,
    long occurredAtMillis,
    UUID worldId,
    String worldName,
    double x,
    double y,
    double z,
    UUID actorId,
    String actorName,
    UUID targetId,
    String targetName,
    String subject,
    String summary,
    String source,
    double significance,
    Map<String, String> metadata) {

  public HistoryEvent {
    id = Objects.requireNonNull(id, "id");
    type = Objects.requireNonNull(type, "type");
    worldId = Objects.requireNonNull(worldId, "worldId");
    worldName = normalize(worldName, "unknown");
    actorName = normalizeNullable(actorName);
    targetName = normalizeNullable(targetName);
    subject = normalizeNullable(subject);
    summary = normalize(summary, type.name());
    source = normalize(source, "echoes");
    significance = Math.max(0.0D, Math.min(100.0D, significance));
    metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
  }

  public static HistoryEvent create(
      HistoryEventType type,
      long occurredAtMillis,
      UUID worldId,
      String worldName,
      double x,
      double y,
      double z,
      UUID actorId,
      String actorName,
      String subject,
      String summary,
      double significance,
      Map<String, String> metadata) {
    return new HistoryEvent(
        UUID.randomUUID(),
        type,
        occurredAtMillis,
        worldId,
        worldName,
        x,
        y,
        z,
        actorId,
        actorName,
        null,
        null,
        subject,
        summary,
        "echoes",
        significance,
        metadata);
  }

  public HistoryEvent withTarget(UUID targetUuid, String targetDisplayName) {
    return new HistoryEvent(
        id,
        type,
        occurredAtMillis,
        worldId,
        worldName,
        x,
        y,
        z,
        actorId,
        actorName,
        targetUuid,
        targetDisplayName,
        subject,
        summary,
        source,
        significance,
        metadata);
  }

  public HistoryEvent withSource(String sourceName) {
    return new HistoryEvent(
        id,
        type,
        occurredAtMillis,
        worldId,
        worldName,
        x,
        y,
        z,
        actorId,
        actorName,
        targetId,
        targetName,
        subject,
        summary,
        sourceName,
        significance,
        metadata);
  }

  private static String normalize(String value, String fallback) {
    String normalized = normalizeNullable(value);
    return normalized == null ? fallback : normalized;
  }

  private static String normalizeNullable(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }
}
