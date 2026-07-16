package com.null_codes.echoes.history;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class HistoryAmbientService {
  private final JavaPlugin plugin;
  private final HistoryService history;
  private final Map<ViewerMemory, Long> cooldowns = new ConcurrentHashMap<>();
  private final Map<UUID, List<Entity>> active = new ConcurrentHashMap<>();
  private BukkitTask task;

  public HistoryAmbientService(JavaPlugin plugin, HistoryService history) {
    this.plugin = plugin;
    this.history = history;
  }

  public void start() {
    stop();
    if (!plugin.getConfig().getBoolean("history.ambient.enabled", true)) {
      return;
    }
    long interval =
        Math.max(20L, plugin.getConfig().getLong("history.ambient.interval-ticks", 200L));
    task = Bukkit.getScheduler().runTaskTimer(plugin, this::scan, interval, interval);
  }

  public void stop() {
    if (task != null) {
      task.cancel();
      task = null;
    }
    for (List<Entity> entities : active.values()) {
      entities.forEach(Entity::remove);
    }
    active.clear();
    cooldowns.clear();
  }

  private void scan() {
    double chance = plugin.getConfig().getDouble("history.ambient.chance", 0.2D);
    if (chance <= 0.0D) {
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (!player.hasPermission("echoes.memories.receive")
          || active.containsKey(player.getUniqueId())
          || ThreadLocalRandom.current().nextDouble() > chance) {
        continue;
      }
      queryCandidate(player);
    }
    long now = System.currentTimeMillis();
    cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
  }

  private void queryCandidate(Player player) {
    Location location = player.getLocation();
    double radius = plugin.getConfig().getDouble("history.ambient.radius-blocks", 36.0D);
    HistoryQuery query =
        new HistoryQuery(
            java.util.Set.of(),
            null,
            null,
            location.getWorld().getUID(),
            location.getX(),
            location.getY(),
            location.getZ(),
            radius,
            null,
            System.currentTimeMillis() - 5_000L,
            null,
            0,
            12,
            HistoryQuery.Sort.SIGNIFICANCE);
    history
        .query(query)
        .thenAccept(
            page ->
                page.events().stream()
                    .filter(event -> event.actorId() != null)
                    .filter(
                        event ->
                            event.significance()
                                >= plugin
                                    .getConfig()
                                    .getDouble("history.ambient.minimum-significance", 15.0D))
                    .filter(
                        event ->
                            !cooldowns.containsKey(
                                new ViewerMemory(player.getUniqueId(), event.id())))
                    .findFirst()
                    .ifPresent(
                        event ->
                            Bukkit.getScheduler()
                                .runTask(plugin, () -> presentIfEligible(player, event))));
  }

  private void presentIfEligible(Player player, HistoryEvent event) {
    if (!player.isOnline()
        || active.containsKey(player.getUniqueId())
        || !player.getWorld().getUID().equals(event.worldId())) {
      return;
    }
    Location location =
        new Location(player.getWorld(), event.x(), event.y(), event.z(), 0.0F, 0.0F);
    Mannequin mannequin =
        player
            .getWorld()
            .spawn(
                location,
                Mannequin.class,
                entity -> {
                  entity.setPersistent(false);
                  entity.setVisibleByDefault(false);
                  entity.setGravity(false);
                  entity.setSilent(true);
                  entity.setInvulnerable(true);
                  entity.setImmovable(true);
                  entity.setAI(false);
                  entity.setCollidable(false);
                  entity.setCanPickupItems(false);
                  entity.setGlowing(true);
                  entity.setDescription(net.kyori.adventure.text.Component.empty());
                  entity.setProfile(
                      ResolvableProfile.resolvableProfile()
                          .uuid(event.actorId())
                          .name(profileName(event.actorName()))
                          .build());
                });
    TextDisplay label =
        player
            .getWorld()
            .spawn(
                location.clone().add(0.0D, 2.25D, 0.0D),
                TextDisplay.class,
                display -> {
                  display.setPersistent(false);
                  display.setVisibleByDefault(false);
                  display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                  display.setSeeThrough(true);
                  display.text(
                      net.kyori.adventure.text.Component.text(event.summary())
                          .color(net.kyori.adventure.text.format.NamedTextColor.GRAY));
                });
    player.showEntity(plugin, mannequin);
    player.showEntity(plugin, label);
    player.spawnParticle(
        Particle.SOUL_FIRE_FLAME,
        location.clone().add(0.0D, 1.0D, 0.0D),
        12,
        0.35D,
        0.8D,
        0.35D,
        0.01D);
    List<Entity> entities = new ArrayList<>(List.of(mannequin, label));
    active.put(player.getUniqueId(), entities);
    long cooldown =
        Math.max(
            60_000L, plugin.getConfig().getLong("history.ambient.cooldown-seconds", 3600L) * 1000L);
    cooldowns.put(
        new ViewerMemory(player.getUniqueId(), event.id()), System.currentTimeMillis() + cooldown);
    long lifetime =
        Math.max(20L, plugin.getConfig().getLong("history.ambient.lifetime-ticks", 100L));
    Bukkit.getScheduler()
        .runTaskLater(
            plugin,
            () -> {
              List<Entity> removed = active.remove(player.getUniqueId());
              if (removed != null) {
                removed.forEach(Entity::remove);
              }
            },
            lifetime);
  }

  private String profileName(String name) {
    if (name == null || name.isBlank()) {
      return "Echo";
    }
    return name.length() <= 16 ? name : name.substring(0, 16);
  }

  private record ViewerMemory(UUID viewerId, UUID eventId) {}
}
