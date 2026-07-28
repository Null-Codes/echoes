package com.null_codes.echoes.service;

import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.model.ReplayFrame;
import com.null_codes.echoes.replay.ReplayAction;
import com.null_codes.echoes.replay.ReplayActionType;
import com.null_codes.echoes.replay.ReplayBuffer;
import com.null_codes.echoes.replay.ReplayEntitySnapshot;
import com.null_codes.echoes.replay.ReplayItemDrop;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class ReplayRecorderService implements Listener {
  private static final long RELEVANCE_TICKS = 40L;

  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final Map<UUID, ReplayBuffer> buffers = new HashMap<>();
  private final Map<UUID, Map<UUID, Long>> relevantEntities = new HashMap<>();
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
        buffers.put(player.getUniqueId(), newBuffer());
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
    relevantEntities.clear();
  }

  public List<ReplayFrame> copyBuffer(UUID playerId) {
    ReplayBuffer buffer = buffers.get(playerId);
    if (buffer == null || buffer.size() == 0) {
      return List.of();
    }
    return buffer.snapshot();
  }

  public void captureNow(Player player) {
    captureNow(player, List.of(), List.of());
  }

  public void captureNow(
      Player player, List<ReplayAction> actions, List<ReplayItemDrop> droppedItems) {
    if (!canRecord(player)) {
      return;
    }
    long tick = Bukkit.getCurrentTick();
    ReplayBuffer buffer = buffers.computeIfAbsent(player.getUniqueId(), ignored -> newBuffer());
    buffer.add(
        ReplayFrame.capture(player, tick, captureEntities(player, tick), actions, droppedItems));
  }

  public void markRelevant(Player observer, Entity entity) {
    if (observer == null || entity == null || observer.equals(entity)) {
      return;
    }
    long until = Bukkit.getCurrentTick() + RELEVANCE_TICKS;
    relevantEntities
        .computeIfAbsent(observer.getUniqueId(), ignored -> new HashMap<>())
        .put(entity.getUniqueId(), until);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onAnimation(PlayerAnimationEvent event) {
    ReplayActionType type =
        event.getAnimationType() == PlayerAnimationType.OFF_ARM_SWING
            ? ReplayActionType.SWING_OFF_HAND
            : ReplayActionType.SWING_MAIN_HAND;
    recordAction(type, event.getPlayer(), null);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDamage(EntityDamageEvent event) {
    if (!(event.getEntity() instanceof LivingEntity damaged) || event.getFinalDamage() <= 0.0D) {
      return;
    }
    Entity source = event.getDamageSource().getCausingEntity();
    recordAction(ReplayActionType.DAMAGE, damaged, source);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onDeath(EntityDeathEvent event) {
    recordAction(ReplayActionType.DEATH, event.getEntity(), null);
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onShootBow(EntityShootBowEvent event) {
    if (event.getProjectile() instanceof AbstractArrow arrow) {
      recordAction(ReplayActionType.SHOOT_ARROW, event.getEntity(), arrow);
    }
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    if (canRecord(event.getPlayer())) {
      buffers.put(event.getPlayer().getUniqueId(), newBuffer());
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDrop(PlayerDropItemEvent event) {
    captureNow(event.getPlayer(), List.of(), List.of(ReplayItemDrop.capture(event.getItemDrop())));
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    UUID playerId = event.getPlayer().getUniqueId();
    buffers.remove(playerId);
    relevantEntities.remove(playerId);
  }

  private void recordAction(ReplayActionType type, Entity actor, Entity target) {
    if (!config.recordingEnabled() || actor.getWorld() == null) {
      return;
    }
    long tick = Bukkit.getCurrentTick();
    Location location = actor.getLocation();
    double radiusSquared = config.recordingEntityRadius() * config.recordingEntityRadius();
    ReplayAction action =
        new ReplayAction(
            tick, type, actor.getUniqueId(), target == null ? null : target.getUniqueId());
    for (Player observer : Bukkit.getOnlinePlayers()) {
      if (!canRecord(observer)
          || !observer.getWorld().equals(actor.getWorld())
          || observer.getLocation().distanceSquared(location) > radiusSquared) {
        continue;
      }
      markRelevant(observer, actor);
      markRelevant(observer, target);
      if (target instanceof Projectile projectile
          && projectile.getShooter() instanceof Entity shooter) {
        markRelevant(observer, shooter);
      }
      captureNow(observer, List.of(action), List.of());
    }
  }

  private void recordOnlinePlayers() {
    if (!config.recordingEnabled()) {
      return;
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (!canRecord(player)) {
        buffers.remove(player.getUniqueId());
        relevantEntities.remove(player.getUniqueId());
        continue;
      }
      captureNow(player);
    }
  }

  private List<ReplayEntitySnapshot> captureEntities(Player subject, long tick) {
    double radius = config.recordingEntityRadius();
    if (radius <= 0.0D || config.recordingMaxEntitiesPerFrame() <= 0) {
      return List.of();
    }
    Location origin = subject.getLocation();
    Map<UUID, Long> storedRelevant = relevantEntities.get(subject.getUniqueId());
    if (storedRelevant != null) {
      storedRelevant.entrySet().removeIf(entry -> entry.getValue() < tick);
    }
    Map<UUID, Long> relevant = storedRelevant == null ? Map.of() : storedRelevant;
    return subject.getWorld().getNearbyEntities(origin, radius, radius, radius).stream()
        .filter(entity -> supported(subject, entity, relevant, tick))
        .sorted(
            Comparator.comparingInt((Entity entity) -> priority(entity, relevant, tick))
                .thenComparingDouble(entity -> entity.getLocation().distanceSquared(origin)))
        .limit(config.recordingMaxEntitiesPerFrame())
        .map(ReplayEntitySnapshot::capture)
        .toList();
  }

  private boolean supported(Player subject, Entity entity, Map<UUID, Long> relevant, long tick) {
    if (entity.equals(subject) || !entity.isValid()) {
      return false;
    }
    if (entity instanceof Player player) {
      return player.getGameMode() != GameMode.SPECTATOR;
    }
    if (entity instanceof AbstractArrow) {
      return true;
    }
    if (!(entity instanceof LivingEntity) || entity instanceof ArmorStand) {
      return false;
    }
    if (relevant.getOrDefault(entity.getUniqueId(), -1L) >= tick) {
      return true;
    }
    if (entity instanceof Mob mob && subject.equals(mob.getTarget())) {
      return true;
    }
    return entity instanceof Tameable tameable && subject.equals(tameable.getOwner());
  }

  private int priority(Entity entity, Map<UUID, Long> relevant, long tick) {
    if (relevant.getOrDefault(entity.getUniqueId(), -1L) >= tick) {
      return 0;
    }
    if (entity instanceof AbstractArrow) {
      return 1;
    }
    if (entity instanceof Player) {
      return 2;
    }
    return 3;
  }

  private boolean canRecord(Player player) {
    return config.recordingEnabled() && config.isWorldEnabled(player.getWorld());
  }

  private ReplayBuffer newBuffer() {
    return new ReplayBuffer(config.recordingDurationTicks(), config.maxTimelineFrames());
  }
}
