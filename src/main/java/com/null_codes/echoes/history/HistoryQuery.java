package com.null_codes.echoes.history;

import java.util.Set;
import java.util.UUID;

public record HistoryQuery(
    Set<HistoryEventType> types,
    UUID actorId,
    String actorName,
    UUID worldId,
    Double x,
    Double y,
    Double z,
    Double radius,
    Long fromMillis,
    Long toMillis,
    String text,
    int page,
    int pageSize,
    Sort sort) {

  public HistoryQuery {
    types = types == null ? Set.of() : Set.copyOf(types);
    actorName = blankToNull(actorName);
    text = blankToNull(text);
    page = Math.max(0, page);
    pageSize = Math.max(1, Math.min(100, pageSize));
    sort = sort == null ? Sort.NEWEST : sort;
    radius = radius == null ? null : Math.max(0.0D, radius);
  }

  public static HistoryQuery recent(int page, int pageSize) {
    return new HistoryQuery(
        Set.of(),
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        page,
        pageSize,
        Sort.NEWEST);
  }

  public boolean hasLocation() {
    return worldId != null && x != null && y != null && z != null && radius != null;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  public enum Sort {
    NEWEST,
    OLDEST,
    SIGNIFICANCE
  }
}
