package com.null_codes.echoes.history;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.raid.RaidFinishEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

public final class CombatHistoryListener implements Listener {
  private static final long BATTLE_TIMEOUT_MILLIS = 30_000L;

  private final JavaPlugin plugin;
  private final HistoryService history;
  private final Map<PairKey, BattleSession> battles = new HashMap<>();
  private BukkitTask cleanupTask;

  public CombatHistoryListener(JavaPlugin plugin, HistoryService history) {
    this.plugin = plugin;
    this.history = history;
  }

  public void start() {
    cleanupTask =
        plugin
            .getServer()
            .getScheduler()
            .runTaskTimer(plugin, this::finishInactiveBattles, 20L * 10L, 20L * 10L);
  }

  public void stop() {
    if (cleanupTask != null) {
      cleanupTask.cancel();
      cleanupTask = null;
    }
    for (BattleSession battle : List.copyOf(battles.values())) {
      publishBattle(battle, null);
    }
    battles.clear();
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onDamage(EntityDamageByEntityEvent event) {
    if (!(event.getEntity() instanceof Player target)
        || event.getFinalDamage() < history.settings().minimumCombatDamage()) {
      return;
    }
    Player attacker = responsiblePlayer(event.getDamager());
    if (attacker == null || attacker.equals(target)) {
      return;
    }
    long now = System.currentTimeMillis();
    PairKey key = PairKey.of(attacker.getUniqueId(), target.getUniqueId());
    BattleSession battle =
        battles.computeIfAbsent(key, ignored -> new BattleSession(attacker, target, now));
    battle.record(attacker, target, event.getFinalDamage(), now);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onDeath(PlayerDeathEvent event) {
    Player victim = event.getEntity();
    Player killer = victim.getKiller();
    HistoryEventType type =
        killer == null ? HistoryEventType.PLAYER_DEATH : HistoryEventType.PLAYER_KILL;
    publish(
        type,
        victim.getLocation(),
        killer,
        victim,
        victim.getLastDamageCause() == null
            ? "unknown"
            : victim.getLastDamageCause().getCause().name(),
        killer == null
            ? victim.getName() + " died"
            : killer.getName() + " defeated " + victim.getName(),
        killer == null ? 35.0D : 55.0D,
        Map.of());

    List<PairKey> completed = new ArrayList<>();
    for (Map.Entry<PairKey, BattleSession> entry : battles.entrySet()) {
      if (entry.getKey().contains(victim.getUniqueId())) {
        publishBattle(entry.getValue(), killer);
        completed.add(entry.getKey());
      }
    }
    completed.forEach(battles::remove);
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onRaidFinish(RaidFinishEvent event) {
    Player winner = event.getWinners().isEmpty() ? null : event.getWinners().getFirst();
    String participants =
        event.getWinners().stream()
            .map(Player::getName)
            .sorted()
            .reduce((a, b) -> a + "," + b)
            .orElse("");
    publish(
        HistoryEventType.RAID,
        event.getRaid().getLocation(),
        winner,
        null,
        "village_raid",
        event.getWinners().isEmpty()
            ? "A village raid ended without heroes"
            : event.getWinners().size() + " hero(es) won a village raid",
        75.0D,
        Map.of(
            "participants",
            participants,
            "waves",
            Integer.toString(event.getRaid().getSpawnedGroups()),
            "duration_ticks",
            Long.toString(event.getRaid().getActiveTicks())));
  }

  private void finishInactiveBattles() {
    long now = System.currentTimeMillis();
    List<PairKey> inactive =
        battles.entrySet().stream()
            .filter(entry -> now - entry.getValue().lastHitMillis > BATTLE_TIMEOUT_MILLIS)
            .map(Map.Entry::getKey)
            .toList();
    for (PairKey key : inactive) {
      publishBattle(battles.remove(key), null);
    }
  }

  private void publishBattle(BattleSession battle, Player winner) {
    if (battle == null || battle.hits < 2) {
      return;
    }
    Player actor = winner != null ? winner : battle.lastAttacker;
    Player target = actor.getUniqueId().equals(battle.firstId) ? battle.second : battle.first;
    long duration = Math.max(0L, battle.lastHitMillis - battle.startedMillis);
    publish(
        HistoryEventType.BATTLE,
        battle.location,
        actor,
        target,
        "pvp",
        battle.first.getName() + " and " + battle.second.getName() + " fought here",
        Math.min(95.0D, 30.0D + battle.hits * 2.0D + battle.totalDamage),
        Map.of(
            "participants",
            battle.first.getName() + "," + battle.second.getName(),
            "duration_millis",
            Long.toString(duration),
            "hits",
            Integer.toString(battle.hits),
            "total_damage",
            Double.toString(battle.totalDamage),
            "outcome",
            winner == null ? "disengaged" : winner.getName()));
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

  private Player responsiblePlayer(Entity entity) {
    if (entity instanceof Player player) {
      return player;
    }
    if (entity instanceof Projectile projectile) {
      ProjectileSource source = projectile.getShooter();
      return source instanceof Player player ? player : null;
    }
    return null;
  }

  private record PairKey(UUID first, UUID second) {
    private static PairKey of(UUID left, UUID right) {
      return left.compareTo(right) <= 0 ? new PairKey(left, right) : new PairKey(right, left);
    }

    private boolean contains(UUID value) {
      return first.equals(value) || second.equals(value);
    }
  }

  private static final class BattleSession {
    private final UUID firstId;
    private final Player first;
    private final Player second;
    private final long startedMillis;
    private Location location;
    private long lastHitMillis;
    private Player lastAttacker;
    private int hits;
    private double totalDamage;

    private BattleSession(Player first, Player second, long now) {
      this.firstId = first.getUniqueId();
      this.first = first;
      this.second = second;
      this.startedMillis = now;
      this.lastHitMillis = now;
      this.location = second.getLocation().clone();
      this.lastAttacker = first;
    }

    private void record(Player attacker, Player target, double damage, long now) {
      lastAttacker = attacker;
      location = target.getLocation().clone();
      lastHitMillis = now;
      hits++;
      totalDamage += damage;
    }
  }
}
