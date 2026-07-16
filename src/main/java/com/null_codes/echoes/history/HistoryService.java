package com.null_codes.echoes.history;

import com.null_codes.echoes.api.EchoesHistoryApi;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class HistoryService implements EchoesHistoryApi {
  private final JavaPlugin plugin;
  private final HistoryRepository repository;
  private final ConcurrentLinkedQueue<HistoryEvent> pending = new ConcurrentLinkedQueue<>();
  private final AtomicInteger pendingSize = new AtomicInteger();
  private final Set<HistoryEventListener> listeners = ConcurrentHashMap.newKeySet();
  private final AtomicBoolean flushRunning = new AtomicBoolean();
  private final LongAdder accepted = new LongAdder();
  private final LongAdder persisted = new LongAdder();
  private final LongAdder dropped = new LongAdder();
  private volatile HistorySettings settings;
  private BukkitTask flushTask;
  private BukkitTask cleanupTask;

  public HistoryService(JavaPlugin plugin, HistoryRepository repository) {
    this.plugin = plugin;
    this.repository = repository;
    this.settings = HistorySettings.from(plugin.getConfig());
  }

  public void start() {
    restart();
  }

  public void restart() {
    stopTasks();
    settings = HistorySettings.from(plugin.getConfig());
    if (!settings.enabled()) {
      return;
    }
    flushTask =
        Bukkit.getScheduler()
            .runTaskTimerAsynchronously(
                plugin, this::flush, settings.flushIntervalTicks(), settings.flushIntervalTicks());
    long cleanupTicks = Math.max(20L, settings.cleanupIntervalMinutes() * 60L * 20L);
    cleanupTask =
        Bukkit.getScheduler()
            .runTaskTimerAsynchronously(plugin, this::purgeExpired, cleanupTicks, cleanupTicks);
  }

  public void shutdown() {
    stopTasks();
    flush().toCompletableFuture().join();
  }

  public boolean publish(HistoryEvent event) {
    if (!settings.records(event.type())) {
      return false;
    }
    if (pendingSize.incrementAndGet() > settings.maximumQueueSize()) {
      pendingSize.decrementAndGet();
      dropped.increment();
      return false;
    }
    pending.add(event);
    accepted.increment();
    for (HistoryEventListener listener : listeners) {
      try {
        listener.onHistoryEvent(event);
      } catch (RuntimeException exception) {
        plugin.getLogger().log(Level.WARNING, "A history event listener failed.", exception);
      }
    }
    if (pendingSize.get() >= settings.batchSize()) {
      flush();
    }
    return true;
  }

  public CompletionStage<Void> flush() {
    if (!flushRunning.compareAndSet(false, true)) {
      return CompletableFuture.completedFuture(null);
    }
    List<HistoryEvent> batch = new ArrayList<>(settings.batchSize());
    while (batch.size() < settings.batchSize()) {
      HistoryEvent event = pending.poll();
      if (event == null) {
        break;
      }
      pendingSize.decrementAndGet();
      batch.add(event);
    }
    if (batch.isEmpty()) {
      flushRunning.set(false);
      return CompletableFuture.completedFuture(null);
    }
    return repository
        .saveAll(batch)
        .whenComplete(
            (ignored, throwable) -> {
              flushRunning.set(false);
              if (throwable == null) {
                persisted.add(batch.size());
              }
              if (!pending.isEmpty()) {
                flush();
              }
            });
  }

  @Override
  public CompletionStage<Void> record(HistoryEvent event) {
    return publish(event)
        ? CompletableFuture.completedFuture(null)
        : CompletableFuture.failedFuture(
            new IllegalStateException("History recording is disabled or its queue is full."));
  }

  @Override
  public CompletionStage<HistoryPage> query(HistoryQuery query) {
    return repository.query(query);
  }

  public CompletionStage<Long> purgeBefore(long cutoffMillis) {
    return repository.deleteBefore(cutoffMillis);
  }

  @Override
  public CompletionStage<HistoryStorageStats> storageStats() {
    return repository.stats();
  }

  @Override
  public void subscribe(HistoryEventListener listener) {
    listeners.add(listener);
  }

  @Override
  public void unsubscribe(HistoryEventListener listener) {
    listeners.remove(listener);
  }

  public HistorySettings settings() {
    return settings;
  }

  public String debugSummary() {
    return "queued="
        + pendingSize.get()
        + ", accepted="
        + accepted.sum()
        + ", persisted="
        + persisted.sum()
        + ", dropped="
        + dropped.sum();
  }

  private void purgeExpired() {
    if (settings.retentionDays() <= 0) {
      return;
    }
    long cutoff = System.currentTimeMillis() - Duration.ofDays(settings.retentionDays()).toMillis();
    repository
        .deleteBefore(cutoff)
        .thenAccept(
            count -> {
              if (count > 0) {
                plugin.getLogger().info("History retention removed " + count + " event(s).");
              }
            });
  }

  private void stopTasks() {
    if (flushTask != null) {
      flushTask.cancel();
      flushTask = null;
    }
    if (cleanupTask != null) {
      cleanupTask.cancel();
      cleanupTask = null;
    }
  }
}
