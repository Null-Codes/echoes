package com.null_codes.echoes.landmark;

import com.null_codes.echoes.history.HistoryEvent;
import com.null_codes.echoes.history.HistoryEventType;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public final class HistoryLandmarkLoreGenerator {
  private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

  public String automaticName(List<HistoryEvent> events) {
    if (events.isEmpty()) {
      return "Unnamed Historic Ground";
    }
    HistoryEvent anchor =
        events.stream().max(Comparator.comparingDouble(HistoryEvent::significance)).orElseThrow();
    String prefix =
        switch (anchor.type()) {
          case BATTLE, PLAYER_KILL, RAID -> "Battlefield";
          case EXPLOSION, BLOCK_BURN -> "Ruins";
          case BOSS_KILL -> "Legend";
          default -> "Historic Ground";
        };
    int regionX = (int) Math.floor(anchor.x() / 100.0D);
    int regionZ = (int) Math.floor(anchor.z() / 100.0D);
    return prefix + " of " + anchor.worldName() + " " + regionX + "," + regionZ;
  }

  public String summary(List<HistoryEvent> events) {
    if (events.isEmpty()) {
      return "The world marked this place for history.";
    }
    String actors =
        events.stream()
            .map(HistoryEvent::actorName)
            .filter(name -> name != null && !name.isBlank())
            .distinct()
            .limit(4)
            .collect(Collectors.joining(", "));
    return events.size()
        + " recorded event(s) made this place significant"
        + (actors.isBlank() ? "." : ", involving " + actors + ".");
  }

  public String lore(List<HistoryEvent> events) {
    if (events.isEmpty()) {
      return "Only the location survives in the historical record.";
    }
    long start = events.stream().mapToLong(HistoryEvent::occurredAtMillis).min().orElseThrow();
    long end = events.stream().mapToLong(HistoryEvent::occurredAtMillis).max().orElseThrow();
    String categories =
        events.stream()
            .collect(Collectors.groupingBy(HistoryEvent::type, Collectors.counting()))
            .entrySet()
            .stream()
            .sorted(Map.Entry.<HistoryEventType, Long>comparingByValue().reversed())
            .limit(5)
            .map(
                entry ->
                    entry.getKey().name().toLowerCase(Locale.ROOT) + " (" + entry.getValue() + ")")
            .collect(Collectors.joining(", "));
    return summary(events)
        + " The surviving record spans "
        + format(start)
        + " to "
        + format(end)
        + ". Recorded categories: "
        + categories
        + ".";
  }

  private String format(long millis) {
    return DATE_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
  }
}
