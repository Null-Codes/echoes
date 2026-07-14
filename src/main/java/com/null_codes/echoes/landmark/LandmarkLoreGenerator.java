package com.null_codes.echoes.landmark;

import com.null_codes.echoes.ambient.PublicHistoryFilter;
import com.null_codes.echoes.model.Echo;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class LandmarkLoreGenerator {
  private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
  private final PublicHistoryFilter filter;

  public LandmarkLoreGenerator(PublicHistoryFilter filter) {
    this.filter = filter;
  }

  public String automaticName(List<Echo> echoes) {
    boolean pvp = echoes.stream().anyMatch(echo -> echo.killerUuid() != null);
    String world = echoes.isEmpty() ? "Unknown" : echoes.getFirst().location().worldName();
    String prefix = pvp ? "Battle" : "Memory";
    Echo newest = echoes.stream().max(Comparator.comparingLong(Echo::createdAtMillis)).orElse(null);
    if (newest == null) {
      return prefix + " of " + world;
    }
    int regionX = (int) Math.floor(newest.location().x() / 100.0D);
    int regionZ = (int) Math.floor(newest.location().z() / 100.0D);
    return prefix + " of " + world + " " + regionX + "," + regionZ;
  }

  public String summary(List<Echo> echoes, boolean showNames) {
    if (echoes.isEmpty()) {
      return "Records show that this place was marked for history.";
    }
    long deaths = echoes.size();
    String actors =
        echoes.stream()
            .limit(3)
            .map(echo -> filter.actorName(echo, showNames))
            .distinct()
            .collect(Collectors.joining(", "));
    if (actors.isBlank()) {
      actors = "adventurers";
    }
    return "Records show that "
        + deaths
        + " Echo"
        + (deaths == 1 ? "" : "es")
        + " were formed here involving "
        + actors
        + ".";
  }

  public String lore(List<Echo> echoes, boolean showNames) {
    if (echoes.isEmpty()) {
      return "The surviving records preserve this location as a server-authored landmark.";
    }
    long start = echoes.stream().mapToLong(Echo::createdAtMillis).min().orElse(0L);
    long end = echoes.stream().mapToLong(Echo::createdAtMillis).max().orElse(start);
    String types =
        echoes.stream()
            .map(echo -> echo.type().name().toLowerCase(Locale.ROOT))
            .distinct()
            .collect(Collectors.joining(", "));
    return summary(echoes, showNames)
        + " The recorded span runs from "
        + format(start)
        + " to "
        + format(end)
        + ". Categories: "
        + types
        + ". This lore is generated only from stored Echo facts.";
  }

  private String format(long millis) {
    return DATE_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
  }
}
