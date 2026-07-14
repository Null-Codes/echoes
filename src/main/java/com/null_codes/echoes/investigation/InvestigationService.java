package com.null_codes.echoes.investigation;

import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.db.DatabaseService;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.service.ReplayPlaybackService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class InvestigationService implements Listener {
  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final DatabaseService databaseService;
  private final ReplayPlaybackService replayPlaybackService;
  private final Map<UUID, InvestigationSession> sessions = new ConcurrentHashMap<>();
  private BukkitTask cleanupTask;
  private boolean acceptingSessions = true;

  public InvestigationService(
      JavaPlugin plugin,
      EchoesConfig config,
      DatabaseService databaseService,
      ReplayPlaybackService replayPlaybackService) {
    this.plugin = plugin;
    this.config = config;
    this.databaseService = databaseService;
    this.replayPlaybackService = replayPlaybackService;
  }

  public InvestigationSession start(Player investigator) {
    if (!acceptingSessions) {
      return null;
    }
    InvestigationSession existing = sessions.get(investigator.getUniqueId());
    if (existing != null && !config.investigationReplaceExistingSession()) {
      return existing;
    }
    if (existing == null && sessions.size() >= config.investigationMaxConcurrentSessions()) {
      return null;
    }
    if (existing != null) {
      cleanup(investigator.getUniqueId());
    }
    InvestigationSession session =
        new InvestigationSession(
            UUID.randomUUID(),
            investigator.getUniqueId(),
            System.currentTimeMillis(),
            config.investigationDefaultPlaybackSpeed());
    sessions.put(investigator.getUniqueId(), session);
    return session;
  }

  public Optional<InvestigationSession> session(UUID investigatorId) {
    return Optional.ofNullable(sessions.get(investigatorId));
  }

  public CompletableFuture<SearchResult> search(UUID investigatorId, EchoQuery requestedQuery) {
    InvestigationSession session = sessions.get(investigatorId);
    if (session == null) {
      return CompletableFuture.completedFuture(SearchResult.missingSession());
    }
    session.touch(System.currentTimeMillis());
    EchoQuery query = clamp(requestedQuery);
    long generation = session.nextGeneration();
    return databaseService
        .queryEchoes(query)
        .handle(
            (result, throwable) -> {
              InvestigationSession current = sessions.get(investigatorId);
              if (current == null) {
                return SearchResult.missingSession();
              }
              if (!current.sessionId().equals(session.sessionId())
                  || !current.isCurrent(generation)) {
                return SearchResult.stale();
              }
              if (throwable != null) {
                current.playbackState(InvestigationPlaybackState.FAILED);
                return SearchResult.failed(throwable);
              }
              current.applyResult(result);
              current.touch(System.currentTimeMillis());
              return SearchResult.success(result);
            });
  }

  public boolean select(UUID investigatorId, int oneBasedIndex) {
    InvestigationSession session = sessions.get(investigatorId);
    if (session == null) {
      return false;
    }
    session.touch(System.currentTimeMillis());
    return session.selectVisible(oneBasedIndex);
  }

  public CompletableFuture<SearchResult> buildReplayDataset(UUID investigatorId) {
    InvestigationSession session = sessions.get(investigatorId);
    if (session == null || session.selectedEcho() == null) {
      return CompletableFuture.completedFuture(SearchResult.missingSelection());
    }
    Echo selected = session.selectedEcho();
    long window = config.investigationReplayWindowMillis();
    EchoQuery query =
        new EchoQuery(
            selected.victimName(),
            selected.location().worldName(),
            selected.type(),
            selected.location().worldId(),
            selected.location().x(),
            selected.location().y(),
            selected.location().z(),
            config.investigationReplayRadius(),
            selected.createdAtMillis() - window,
            selected.createdAtMillis() + window,
            1,
            config.investigationMaxReplayRecords(),
            EchoQuery.SortDirection.ASCENDING);
    session.playbackState(InvestigationPlaybackState.LOADING);
    return search(investigatorId, query)
        .thenApply(
            result -> {
              if (result.status() == SearchStatus.SUCCESS) {
                List<Echo> dataset = result.result().echoes();
                session.setReplayDataset(dataset.isEmpty() ? List.of(selected) : dataset);
              }
              return result;
            });
  }

  public boolean playDataset(Player investigator) {
    InvestigationSession session = sessions.get(investigator.getUniqueId());
    if (session == null || session.replayDataset().isEmpty()) {
      return false;
    }
    session.playbackState(InvestigationPlaybackState.PLAYING);
    session.playbackIndex(Math.min(session.playbackIndex(), session.replayDataset().size() - 1));
    return playCurrent(investigator, session);
  }

  public boolean playSelected(Player investigator) {
    InvestigationSession session = sessions.get(investigator.getUniqueId());
    if (session == null || session.selectedEcho() == null) {
      return false;
    }
    session.setReplayDataset(List.of(session.selectedEcho()));
    session.playbackState(InvestigationPlaybackState.PLAYING);
    return playCurrent(investigator, session);
  }

  public void pause(UUID investigatorId) {
    InvestigationSession session = sessions.get(investigatorId);
    if (session != null) {
      session.playbackState(InvestigationPlaybackState.PAUSED);
      replayPlaybackService.pause(investigatorId);
    }
  }

  public void resume(UUID investigatorId) {
    InvestigationSession session = sessions.get(investigatorId);
    if (session != null) {
      session.playbackState(InvestigationPlaybackState.PLAYING);
      replayPlaybackService.resume(investigatorId);
    }
  }

  public void stopReplay(UUID investigatorId) {
    InvestigationSession session = sessions.get(investigatorId);
    if (session != null) {
      session.playbackState(InvestigationPlaybackState.STOPPED);
      replayPlaybackService.stop(investigatorId);
    }
  }

  public boolean speed(UUID investigatorId, double speed) {
    if (!config.isAllowedInvestigationPlaybackSpeed(speed)) {
      return false;
    }
    InvestigationSession session = sessions.get(investigatorId);
    if (session == null) {
      return false;
    }
    session.playbackSpeed(speed);
    replayPlaybackService.setSpeed(investigatorId, speed);
    return true;
  }

  public void next(Player investigator) {
    step(investigator, 1);
  }

  public void previous(Player investigator) {
    step(investigator, -1);
  }

  public void exit(UUID investigatorId) {
    cleanup(investigatorId);
  }

  public void startCleanupTask() {
    stopCleanupTask();
    cleanupTask =
        Bukkit.getScheduler().runTaskTimer(plugin, this::expireSessions, 20L * 60L, 20L * 60L);
  }

  public void stopAll() {
    acceptingSessions = false;
    stopCleanupTask();
    for (UUID investigatorId : List.copyOf(sessions.keySet())) {
      cleanup(investigatorId);
    }
  }

  public int activeSessionCount() {
    return sessions.size();
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    cleanup(event.getPlayer().getUniqueId());
  }

  @EventHandler
  public void onChangedWorld(PlayerChangedWorldEvent event) {
    if (config.investigationStopOnWorldChange()) {
      cleanup(event.getPlayer().getUniqueId());
    }
  }

  private boolean playCurrent(Player investigator, InvestigationSession session) {
    Echo echo = session.replayDataset().get(session.playbackIndex());
    return replayPlaybackService.play(
        investigator,
        echo,
        session.playbackSpeed(),
        () ->
            Bukkit.getScheduler()
                .runTask(
                    plugin,
                    () -> playNextIfCurrent(investigator.getUniqueId(), session.sessionId())));
  }

  private void playNextIfCurrent(UUID investigatorId, UUID sessionId) {
    InvestigationSession session = sessions.get(investigatorId);
    Player investigator = Bukkit.getPlayer(investigatorId);
    if (session == null
        || !session.sessionId().equals(sessionId)
        || investigator == null
        || !investigator.isOnline()
        || session.playbackState() != InvestigationPlaybackState.PLAYING) {
      return;
    }
    int nextIndex = session.playbackIndex() + 1;
    if (nextIndex >= session.replayDataset().size()) {
      session.playbackState(InvestigationPlaybackState.COMPLETED);
      return;
    }
    session.playbackIndex(nextIndex);
    playCurrent(investigator, session);
  }

  private void step(Player investigator, int amount) {
    InvestigationSession session = sessions.get(investigator.getUniqueId());
    if (session == null || session.replayDataset().isEmpty()) {
      return;
    }
    int nextIndex =
        Math.max(0, Math.min(session.replayDataset().size() - 1, session.playbackIndex() + amount));
    session.playbackIndex(nextIndex);
    replayPlaybackService.stop(investigator.getUniqueId());
    session.playbackState(InvestigationPlaybackState.PLAYING);
    playCurrent(investigator, session);
  }

  private EchoQuery clamp(EchoQuery query) {
    int pageSize = Math.min(query.pageSize(), config.investigationSearchPageSize());
    double radius = Math.min(query.radiusBlocks(), config.investigationMaxRadius());
    long maxWindow = config.investigationMaxTimeWindowMillis();
    Long from = query.fromMillis();
    Long to = query.toMillis();
    if (from != null && to != null && to - from > maxWindow) {
      to = from + maxWindow;
    }
    return new EchoQuery(
        query.playerToken(),
        query.worldToken(),
        query.type(),
        query.radiusWorldId(),
        query.radiusX(),
        query.radiusY(),
        query.radiusZ(),
        radius,
        from,
        to,
        query.page(),
        pageSize,
        query.sortDirection());
  }

  private void expireSessions() {
    long now = System.currentTimeMillis();
    long timeout = Duration.ofSeconds(config.investigationSessionTimeoutSeconds()).toMillis();
    for (InvestigationSession session : List.copyOf(sessions.values())) {
      if (session.isExpired(now, timeout)) {
        cleanup(session.investigatorId());
      }
    }
  }

  private void cleanup(UUID investigatorId) {
    InvestigationSession session = sessions.remove(investigatorId);
    if (session == null) {
      return;
    }
    replayPlaybackService.stop(investigatorId);
    session.cleanup();
  }

  private void stopCleanupTask() {
    if (cleanupTask != null) {
      cleanupTask.cancel();
      cleanupTask = null;
    }
  }

  public record SearchResult(SearchStatus status, EchoQueryResult result, Throwable throwable) {
    public static SearchResult success(EchoQueryResult result) {
      return new SearchResult(SearchStatus.SUCCESS, result, null);
    }

    public static SearchResult stale() {
      return new SearchResult(SearchStatus.STALE, null, null);
    }

    public static SearchResult missingSession() {
      return new SearchResult(SearchStatus.MISSING_SESSION, null, null);
    }

    public static SearchResult missingSelection() {
      return new SearchResult(SearchStatus.MISSING_SELECTION, null, null);
    }

    public static SearchResult failed(Throwable throwable) {
      return new SearchResult(SearchStatus.FAILED, null, throwable);
    }
  }

  public enum SearchStatus {
    SUCCESS,
    STALE,
    MISSING_SESSION,
    MISSING_SELECTION,
    FAILED
  }
}
