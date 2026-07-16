package com.null_codes.echoes.landmark;

import com.null_codes.echoes.history.HistoryEvent;
import com.null_codes.echoes.history.HistoryEventListener;
import com.null_codes.echoes.history.HistoryQuery;
import com.null_codes.echoes.history.HistoryService;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.plugin.java.JavaPlugin;

public final class HistoryLandmarkPromoter implements HistoryEventListener {
  private final JavaPlugin plugin;
  private final HistoryService history;
  private final LandmarkService landmarks;
  private final Set<String> pendingRegions = ConcurrentHashMap.newKeySet();

  public HistoryLandmarkPromoter(
      JavaPlugin plugin, HistoryService history, LandmarkService landmarks) {
    this.plugin = plugin;
    this.history = history;
    this.landmarks = landmarks;
  }

  public void start() {
    history.subscribe(this);
  }

  public void stop() {
    history.unsubscribe(this);
    pendingRegions.clear();
  }

  @Override
  public void onHistoryEvent(HistoryEvent event) {
    if (!plugin.getConfig().getBoolean("landmarks.automatic-candidates", false)
        || event.significance()
            < plugin
                .getConfig()
                .getDouble("landmarks.history.minimum-anchor-significance", 60.0D)) {
      return;
    }
    double radius = plugin.getConfig().getDouble("landmarks.history.cluster-radius-blocks", 32.0D);
    String region =
        event.worldId()
            + ":"
            + (int) Math.floor(event.x() / radius)
            + ":"
            + (int) Math.floor(event.z() / radius);
    if (!pendingRegions.add(region) || landmarks.hasLandmarkNear(event, radius)) {
      pendingRegions.remove(region);
      return;
    }
    long from =
        System.currentTimeMillis()
            - Duration.ofDays(
                    plugin.getConfig().getLong("landmarks.history.cluster-window-days", 30L))
                .toMillis();
    HistoryQuery query =
        new HistoryQuery(
            Set.of(),
            null,
            null,
            event.worldId(),
            event.x(),
            event.y(),
            event.z(),
            radius,
            from,
            null,
            null,
            0,
            plugin.getConfig().getInt("landmarks.history.maximum-source-events", 30),
            HistoryQuery.Sort.SIGNIFICANCE);
    history
        .query(query)
        .thenCompose(
            page -> {
              int minimum = plugin.getConfig().getInt("landmarks.history.minimum-events", 4);
              double score = page.events().stream().mapToDouble(HistoryEvent::significance).sum();
              double required =
                  plugin.getConfig().getDouble("landmarks.history.minimum-cluster-score", 200.0D);
              if (page.events().size() < minimum || score < required) {
                return java.util.concurrent.CompletableFuture.completedFuture(null);
              }
              LandmarkStatus status =
                  plugin.getConfig().getBoolean("landmarks.auto-activate", false)
                      ? LandmarkStatus.ACTIVE
                      : LandmarkStatus.CANDIDATE;
              return landmarks.createFromHistory(page.events(), radius, status);
            })
        .whenComplete((ignored, throwable) -> pendingRegions.remove(region));
  }
}
