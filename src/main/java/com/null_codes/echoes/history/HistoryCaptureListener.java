package com.null_codes.echoes.history;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.projectiles.ProjectileSource;

public final class HistoryCaptureListener implements Listener {
  private final HistoryService history;
  private final Map<UUID, Location> explorationCheckpoints = new ConcurrentHashMap<>();

  public HistoryCaptureListener(HistoryService history) {
    this.history = history;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onBlockPlace(BlockPlaceEvent event) {
    Block block = event.getBlockPlaced();
    publish(
        HistoryEventType.BLOCK_PLACE,
        block.getLocation(),
        event.getPlayer(),
        null,
        block.getType().getKey().asString(),
        event.getPlayer().getName() + " placed " + block.getType().name().toLowerCase(),
        5.0D,
        Map.of("replaced", event.getBlockReplacedState().getType().getKey().asString()));
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onBlockBreak(BlockBreakEvent event) {
    Block block = event.getBlock();
    publish(
        HistoryEventType.BLOCK_BREAK,
        block.getLocation(),
        event.getPlayer(),
        null,
        block.getType().getKey().asString(),
        event.getPlayer().getName() + " broke " + block.getType().name().toLowerCase(),
        5.0D,
        Map.of());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onBlockIgnite(BlockIgniteEvent event) {
    publish(
        HistoryEventType.BLOCK_IGNITE,
        event.getBlock().getLocation(),
        event.getPlayer(),
        null,
        event.getCause().name(),
        "A block was ignited by " + event.getCause().name().toLowerCase(),
        15.0D,
        Map.of());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onBlockBurn(BlockBurnEvent event) {
    publish(
        HistoryEventType.BLOCK_BURN,
        event.getBlock().getLocation(),
        null,
        null,
        event.getBlock().getType().getKey().asString(),
        "Fire destroyed " + event.getBlock().getType().name().toLowerCase(),
        12.0D,
        Map.of());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onExplosion(EntityExplodeEvent event) {
    publish(
        HistoryEventType.EXPLOSION,
        event.getLocation(),
        playerResponsible(event.getEntity()),
        null,
        event.getEntityType().getKey().asString(),
        "An explosion affected " + event.blockList().size() + " block(s)",
        Math.min(90.0D, 25.0D + event.blockList().size()),
        Map.of("blocks", Integer.toString(event.blockList().size())));
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onContainerOpen(InventoryOpenEvent event) {
    if (!(event.getPlayer() instanceof Player player)
        || event.getInventory().getLocation() == null) {
      return;
    }
    publish(
        HistoryEventType.CONTAINER_OPEN,
        event.getInventory().getLocation(),
        player,
        null,
        event.getInventory().getType().name(),
        player.getName() + " opened " + event.getInventory().getType().name().toLowerCase(),
        8.0D,
        Map.of());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onInteract(PlayerInteractEvent event) {
    if (event.getClickedBlock() == null) {
      return;
    }
    publish(
        HistoryEventType.PLAYER_INTERACT,
        event.getClickedBlock().getLocation(),
        event.getPlayer(),
        null,
        event.getClickedBlock().getType().getKey().asString(),
        event.getPlayer().getName() + " interacted with a block",
        2.0D,
        Map.of("action", event.getAction().name()));
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onJoin(PlayerJoinEvent event) {
    explorationCheckpoints.put(event.getPlayer().getUniqueId(), event.getPlayer().getLocation());
    publish(
        HistoryEventType.PLAYER_JOIN,
        event.getPlayer().getLocation(),
        event.getPlayer(),
        null,
        null,
        event.getPlayer().getName() + " entered the world",
        1.0D,
        Map.of());
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onQuit(PlayerQuitEvent event) {
    explorationCheckpoints.remove(event.getPlayer().getUniqueId());
    publish(
        HistoryEventType.PLAYER_QUIT,
        event.getPlayer().getLocation(),
        event.getPlayer(),
        null,
        null,
        event.getPlayer().getName() + " left the world",
        1.0D,
        Map.of());
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onMove(PlayerMoveEvent event) {
    if (!history.settings().records(HistoryEventType.PLAYER_DISCOVERY)
        || event.getTo().getWorld() != event.getFrom().getWorld()) {
      return;
    }
    Location checkpoint =
        explorationCheckpoints.computeIfAbsent(
            event.getPlayer().getUniqueId(), ignored -> event.getFrom().clone());
    double threshold = history.settings().explorationDistanceBlocks();
    if (checkpoint.distanceSquared(event.getTo()) < threshold * threshold) {
      return;
    }
    explorationCheckpoints.put(event.getPlayer().getUniqueId(), event.getTo().clone());
    publish(
        HistoryEventType.PLAYER_DISCOVERY,
        event.getTo(),
        event.getPlayer(),
        null,
        event.getTo().getChunk().getX() + "," + event.getTo().getChunk().getZ(),
        event.getPlayer().getName() + " explored new ground",
        7.0D,
        Map.of("biome", event.getTo().getBlock().getBiome().getKey().asString()));
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onAdvancement(PlayerAdvancementDoneEvent event) {
    String key = event.getAdvancement().getKey().asString();
    if (isRecipeAdvancementKey(key)) {
      return;
    }
    publish(
        HistoryEventType.PLAYER_ADVANCEMENT,
        event.getPlayer().getLocation(),
        event.getPlayer(),
        null,
        key,
        event.getPlayer().getName() + " completed " + key,
        30.0D,
        Map.of());
  }

  static boolean isRecipeAdvancementKey(String key) {
    int namespaceSeparator = key.indexOf(':');
    String path = namespaceSeparator < 0 ? key : key.substring(namespaceSeparator + 1);
    return path.startsWith("recipes/");
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDamage(EntityDamageByEntityEvent event) {
    if (!(event.getEntity() instanceof Player target)
        || event.getFinalDamage() < history.settings().minimumCombatDamage()) {
      return;
    }
    Player actor = playerResponsible(event.getDamager());
    if (actor == null || actor.equals(target)) {
      return;
    }
    publish(
        HistoryEventType.COMBAT_DAMAGE,
        target.getLocation(),
        actor,
        target,
        event.getCause().name(),
        actor.getName() + " fought " + target.getName(),
        Math.min(25.0D, 5.0D + event.getFinalDamage()),
        Map.of("damage", Double.toString(event.getFinalDamage())));
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onEntityDeath(EntityDeathEvent event) {
    if (!(event.getEntity() instanceof Boss)) {
      return;
    }
    Player killer = event.getEntity().getKiller();
    publish(
        HistoryEventType.BOSS_KILL,
        event.getEntity().getLocation(),
        killer,
        event.getEntity(),
        event.getEntityType().getKey().asString(),
        (killer == null ? "Someone" : killer.getName())
            + " defeated "
            + event.getEntityType().name().toLowerCase(),
        85.0D,
        Map.of());
  }

  private void publish(
      HistoryEventType type,
      Location location,
      Player actor,
      Entity target,
      String subject,
      String summary,
      double significance,
      Map<String, String> metadata) {
    if (!history.settings().records(type) || location.getWorld() == null) {
      return;
    }
    history.publish(
        new HistoryEvent(
            UUID.randomUUID(),
            type,
            System.currentTimeMillis(),
            location.getWorld().getUID(),
            location.getWorld().getName(),
            location.getX(),
            location.getY(),
            location.getZ(),
            actor == null ? null : actor.getUniqueId(),
            actor == null ? null : actor.getName(),
            target == null ? null : target.getUniqueId(),
            target == null ? null : target.getName(),
            subject,
            summary,
            "minecraft",
            significance,
            metadata));
  }

  private Player playerResponsible(Entity entity) {
    if (entity instanceof Player player) {
      return player;
    }
    if (entity instanceof Projectile projectile) {
      ProjectileSource shooter = projectile.getShooter();
      return shooter instanceof Player player ? player : null;
    }
    return null;
  }
}
