package com.null_codes.echoes.service;

import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.model.ReplayFrame;
import com.null_codes.echoes.replay.ReplayBuffer;
import com.null_codes.echoes.replay.ReplayItemDrop;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class ReplayRecorderService implements Listener {
  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final Map<UUID, ReplayBuffer> buffers = new HashMap<>();
  private BukkitTask task;

  public ReplayRecorderService(JavaPlugin plugin, EchoesConfig config) {
    this.plugin = plugin;
    this.config = config;
  }

  public void start() {
    stop();
    if (!config.recordingEnabled()) {
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (config.isWorldEnabled(player.getWorld())) {
        buffers.put(player.getUniqueId(), new ReplayBuffer(config.maxRecordedFrames()));
      }
    }
    task =
        Bukkit.getScheduler()
            .runTaskTimer(
                plugin,
                this::recordOnlinePlayers,
                config.recordingIntervalTicks(),
                config.recordingIntervalTicks());
  }

  public void restart() {
    start();
  }

  public void stop() {
    if (task != null) {
      task.cancel();
      task = null;
    }
    buffers.clear();
  }

  public List<ReplayFrame> copyBuffer(UUID playerId) {
    ReplayBuffer buffer = buffers.get(playerId);
    if (buffer == null || buffer.size() == 0) {
      return List.of();
    }
    return buffer.snapshot();
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    if (config.recordingEnabled() && config.isWorldEnabled(event.getPlayer().getWorld())) {
      buffers.put(event.getPlayer().getUniqueId(), new ReplayBuffer(config.maxRecordedFrames()));
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDrop(PlayerDropItemEvent event) {
    Player player = event.getPlayer();
    if (!config.recordingEnabled() || !config.isWorldEnabled(player.getWorld())) {
      return;
    }
    ReplayBuffer buffer =
        buffers.compute(
            player.getUniqueId(),
            (ignored, existing) ->
                existing == null || existing.capacity() != config.maxRecordedFrames()
                    ? new ReplayBuffer(config.maxRecordedFrames())
                    : existing);
    buffer.add(ReplayFrame.capture(player, List.of(ReplayItemDrop.capture(event.getItemDrop()))));
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    buffers.remove(event.getPlayer().getUniqueId());
  }

  private void recordOnlinePlayers() {
    if (!config.recordingEnabled()) {
      return;
    }
    int maxFrames = config.maxRecordedFrames();
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (!config.isWorldEnabled(player.getWorld())) {
        buffers.remove(player.getUniqueId());
        continue;
      }
      ReplayBuffer buffer =
          buffers.compute(
              player.getUniqueId(),
              (ignored, existing) -> {
                if (existing == null || existing.capacity() != maxFrames) {
                  return new ReplayBuffer(maxFrames);
                }
                return existing;
              });
      buffer.add(ReplayFrame.capture(player));
    }
  }
}
