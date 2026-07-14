package com.null_codes.echoes.landmark;

import com.null_codes.echoes.model.EchoLocation;
import java.util.List;
import java.util.UUID;

public record Landmark(
    UUID id,
    String displayName,
    EchoLocation center,
    double radius,
    LandmarkSource source,
    LandmarkStatus status,
    double significanceScore,
    long createdAtMillis,
    long historyStartMillis,
    long historyEndMillis,
    List<UUID> sourceEchoIds,
    String summary,
    String lore,
    String adminNote,
    UUID createdBy,
    boolean loreLocked,
    long updatedAtMillis) {
  public Landmark {
    if (id == null) {
      id = UUID.randomUUID();
    }
    displayName = sanitize(displayName);
    radius = Math.max(1.0D, radius);
    source = source == null ? LandmarkSource.MANUAL : source;
    status = status == null ? LandmarkStatus.CANDIDATE : status;
    sourceEchoIds = List.copyOf(sourceEchoIds);
    summary = summary == null ? "" : summary;
    lore = lore == null ? "" : lore;
    adminNote = adminNote == null ? "" : adminNote;
  }

  public Landmark withStatus(LandmarkStatus nextStatus, long nowMillis) {
    return new Landmark(
        id,
        displayName,
        center,
        radius,
        source,
        nextStatus,
        significanceScore,
        createdAtMillis,
        historyStartMillis,
        historyEndMillis,
        sourceEchoIds,
        summary,
        lore,
        adminNote,
        createdBy,
        loreLocked,
        nowMillis);
  }

  public Landmark renamed(String name, long nowMillis) {
    return new Landmark(
        id,
        name,
        center,
        radius,
        source,
        status,
        significanceScore,
        createdAtMillis,
        historyStartMillis,
        historyEndMillis,
        sourceEchoIds,
        summary,
        lore,
        adminNote,
        createdBy,
        loreLocked,
        nowMillis);
  }

  public boolean contains(EchoLocation location) {
    if (location == null || !center.worldId().equals(location.worldId())) {
      return false;
    }
    double dx = center.x() - location.x();
    double dz = center.z() - location.z();
    return dx * dx + dz * dz <= radius * radius;
  }

  public String shortId() {
    return id.toString().substring(0, 8);
  }

  private static String sanitize(String value) {
    if (value == null || value.isBlank()) {
      return "Unnamed Memory";
    }
    String sanitized = value.replaceAll("[\\r\\n\\t]", " ").trim();
    return sanitized.length() <= 48 ? sanitized : sanitized.substring(0, 48);
  }
}
