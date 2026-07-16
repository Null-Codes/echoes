package com.null_codes.echoes.landmark;

import com.null_codes.echoes.ambient.AmbientMemoryCluster;
import com.null_codes.echoes.ambient.AmbientMemoryClusterer;
import com.null_codes.echoes.ambient.AmbientMemorySettings;
import com.null_codes.echoes.ambient.AmbientSignificanceScorer;
import com.null_codes.echoes.ambient.PublicHistoryFilter;
import com.null_codes.echoes.api.EchoesLandmarkApi;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.db.DatabaseService;
import com.null_codes.echoes.history.HistoryEvent;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.service.EchoService;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class LandmarkService implements EchoesLandmarkApi {
  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final DatabaseService databaseService;
  private final EchoService echoService;
  private final Map<UUID, Landmark> landmarks = new ConcurrentHashMap<>();
  private final LandmarkLoreGenerator loreGenerator;

  public LandmarkService(
      JavaPlugin plugin,
      EchoesConfig config,
      DatabaseService databaseService,
      EchoService echoService) {
    this.plugin = plugin;
    this.config = config;
    this.databaseService = databaseService;
    this.echoService = echoService;
    this.loreGenerator =
        new LandmarkLoreGenerator(new PublicHistoryFilter(config.landmarkPublicParticipantNames()));
  }

  public void loadFromStorage() {
    databaseService
        .loadLandmarks()
        .thenAccept(loaded -> loaded.forEach(landmark -> landmarks.put(landmark.id(), landmark)))
        .exceptionally(
            throwable -> {
              plugin.getLogger().log(Level.WARNING, "Could not load Echo landmarks.", throwable);
              return null;
            });
  }

  public CompletionStage<Landmark> createFromNearby(
      Player creator, String requestedName, double radius, LandmarkStatus status) {
    Location location = creator.getLocation();
    List<Echo> nearby =
        echoService.nearby(
            location,
            Math.min(radius, config.landmarkMaximumRadius()),
            config.landmarkMaxSourceEchoes());
    AmbientMemorySettings settings = config.ambientMemorySettings();
    AmbientSignificanceScorer scorer = new AmbientSignificanceScorer(settings);
    AmbientMemoryClusterer clusterer =
        new AmbientMemoryClusterer(
            radius, config.landmarkClusterWindowMillis(), config.landmarkMaxSourceEchoes(), scorer);
    Echo anchor =
        nearby.stream()
            .max(
                Comparator.comparingDouble(
                    echo -> scorer.score(echo, nearby.size(), System.currentTimeMillis()).score()))
            .orElse(null);
    AmbientMemoryCluster cluster =
        anchor == null ? null : clusterer.clusterAround(anchor, nearby, System.currentTimeMillis());
    List<Echo> sourceEchoes = cluster == null ? nearby : cluster.echoes();
    String name =
        requestedName == null || requestedName.isBlank()
            ? loreGenerator.automaticName(sourceEchoes)
            : requestedName;
    long now = System.currentTimeMillis();
    double score = cluster == null ? 0.0D : cluster.significance().score();
    EchoLocation center = cluster == null ? EchoLocation.from(location) : cluster.center();
    long start = sourceEchoes.stream().mapToLong(Echo::createdAtMillis).min().orElse(now);
    long end = sourceEchoes.stream().mapToLong(Echo::createdAtMillis).max().orElse(now);
    Landmark landmark =
        new Landmark(
            UUID.randomUUID(),
            name,
            center,
            Math.min(radius, config.landmarkMaximumRadius()),
            status == LandmarkStatus.CANDIDATE ? LandmarkSource.CANDIDATE : LandmarkSource.MANUAL,
            status,
            score,
            now,
            start,
            end,
            sourceEchoes.stream().map(Echo::id).toList(),
            loreGenerator.summary(
                sourceEchoes, creator.hasPermission("echoes.landmark.participants")),
            loreGenerator.lore(sourceEchoes, creator.hasPermission("echoes.landmark.participants")),
            "",
            creator.getUniqueId(),
            false,
            now);
    landmarks.put(landmark.id(), landmark);
    return databaseService.saveLandmark(landmark).thenApply(ignored -> landmark);
  }

  public CompletionStage<Landmark> createFromHistory(
      List<HistoryEvent> events, double radius, LandmarkStatus status) {
    if (events.isEmpty()) {
      return java.util.concurrent.CompletableFuture.failedFuture(
          new IllegalArgumentException("History landmark requires source events"));
    }
    HistoryLandmarkLoreGenerator generator = new HistoryLandmarkLoreGenerator();
    HistoryEvent anchor =
        events.stream().max(Comparator.comparingDouble(HistoryEvent::significance)).orElseThrow();
    double x = events.stream().mapToDouble(HistoryEvent::x).average().orElse(anchor.x());
    double y = events.stream().mapToDouble(HistoryEvent::y).average().orElse(anchor.y());
    double z = events.stream().mapToDouble(HistoryEvent::z).average().orElse(anchor.z());
    long now = System.currentTimeMillis();
    Landmark landmark =
        new Landmark(
            UUID.randomUUID(),
            generator.automaticName(events),
            new EchoLocation(anchor.worldId(), anchor.worldName(), x, y, z, 0.0F, 0.0F),
            Math.min(radius, config.landmarkMaximumRadius()),
            LandmarkSource.HISTORY_CLUSTER,
            status,
            events.stream().mapToDouble(HistoryEvent::significance).sum(),
            now,
            events.stream().mapToLong(HistoryEvent::occurredAtMillis).min().orElse(now),
            events.stream().mapToLong(HistoryEvent::occurredAtMillis).max().orElse(now),
            events.stream().map(HistoryEvent::id).toList(),
            generator.summary(events),
            generator.lore(events),
            "",
            null,
            false,
            now);
    landmarks.put(landmark.id(), landmark);
    return databaseService.saveLandmark(landmark).thenApply(ignored -> landmark);
  }

  public boolean hasLandmarkNear(HistoryEvent event, double radius) {
    double radiusSquared = radius * radius;
    return landmarks.values().stream()
        .filter(landmark -> landmark.status() != LandmarkStatus.REJECTED)
        .filter(landmark -> landmark.status() != LandmarkStatus.ARCHIVED)
        .filter(landmark -> landmark.center().worldId().equals(event.worldId()))
        .anyMatch(
            landmark -> {
              double dx = landmark.center().x() - event.x();
              double dz = landmark.center().z() - event.z();
              return dx * dx + dz * dz <= radiusSquared;
            });
  }

  public Optional<Landmark> find(String idOrName) {
    String token = idOrName.toLowerCase(Locale.ROOT);
    try {
      UUID id = UUID.fromString(token);
      return Optional.ofNullable(landmarks.get(id));
    } catch (IllegalArgumentException ignored) {
      List<Landmark> matches =
          landmarks.values().stream()
              .filter(
                  landmark ->
                      landmark.shortId().equalsIgnoreCase(token)
                          || landmark.displayName().toLowerCase(Locale.ROOT).contains(token))
              .limit(2)
              .toList();
      return matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty();
    }
  }

  public CompletionStage<Landmark> updateStatus(UUID landmarkId, LandmarkStatus status) {
    Landmark landmark = landmarks.get(landmarkId);
    if (landmark == null) {
      return java.util.concurrent.CompletableFuture.failedFuture(
          new IllegalArgumentException("Unknown landmark"));
    }
    Landmark updated = landmark.withStatus(status, System.currentTimeMillis());
    landmarks.put(updated.id(), updated);
    return databaseService.saveLandmark(updated).thenApply(ignored -> updated);
  }

  public CompletionStage<Landmark> rename(UUID landmarkId, String name) {
    Landmark landmark = landmarks.get(landmarkId);
    if (landmark == null) {
      return java.util.concurrent.CompletableFuture.failedFuture(
          new IllegalArgumentException("Unknown landmark"));
    }
    Landmark updated = landmark.renamed(name, System.currentTimeMillis());
    landmarks.put(updated.id(), updated);
    return databaseService.saveLandmark(updated).thenApply(ignored -> updated);
  }

  public List<Landmark> allVisible(boolean includeHidden) {
    return landmarks.values().stream()
        .filter(landmark -> includeHidden || landmark.status() == LandmarkStatus.ACTIVE)
        .sorted(Comparator.comparing(Landmark::displayName))
        .toList();
  }

  public List<Landmark> nearby(Location location, double radius, boolean includeHidden) {
    EchoLocation here = EchoLocation.from(location);
    double radiusSquared = radius * radius;
    return allVisible(includeHidden).stream()
        .filter(landmark -> landmark.center().worldId().equals(here.worldId()))
        .filter(landmark -> distanceSquared(landmark.center(), here) <= radiusSquared)
        .sorted(Comparator.comparingDouble(landmark -> distanceSquared(landmark.center(), here)))
        .toList();
  }

  public int activeCount() {
    return (int)
        landmarks.values().stream()
            .filter(landmark -> landmark.status() == LandmarkStatus.ACTIVE)
            .count();
  }

  public void clear() {
    landmarks.clear();
  }

  private double distanceSquared(EchoLocation first, EchoLocation second) {
    double dx = first.x() - second.x();
    double dz = first.z() - second.z();
    return dx * dx + dz * dz;
  }
}
