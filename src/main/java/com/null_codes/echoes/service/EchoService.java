package com.null_codes.echoes.service;

import com.null_codes.echoes.api.EchoesEchoApi;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.db.DatabaseService;
import com.null_codes.echoes.lifecycle.EchoCreationRequest;
import com.null_codes.echoes.lifecycle.EchoCreationResult;
import com.null_codes.echoes.lifecycle.EchoCreationSource;
import com.null_codes.echoes.lifecycle.EchoCreationStatus;
import com.null_codes.echoes.lifecycle.EchoDeletionReason;
import com.null_codes.echoes.lifecycle.EchoDeletionResult;
import com.null_codes.echoes.lifecycle.EchoDeletionStatus;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class EchoService implements EchoesEchoApi {
  private static final long HOUR_MILLIS = Duration.ofHours(1L).toMillis();

  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final DatabaseService databaseService;
  private final ReplayRecorderService recorderService;
  private final DiscoveryService discoveryService;
  private final ReplayPlaybackService replayPlaybackService;
  private final ConcurrentMap<UUID, Echo> echoes = new ConcurrentHashMap<>();
  private final EchoSpatialIndex spatialIndex = new EchoSpatialIndex();
  private final Set<UUID> unresolvedWorldWarnings = ConcurrentHashMap.newKeySet();
  private final Set<UUID> deleting = ConcurrentHashMap.newKeySet();
  private final ConcurrentMap<UUID, Long> cooldownStartedNanos = new ConcurrentHashMap<>();
  private final ConcurrentMap<UUID, ArrayDeque<Long>> hourlyCreationBuckets =
      new ConcurrentHashMap<>();
  private final EnumMap<EchoCreationStatus, LongAdder> creationCounters =
      new EnumMap<>(EchoCreationStatus.class);
  private final LongAdder deletionSuccesses = new LongAdder();
  private final LongAdder expirationDeletes = new LongAdder();
  private final LongAdder limitDeletes = new LongAdder();
  private final AtomicInteger pendingCreations = new AtomicInteger();
  private final AtomicInteger pendingDeletions = new AtomicInteger();
  private BukkitTask cleanupTask;
  private boolean cleanupRunning;

  public EchoService(
      JavaPlugin plugin,
      EchoesConfig config,
      DatabaseService databaseService,
      ReplayRecorderService recorderService,
      DiscoveryService discoveryService,
      ReplayPlaybackService replayPlaybackService) {
    this.plugin = plugin;
    this.config = config;
    this.databaseService = databaseService;
    this.recorderService = recorderService;
    this.discoveryService = discoveryService;
    this.replayPlaybackService = replayPlaybackService;
    for (EchoCreationStatus status : EchoCreationStatus.values()) {
      creationCounters.put(status, new LongAdder());
    }
  }

  public void loadFromStorage() {
    databaseService
        .loadNonExpiredEchoes()
        .thenAccept(
            loaded -> {
              Bukkit.getScheduler()
                  .runTask(
                      plugin,
                      () -> {
                        echoes.clear();
                        spatialIndex.clear();
                        unresolvedWorldWarnings.clear();
                        loaded.stream()
                            .filter(echo -> !echo.isExpired())
                            .filter(echo -> config.isWorldEnabled(echo.location()))
                            .limit(config.maxActiveGlobal())
                            .forEach(this::activateLoadedEcho);
                        plugin
                            .getLogger()
                            .info(
                                "Echoes enabled: "
                                    + echoes.size()
                                    + " active Echo(es) loaded, recording every "
                                    + config.recordingIntervalTicks()
                                    + " ticks, SQLite connected.");
                      });
            })
        .exceptionally(
            throwable -> {
              plugin.getLogger().log(Level.SEVERE, "Could not load echoes.", throwable);
              return null;
            });
    databaseService.purgeExpired();
  }

  @Override
  public CompletionStage<EchoCreationResult> create(EchoCreationRequest request) {
    pendingCreations.incrementAndGet();
    try {
      EchoCreationResult rejection = validate(request);
      if (rejection != null) {
        count(rejection.status());
        return CompletableFuture.completedFuture(rejection)
            .whenComplete((ignored, throwable) -> pendingCreations.decrementAndGet());
      }
      CompletionStage<EchoCreationResult> overflow = resolveOverflow(request);
      if (overflow != null) {
        return overflow
            .thenCompose(
                result ->
                    result.status() == EchoCreationStatus.CREATED
                        ? create(request)
                        : CompletableFuture.completedFuture(result))
            .whenComplete((ignored, _) -> pendingCreations.decrementAndGet());
      }

      long createdAt = System.currentTimeMillis();
      Long expiresAt =
          request.requestedExpirationMillis() != null
              ? request.requestedExpirationMillis()
              : config.expirationFor(request.requestedType(), createdAt);
      Map<String, String> metadata = new java.util.HashMap<>(request.metadata());
      metadata.putIfAbsent("source", request.source().name());
      metadata.putIfAbsent(
          "creation_reason",
          request.creationReason() == null ? request.source().name() : request.creationReason());
      if (request.damageCause() != null) {
        metadata.putIfAbsent("damage_cause", request.damageCause());
      }
      Echo echo =
          new Echo(
              UUID.randomUUID(),
              request.subjectUuid(),
              request.subjectName(),
              request.killerUuid(),
              request.killerName(),
              request.requestedType(),
              request.requestedTheme(),
              createdAt,
              expiresAt,
              request.location(),
              request.replayFrames(),
              metadata,
              0,
              0);

      return databaseService
          .saveEcho(echo)
          .thenCompose(ignored -> activateAfterPersist(echo))
          .thenApply(
              created -> {
                if (created.status() == EchoCreationStatus.CREATED) {
                  consumeSuccessfulCreation(request);
                }
                count(created.status());
                return created;
              })
          .exceptionally(
              throwable -> {
                plugin
                    .getLogger()
                    .log(
                        Level.SEVERE,
                        "Failed to persist Echo for "
                            + request.subjectUuid()
                            + " at "
                            + request.location()
                            + ".",
                        throwable);
                count(EchoCreationStatus.PERSISTENCE_FAILED);
                return EchoCreationResult.rejected(
                    EchoCreationStatus.PERSISTENCE_FAILED, "Could not save Echo.");
              })
          .whenComplete((ignored, throwable) -> pendingCreations.decrementAndGet());
    } catch (RuntimeException exception) {
      pendingCreations.decrementAndGet();
      plugin.getLogger().log(Level.SEVERE, "Unexpected Echo creation failure.", exception);
      count(EchoCreationStatus.INTERNAL_ERROR);
      return CompletableFuture.completedFuture(
          EchoCreationResult.rejected(
              EchoCreationStatus.INTERNAL_ERROR, "Internal creation error."));
    }
  }

  public CompletionStage<EchoDeletionResult> delete(UUID echoId, EchoDeletionReason reason) {
    if (!deleting.add(echoId)) {
      return CompletableFuture.completedFuture(
          EchoDeletionResult.failed(
              EchoDeletionStatus.ALREADY_DELETING, echoId, "Deletion already in progress."));
    }
    pendingDeletions.incrementAndGet();
    replayPlaybackService.stopEcho(echoId);
    return databaseService
        .deleteEcho(echoId)
        .thenCompose(
            deleted -> {
              CompletableFuture<EchoDeletionResult> result = new CompletableFuture<>();
              Bukkit.getScheduler()
                  .runTask(
                      plugin,
                      () -> {
                        try {
                          if (!deleted && !echoes.containsKey(echoId)) {
                            result.complete(
                                EchoDeletionResult.failed(
                                    EchoDeletionStatus.NOT_FOUND, echoId, "Echo not found."));
                            return;
                          }
                          echoes.remove(echoId);
                          spatialIndex.remove(echoId);
                          discoveryService.forgetEcho(echoId);
                          replayPlaybackService.stopEcho(echoId);
                          deletionSuccesses.increment();
                          if (reason == EchoDeletionReason.EXPIRATION) {
                            expirationDeletes.increment();
                          } else if (reason == EchoDeletionReason.CHUNK_LIMIT_OVERFLOW
                              || reason == EchoDeletionReason.GLOBAL_LIMIT_OVERFLOW) {
                            limitDeletes.increment();
                          }
                          result.complete(EchoDeletionResult.deleted(echoId));
                        } catch (RuntimeException exception) {
                          result.completeExceptionally(exception);
                        }
                      });
              return result;
            })
        .exceptionally(
            throwable -> {
              plugin
                  .getLogger()
                  .log(
                      Level.SEVERE,
                      "Failed to delete Echo " + echoId + " for " + reason + ".",
                      throwable);
              return EchoDeletionResult.failed(
                  EchoDeletionStatus.PERSISTENCE_FAILED,
                  echoId,
                  "Could not delete Echo from storage.");
            })
        .whenComplete(
            (ignored, throwable) -> {
              deleting.remove(echoId);
              pendingDeletions.decrementAndGet();
            });
  }

  public CompletionStage<EchoDeletionResult> delete(Echo echo, EchoDeletionReason reason) {
    return delete(echo.id(), reason);
  }

  @Override
  public List<Echo> allEchoes() {
    return echoes.values().stream()
        .sorted(Comparator.comparingLong(Echo::createdAtMillis).reversed())
        .toList();
  }

  @Override
  public Optional<Echo> find(String idOrPrefix) {
    String token = idOrPrefix.toLowerCase(Locale.ROOT);
    try {
      UUID id = UUID.fromString(token);
      return Optional.ofNullable(echoes.get(id));
    } catch (IllegalArgumentException ignored) {
      List<Echo> matches =
          echoes.values().stream()
              .filter(echo -> echo.id().toString().toLowerCase(Locale.ROOT).startsWith(token))
              .limit(2)
              .toList();
      return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
    }
  }

  public Optional<Echo> findExact(String id) {
    try {
      return Optional.ofNullable(echoes.get(UUID.fromString(id)));
    } catch (IllegalArgumentException ignored) {
      return Optional.empty();
    }
  }

  public List<Echo> nearby(Location location, double radius, int maxResults) {
    double radiusSquared = radius * radius;
    return spatialIndex.nearby(location, radius).stream()
        .map(echoes::get)
        .filter(echo -> echo != null && !echo.isExpired())
        .filter(echo -> sameWorld(location, echo.location().toLocation()))
        .filter(echo -> location.distanceSquared(echo.location().toLocation()) <= radiusSquared)
        .sorted(
            Comparator.comparingDouble(
                echo -> location.distanceSquared(echo.location().toLocation())))
        .limit(maxResults)
        .toList();
  }

  public void recordPlayback(Echo echo) {
    Echo updated = echo.withPlaybackCount(echo.playbackCount() + 1);
    echoes.put(updated.id(), updated);
    databaseService.updateEchoStats(
        updated.id(), updated.discoveryCount(), updated.playbackCount());
  }

  public void startCleanupTask() {
    stopCleanupTask();
    long intervalTicks = Math.max(20L, config.cleanupIntervalMinutes() * 60L * 20L);
    cleanupTask =
        Bukkit.getScheduler()
            .runTaskTimer(plugin, this::runExpirationCleanup, intervalTicks, intervalTicks);
  }

  public void stopCleanupTask() {
    if (cleanupTask != null) {
      cleanupTask.cancel();
      cleanupTask = null;
    }
    cleanupRunning = false;
  }

  public void purgeExpiredInMemory() {
    runExpirationCleanup();
  }

  public void clear() {
    stopCleanupTask();
    echoes.clear();
    spatialIndex.clear();
    unresolvedWorldWarnings.clear();
    cooldownStartedNanos.clear();
    hourlyCreationBuckets.clear();
    deleting.clear();
  }

  public String debugSummary() {
    return "active="
        + echoes.size()
        + ", pendingCreations="
        + pendingCreations.get()
        + ", pendingDeletions="
        + pendingDeletions.get()
        + ", created="
        + creationCounters.get(EchoCreationStatus.CREATED).sum()
        + ", expiredDeleted="
        + expirationDeletes.sum()
        + ", limitDeleted="
        + limitDeletes.sum();
  }

  private EchoCreationResult validate(EchoCreationRequest request) {
    if (!config.echoesEnabled()) {
      return EchoCreationResult.rejected(
          EchoCreationStatus.ECHO_TYPE_DISABLED, "Echo creation is disabled.");
    }
    if (!config.recordingEnabled() && request.source() == EchoCreationSource.DEATH_EVENT) {
      return EchoCreationResult.rejected(
          EchoCreationStatus.RECORDING_DISABLED, "Recording is disabled.");
    }
    if (!config.isEchoTypeEnabled(request.requestedType())) {
      return EchoCreationResult.rejected(
          EchoCreationStatus.ECHO_TYPE_DISABLED, "Echo type is disabled.");
    }
    if (request.location() == null
        || request.location().worldId() == null
        || Double.isNaN(request.location().x())
        || Double.isNaN(request.location().z())) {
      return EchoCreationResult.rejected(
          EchoCreationStatus.INVALID_LOCATION, "Invalid Echo location.");
    }
    if (!config.isWorldEnabled(request.location())) {
      return EchoCreationResult.rejected(
          EchoCreationStatus.WORLD_DISABLED, "World is disabled for Echo creation.");
    }
    if (request.source() == EchoCreationSource.DEATH_EVENT
        && "true".equalsIgnoreCase(request.metadata().get("player_exempt"))) {
      return EchoCreationResult.rejected(
          EchoCreationStatus.PLAYER_EXEMPT, "Player is exempt from automatic Echo creation.");
    }
    if (request.source() == EchoCreationSource.DEATH_EVENT
        && request.replayFrames().size() < config.minimumReplayFrames()) {
      return EchoCreationResult.rejected(
          EchoCreationStatus.NO_REPLAY_DATA, "Not enough replay frames.");
    }
    if (!request.bypassLimits()) {
      Duration remaining = remainingCooldown(request.subjectUuid());
      if (!remaining.isZero() && !remaining.isNegative()) {
        return EchoCreationResult.cooldown(remaining);
      }
      if (isRateLimited(request.subjectUuid())) {
        return EchoCreationResult.rejected(
            EchoCreationStatus.PLAYER_RATE_LIMIT_REACHED, "Player rate limit reached.");
      }
    }
    return null;
  }

  private CompletionStage<EchoCreationResult> resolveOverflow(EchoCreationRequest request) {
    if (request.bypassLimits()) {
      return null;
    }
    Echo chunkOldest = null;
    if (spatialIndex.countInChunk(
            request.location().worldId(), request.location().x(), request.location().z())
        >= config.maxActivePerChunk()) {
      if (config.overflowStrategy() == EchoesConfig.OverflowStrategy.REJECT_NEW) {
        count(EchoCreationStatus.CHUNK_LIMIT_REACHED);
        return CompletableFuture.completedFuture(
            EchoCreationResult.rejected(
                EchoCreationStatus.CHUNK_LIMIT_REACHED, "Chunk limit reached."));
      }
      chunkOldest = oldestInChunk(request.location());
      if (chunkOldest == null) {
        return CompletableFuture.completedFuture(
            EchoCreationResult.rejected(
                EchoCreationStatus.CHUNK_LIMIT_REACHED, "Chunk limit reached."));
      }
      Echo oldestChunkEcho = chunkOldest;
      return delete(oldestChunkEcho, EchoDeletionReason.CHUNK_LIMIT_OVERFLOW)
          .thenApply(
              result ->
                  result.status() == EchoDeletionStatus.DELETED
                      ? EchoCreationResult.created(oldestChunkEcho)
                      : EchoCreationResult.rejected(
                          EchoCreationStatus.CHUNK_LIMIT_REACHED,
                          "Could not remove oldest Echo in chunk."));
    }
    if (echoes.size() >= config.maxActiveGlobal()) {
      if (config.overflowStrategy() == EchoesConfig.OverflowStrategy.REJECT_NEW) {
        count(EchoCreationStatus.GLOBAL_LIMIT_REACHED);
        return CompletableFuture.completedFuture(
            EchoCreationResult.rejected(
                EchoCreationStatus.GLOBAL_LIMIT_REACHED, "Global limit reached."));
      }
      Echo oldest = oldestGlobal().orElse(null);
      if (oldest == null) {
        return CompletableFuture.completedFuture(
            EchoCreationResult.rejected(
                EchoCreationStatus.GLOBAL_LIMIT_REACHED, "Global limit reached."));
      }
      return delete(oldest, EchoDeletionReason.GLOBAL_LIMIT_OVERFLOW)
          .thenApply(
              result ->
                  result.status() == EchoDeletionStatus.DELETED
                      ? EchoCreationResult.created(oldest)
                      : EchoCreationResult.rejected(
                          EchoCreationStatus.GLOBAL_LIMIT_REACHED,
                          "Could not remove oldest Echo globally."));
    }
    return null;
  }

  private CompletionStage<EchoCreationResult> activateAfterPersist(Echo echo) {
    CompletableFuture<EchoCreationResult> result = new CompletableFuture<>();
    Bukkit.getScheduler()
        .runTask(
            plugin,
            () -> {
              try {
                activateLoadedEcho(echo);
                result.complete(EchoCreationResult.created(echo));
              } catch (RuntimeException exception) {
                plugin
                    .getLogger()
                    .log(
                        Level.SEVERE,
                        "Persisted Echo " + echo.id() + " could not be activated; rolling back.",
                        exception);
                delete(echo.id(), EchoDeletionReason.PLUGIN_MAINTENANCE)
                    .whenComplete(
                        (ignored, rollbackFailure) ->
                            result.complete(
                                EchoCreationResult.rejected(
                                    EchoCreationStatus.INTERNAL_ERROR,
                                    "Echo saved but could not be activated.")));
              }
            });
    return result;
  }

  private void activateLoadedEcho(Echo echo) {
    echoes.put(echo.id(), echo);
    if (echo.location().toLocation() == null) {
      warnUnresolvedWorld(echo);
      return;
    }
    spatialIndex.add(echo);
  }

  private Duration remainingCooldown(UUID subjectUuid) {
    if (subjectUuid == null || config.perPlayerCooldownSeconds() <= 0) {
      return Duration.ZERO;
    }
    Long started = cooldownStartedNanos.get(subjectUuid);
    if (started == null) {
      return Duration.ZERO;
    }
    long elapsed = System.nanoTime() - started;
    long total = Duration.ofSeconds(config.perPlayerCooldownSeconds()).toNanos();
    long remaining = total - elapsed;
    if (remaining <= 0L) {
      cooldownStartedNanos.remove(subjectUuid, started);
      return Duration.ZERO;
    }
    return Duration.ofNanos(remaining);
  }

  private boolean isRateLimited(UUID subjectUuid) {
    if (subjectUuid == null || config.maxCreatedPerPlayerPerHour() <= 0) {
      return false;
    }
    ArrayDeque<Long> bucket =
        hourlyCreationBuckets.computeIfAbsent(subjectUuid, ignored -> new ArrayDeque<>());
    synchronized (bucket) {
      pruneBucket(bucket, System.currentTimeMillis());
      return bucket.size() >= config.maxCreatedPerPlayerPerHour();
    }
  }

  private void consumeSuccessfulCreation(EchoCreationRequest request) {
    if (request.subjectUuid() == null || request.bypassLimits()) {
      return;
    }
    if (config.perPlayerCooldownSeconds() > 0) {
      cooldownStartedNanos.put(request.subjectUuid(), System.nanoTime());
    }
    if (config.maxCreatedPerPlayerPerHour() > 0) {
      ArrayDeque<Long> bucket =
          hourlyCreationBuckets.computeIfAbsent(
              request.subjectUuid(), ignored -> new ArrayDeque<>());
      synchronized (bucket) {
        long now = System.currentTimeMillis();
        pruneBucket(bucket, now);
        bucket.addLast(now);
      }
    }
  }

  private void pruneBucket(ArrayDeque<Long> bucket, long now) {
    while (!bucket.isEmpty() && now - bucket.peekFirst() > HOUR_MILLIS) {
      bucket.removeFirst();
    }
  }

  private Echo oldestInChunk(EchoLocation location) {
    return spatialIndex.inChunk(location.worldId(), location.x(), location.z()).stream()
        .map(echoes::get)
        .filter(echo -> echo != null && !"true".equalsIgnoreCase(echo.metadata().get("protected")))
        .min(Comparator.comparingLong(Echo::createdAtMillis))
        .orElse(null);
  }

  private Optional<Echo> oldestGlobal() {
    return echoes.values().stream()
        .filter(echo -> !"true".equalsIgnoreCase(echo.metadata().get("protected")))
        .min(Comparator.comparingLong(Echo::createdAtMillis));
  }

  private void runExpirationCleanup() {
    if (cleanupRunning) {
      return;
    }
    cleanupRunning = true;
    List<Echo> expired = new ArrayList<>();
    for (Echo echo : echoes.values()) {
      if (echo.isExpired()) {
        expired.add(echo);
      }
    }
    if (expired.isEmpty()) {
      cleanupRunning = false;
      databaseService.purgeExpired();
      return;
    }
    CompletableFuture<?>[] deletions =
        expired.stream()
            .map(echo -> delete(echo, EchoDeletionReason.EXPIRATION).toCompletableFuture())
            .toArray(CompletableFuture[]::new);
    CompletableFuture.allOf(deletions)
        .whenComplete(
            (ignored, throwable) ->
                Bukkit.getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          cleanupRunning = false;
                          if (throwable != null) {
                            plugin
                                .getLogger()
                                .log(
                                    Level.WARNING,
                                    "Expiration cleanup finished with errors.",
                                    throwable);
                            return;
                          }
                          plugin
                              .getLogger()
                              .info(
                                  "Expiration cleanup removed "
                                      + expired.size()
                                      + " Echo(es). "
                                      + debugSummary());
                          databaseService.purgeExpired();
                        }));
  }

  private void count(EchoCreationStatus status) {
    creationCounters.get(status).increment();
  }

  private void warnUnresolvedWorld(Echo echo) {
    if (unresolvedWorldWarnings.add(echo.location().worldId())) {
      plugin
          .getLogger()
          .warning(
              "Could not activate Echo "
                  + echo.id()
                  + " because world UUID "
                  + echo.location().worldId()
                  + " ("
                  + echo.location().worldName()
                  + ") is unavailable. The database record was preserved.");
    }
  }

  private static boolean sameWorld(Location first, Location second) {
    return first != null
        && second != null
        && first.getWorld() != null
        && second.getWorld() != null
        && first.getWorld().getUID().equals(second.getWorld().getUID());
  }
}
