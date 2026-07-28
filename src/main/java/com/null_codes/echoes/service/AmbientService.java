package com.null_codes.echoes.service;

import com.null_codes.echoes.ambient.AmbientMemoryCandidate;
import com.null_codes.echoes.ambient.AmbientMemoryCluster;
import com.null_codes.echoes.ambient.AmbientMemoryClusterer;
import com.null_codes.echoes.ambient.AmbientMemoryEligibilityPolicy;
import com.null_codes.echoes.ambient.AmbientMemorySettings;
import com.null_codes.echoes.ambient.AmbientSignificance;
import com.null_codes.echoes.ambient.AmbientSignificanceScorer;
import com.null_codes.echoes.ambient.MemoryTier;
import com.null_codes.echoes.ambient.PlayerMemoryState;
import com.null_codes.echoes.ambient.PublicHistoryFilter;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.landmark.Landmark;
import com.null_codes.echoes.landmark.LandmarkService;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.util.MessageUtil;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class AmbientService {
  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final EchoService echoService;
  private final DiscoveryService discoveryService;
  private final LandmarkService landmarkService;
  private final Map<UUID, PlayerMemoryState> playerStates = new HashMap<>();
  private final Map<UUID, Map<UUID, Long>> landmarkEntryTimes = new HashMap<>();
  private BukkitTask discoveryTask;
  private BukkitTask ambientTask;

  public AmbientService(
      JavaPlugin plugin,
      EchoesConfig config,
      EchoService echoService,
      DiscoveryService discoveryService,
      LandmarkService landmarkService) {
    this.plugin = plugin;
    this.config = config;
    this.echoService = echoService;
    this.discoveryService = discoveryService;
    this.landmarkService = landmarkService;
  }

  public void start() {
    stop();
    discoveryTask =
        Bukkit.getScheduler()
            .runTaskTimer(
                plugin,
                this::checkDiscoveries,
                config.discoveryCheckIntervalTicks(),
                config.discoveryCheckIntervalTicks());
    ambientTask =
        Bukkit.getScheduler()
            .runTaskTimer(
                plugin,
                this::pulseAmbientMemories,
                config.ambientIntervalTicks(),
                config.ambientIntervalTicks());
  }

  public void restart() {
    start();
  }

  public void stop() {
    if (discoveryTask != null) {
      discoveryTask.cancel();
      discoveryTask = null;
    }
    if (ambientTask != null) {
      ambientTask.cancel();
      ambientTask = null;
    }
    playerStates.values().forEach(PlayerMemoryState::clear);
    playerStates.clear();
    landmarkEntryTimes.clear();
  }

  private void checkDiscoveries() {
    if (!config.discoveryEnabled()) {
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (!canReceiveEchoFeatures(player)) {
        continue;
      }
      List<Echo> nearby = echoService.nearby(player.getLocation(), config.discoveryRadius(), 1);
      if (nearby.isEmpty()) {
        continue;
      }
      Echo echo = nearby.getFirst();
      if (!discoveryService.hasDiscovered(echo.id(), player.getUniqueId())) {
        discoveryService.markDiscovered(echo.id(), player);
        MessageUtil.sendConfMsg(player, config, "messages.discovery");
        playDiscoverySound(player, echo);
      }
    }
  }

  private void playDiscoverySound(Player player, Echo echo) {
    if (!config.discoverySoundEnabled()) {
      return;
    }
    Sound sound = parseSound(config.discoverySound());
    Location location = echo.location().toLocation();
    if (sound != null && location != null && sameWorld(player.getLocation(), location)) {
      player.playSound(
          location, sound, config.discoverySoundVolume(), config.discoverySoundPitch());
    }
  }

  private void pulseAmbientMemories() {
    if (!config.ambientEnabled()) {
      return;
    }
    long now = System.currentTimeMillis();
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (!canReceiveEchoFeatures(player)) {
        continue;
      }
      showLandmarkEntryIfNeeded(player, now);
      if (!config.ambientMemoriesEnabled() || !player.hasPermission("echoes.memories.receive")) {
        continue;
      }
      PlayerMemoryState state =
          playerStates.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerMemoryState());
      int cellSize = config.ambientMemoryMovementThresholdBlocks();
      Location location = player.getLocation();
      int cellX = Math.floorDiv(location.getBlockX(), cellSize);
      int cellZ = Math.floorDiv(location.getBlockZ(), cellSize);
      if (!state.shouldCheck(cellX, cellZ, now, config.ambientMemoryPlayerCooldownMillis())) {
        continue;
      }
      AmbientMemoryCandidate candidate = chooseCandidate(player, state, now);
      if (candidate != null) {
        presentMemory(player, candidate, state, now);
      }
    }
  }

  private AmbientMemoryCandidate chooseCandidate(Player player, PlayerMemoryState state, long now) {
    AmbientMemorySettings settings = config.ambientMemorySettings();
    AmbientSignificanceScorer scorer = new AmbientSignificanceScorer(settings);
    AmbientMemoryEligibilityPolicy policy = new AmbientMemoryEligibilityPolicy(config, settings);
    AmbientMemoryClusterer clusterer =
        new AmbientMemoryClusterer(
            config.ambientRadius(),
            config.ambientMemoryClusterWindowMillis(),
            config.ambientMemoryCandidateLimit(),
            scorer);
    List<Echo> nearby =
        echoService.nearby(
            player.getLocation(), config.ambientRadius(), config.ambientMemoryCandidateLimit());
    return nearby.stream()
        .map(
            echo -> {
              AmbientMemoryCluster cluster = clusterer.clusterAround(echo, nearby, now);
              AmbientSignificance significance = cluster.significance();
              boolean recentlyShown =
                  state.recentlyShown(
                      echo.id(), now, config.ambientMemoryRediscoveryCooldownMillis());
              AmbientMemoryEligibilityPolicy.EligibilityResult result =
                  policy.evaluate(echo, significance, now, recentlyShown);
              if (!result.eligible()) {
                return null;
              }
              return new AmbientMemoryCandidate(echo, cluster.echoes(), significance);
            })
        .filter(Objects::nonNull)
        .max(Comparator.comparingDouble(candidate -> candidate.significance().score()))
        .orElse(null);
  }

  private void presentMemory(
      Player player, AmbientMemoryCandidate candidate, PlayerMemoryState state, long now) {
    if (ThreadLocalRandom.current().nextDouble() > config.ambientChance()) {
      return;
    }
    Location location = candidate.echo().location().toLocation();
    if (location == null
        || location.getWorld() == null
        || !sameWorld(player.getLocation(), location)) {
      return;
    }
    state.remember(candidate.echo().id(), now, config.ambientMemoryRecentLimit());
    PublicHistoryFilter filter = new PublicHistoryFilter(config.ambientPublicParticipantNames());
    boolean showNames = player.hasPermission("echoes.memories.participants");
    if (config.ambientMemoryTextEnabled()) {
      player.sendActionBar(MessageUtil.color(memoryText(candidate, filter, showNames)));
    }
    if (config.ambientMemoryParticlesEnabled()) {
      player.spawnParticle(
          parseParticle(config.ambientParticle()),
          location.clone().add(0.0D, 1.0D, 0.0D),
          particleCount(candidate.significance().tier()),
          0.7D,
          0.35D,
          0.7D,
          0.01D);
    }
    if (config.ambientMemorySoundEnabled()) {
      Sound sound = parseSound(config.ambientSound());
      if (sound != null
          && ThreadLocalRandom.current().nextDouble() <= config.ambientSoundChance()) {
        player.playSound(location, sound, config.ambientSoundVolume(), config.ambientSoundPitch());
      }
    }
  }

  private String memoryText(
      AmbientMemoryCandidate candidate, PublicHistoryFilter filter, boolean showNames) {
    String actor = filter.actorName(candidate.echo(), showNames);
    return switch (candidate.significance().tier()) {
      case TRACE -> "&8A faint memory lingers here.";
      case MEMORY -> "&7The world remembers &f" + actor + "&7 here.";
      case MAJOR_MEMORY -> "&7A strong Echo of &f" + actor + "&7 passes through this place.";
      case HISTORIC_EVENT -> "&6History feels close: &f" + actor + "&6 left a lasting Echo here.";
    };
  }

  private int particleCount(MemoryTier tier) {
    int base = Math.max(1, config.ambientParticleCount());
    return switch (tier) {
      case TRACE -> base;
      case MEMORY -> base * 2;
      case MAJOR_MEMORY -> base * 3;
      case HISTORIC_EVENT -> base * 4;
    };
  }

  private void showLandmarkEntryIfNeeded(Player player, long now) {
    if (!config.landmarksEnabled() || !player.hasPermission("echoes.landmark.view")) {
      return;
    }
    List<Landmark> nearby =
        landmarkService.nearby(player.getLocation(), config.landmarkDiscoveryRadius(), false);
    if (nearby.isEmpty()) {
      return;
    }
    Landmark landmark = nearby.getFirst();
    Map<UUID, Long> playerLandmarks =
        landmarkEntryTimes.computeIfAbsent(player.getUniqueId(), ignored -> new HashMap<>());
    Long last = playerLandmarks.get(landmark.id());
    if (last != null && now - last < config.landmarkEntryCooldownMillis()) {
      return;
    }
    playerLandmarks.put(landmark.id(), now);
    player.sendActionBar(
        MessageUtil.color("&6" + landmark.displayName() + " &8- &7" + landmark.summary()));
  }

  private boolean canReceiveEchoFeatures(Player player) {
    return player.hasPermission("echoes.discover")
        && discoveryService.discoveryEnabled(player)
        && config.isWorldEnabled(player.getWorld());
  }

  private boolean sameWorld(Location first, Location second) {
    return first.getWorld() != null
        && second.getWorld() != null
        && first.getWorld().getUID().equals(second.getWorld().getUID());
  }

  private Particle parseParticle(String configured) {
    try {
      return Registry.PARTICLE_TYPE.get(
          NamespacedKey.minecraft(configured.toLowerCase(Locale.ROOT)));
    } catch (IllegalArgumentException exception) {
      return Particle.SOUL_FIRE_FLAME;
    }
  }

  private Sound parseSound(String configured) {
    if (configured == null || configured.isBlank()) {
      return null;
    }
    try {
      return Registry.SOUNDS.get(NamespacedKey.minecraft(configured));
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }
}
