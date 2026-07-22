package com.null_codes.echoes.service;

import com.null_codes.echoes.db.DatabaseService;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class DiscoveryService {
  private final JavaPlugin plugin;
  private final DatabaseService databaseService;
  private final Map<UUID, Set<UUID>> discoveredByEcho = new ConcurrentHashMap<>();
  private final Set<UUID> disabledPlayers = ConcurrentHashMap.newKeySet();

  public DiscoveryService(JavaPlugin plugin, DatabaseService databaseService) {
    this.plugin = plugin;
    this.databaseService = databaseService;
  }

  public void loadFromStorage() {
    databaseService
        .loadDiscoveries()
        .thenAccept(
            discoveries ->
                Bukkit.getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          discoveredByEcho.clear();
                          discoveries.forEach(
                              (echoId, players) ->
                                  discoveredByEcho.put(
                                      echoId, ConcurrentHashMap.newKeySet(players.size())));
                          discoveries.forEach(
                              (echoId, players) -> discoveredByEcho.get(echoId).addAll(players));
                        }))
        .exceptionally(
            throwable -> {
              plugin.getLogger().log(Level.SEVERE, "Could not load echo discoveries.", throwable);
              return null;
            });
    databaseService
        .loadDisabledPlayers()
        .thenAccept(
            disabled ->
                Bukkit.getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          disabledPlayers.clear();
                          disabledPlayers.addAll(disabled);
                        }))
        .exceptionally(
            throwable -> {
              plugin
                  .getLogger()
                  .log(Level.SEVERE, "Could not load player Echoes settings.", throwable);
              return null;
            });
  }

  public boolean hasDiscovered(UUID echoId, UUID playerId) {
    return discoveredByEcho.getOrDefault(echoId, Set.of()).contains(playerId);
  }

  public void markDiscovered(UUID echoId, Player player) {
    Set<UUID> players =
        discoveredByEcho.computeIfAbsent(echoId, ignored -> ConcurrentHashMap.newKeySet());
    if (players.add(player.getUniqueId())) {
      databaseService.saveDiscovery(echoId, player.getUniqueId());
    }
  }

  public void forgetEcho(UUID echoId) {
    discoveredByEcho.remove(echoId);
  }

  public boolean discoveryEnabled(Player player) {
    return !disabledPlayers.contains(player.getUniqueId());
  }

  public boolean toggle(Player player) {
    UUID playerId = player.getUniqueId();
    boolean enabled;
    if (disabledPlayers.remove(playerId)) {
      enabled = true;
    } else {
      disabledPlayers.add(playerId);
      enabled = false;
    }
    databaseService.saveDiscoveryEnabled(playerId, enabled);
    return enabled;
  }
}
