package com.null_codes.echoes.listener;

import com.null_codes.echoes.lifecycle.EchoCreationSource;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.ReplayFrame;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.service.ReplayRecorderService;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.raid.RaidFinishEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Creates opt-in milestone echoes from memorable player events. */
public final class MilestoneEchoListener implements Listener {
  private final JavaPlugin plugin;
  private final EchoService echoes;
  private final ReplayRecorderService recorder;

  public MilestoneEchoListener(
      JavaPlugin plugin, EchoService echoes, ReplayRecorderService recorder) {
    this.plugin = plugin;
    this.echoes = echoes;
    this.recorder = recorder;
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onAdvancement(PlayerAdvancementDoneEvent event) {
    String advancement = event.getAdvancement().getKey().asString();
    if (!enabled("advancements") || MilestoneEchoFactory.isRecipeAdvancement(advancement)) {
      return;
    }
    create(
        event.getPlayer(),
        EchoCreationSource.ADVANCEMENT_EVENT,
        "advancement",
        Map.of("advancement", advancement));
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onPortal(PlayerPortalEvent event) {
    if (!enabled("portal-transits")) {
      return;
    }
    Location destination = event.getTo();
    create(
        event.getPlayer(),
        destination,
        EchoCreationSource.PORTAL_TRANSIT,
        "portal_transit",
        Map.of(
            "from_world", event.getFrom().getWorld().getName(),
            "to_world", destination.getWorld().getName()));
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onQuit(PlayerQuitEvent event) {
    if (enabled("player-departures")) {
      create(event.getPlayer(), EchoCreationSource.PLAYER_DEPARTURE, "player_departure", Map.of());
    }
  }

  @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onBossDeath(EntityDeathEvent event) {
    if (!enabled("boss-victories")
        || !MilestoneEchoFactory.isSupportedBoss(event.getEntityType())) {
      return;
    }
    Player killer = event.getEntity().getKiller();
    if (killer != null) {
      create(
          killer,
          EchoCreationSource.BOSS_VICTORY,
          "boss_victory",
          Map.of("boss", event.getEntityType().name()));
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onRaidFinish(RaidFinishEvent event) {
    if (!enabled("raid-victories")) {
      return;
    }
    for (Player winner : event.getWinners()) {
      create(winner, EchoCreationSource.RAID_VICTORY, "raid_victory", Map.of());
    }
  }

  private boolean enabled(String source) {
    return plugin.getConfig().getBoolean("echoes.milestones." + source, false);
  }

  private void create(
      Player player, EchoCreationSource source, String reason, Map<String, String> metadata) {
    create(player, player.getLocation(), source, reason, metadata);
  }

  private void create(
      Player player,
      Location location,
      EchoCreationSource source,
      String reason,
      Map<String, String> metadata) {
    if (location.getWorld() == null) {
      return;
    }
    List<ReplayFrame> frames = recorder.copyBuffer(player.getUniqueId());
    if (frames.isEmpty()) {
      frames = List.of(ReplayFrame.capture(player));
    }
    MilestoneEchoFactory.create(
            player.getUniqueId(),
            player.getName(),
            EchoLocation.from(location),
            frames,
            player.hasPermission("echoes.exempt.creation"),
            source,
            reason,
            metadata)
        .ifPresent(echoes::create);
  }
}
