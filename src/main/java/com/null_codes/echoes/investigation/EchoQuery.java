package com.null_codes.echoes.investigation;

import com.null_codes.echoes.model.EchoType;
import java.util.Locale;
import java.util.UUID;

public record EchoQuery(
    String playerToken,
    String worldToken,
    EchoType type,
    UUID radiusWorldId,
    double radiusX,
    double radiusY,
    double radiusZ,
    double radiusBlocks,
    Long fromMillis,
    Long toMillis,
    int page,
    int pageSize,
    SortDirection sortDirection) {
  public EchoQuery {
    playerToken = normalize(playerToken);
    worldToken = normalize(worldToken);
    if (Double.isNaN(radiusBlocks) || radiusBlocks < 0.0D) {
      radiusBlocks = 0.0D;
    }
    page = Math.max(1, page);
    pageSize = Math.max(1, pageSize);
    sortDirection = sortDirection == null ? SortDirection.DESCENDING : sortDirection;
  }

  public static EchoQuery firstPage(int pageSize) {
    return new EchoQuery(
        null,
        null,
        null,
        null,
        0.0D,
        0.0D,
        0.0D,
        0.0D,
        null,
        null,
        1,
        pageSize,
        SortDirection.DESCENDING);
  }

  public EchoQuery withPage(int nextPage) {
    return new EchoQuery(
        playerToken,
        worldToken,
        type,
        radiusWorldId,
        radiusX,
        radiusY,
        radiusZ,
        radiusBlocks,
        fromMillis,
        toMillis,
        nextPage,
        pageSize,
        sortDirection);
  }

  public boolean hasRadius() {
    return radiusWorldId != null && radiusBlocks > 0.0D;
  }

  public enum SortDirection {
    ASCENDING,
    DESCENDING
  }

  private static String normalize(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim().toLowerCase(Locale.ROOT);
  }
}
