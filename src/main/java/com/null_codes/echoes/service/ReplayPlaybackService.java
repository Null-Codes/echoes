package com.null_codes.echoes.service;

import com.null_codes.echoes.api.EchoesReplayApi;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.ReplayFrame;
import com.null_codes.echoes.replay.ReplayAction;
import com.null_codes.echoes.replay.ReplayActionType;
import com.null_codes.echoes.replay.ReplayCancellationReason;
import com.null_codes.echoes.replay.ReplayEntitySnapshot;
import com.null_codes.echoes.replay.ReplayEquipmentSnapshot;
import com.null_codes.echoes.replay.ReplayFinalHold;
import com.null_codes.echoes.replay.ReplayInterpolator;
import com.null_codes.echoes.replay.ReplayItemDrop;
import com.null_codes.echoes.replay.ReplayPlaybackSettings;
import com.null_codes.echoes.replay.ReplayPlaybackState;
import com.null_codes.echoes.replay.ReplayStartResult;
import com.null_codes.echoes.replay.ReplayTimeline;
import com.null_codes.echoes.replay.ReplayTimelineStep;
import com.null_codes.echoes.replay.event.ReplayCancelEvent;
import com.null_codes.echoes.replay.event.ReplayFinishEvent;
import com.null_codes.echoes.replay.event.ReplayFrameEvent;
import com.null_codes.echoes.replay.event.ReplayStartEvent;
import com.null_codes.echoes.util.MannequinProfileUtil;
import com.null_codes.echoes.util.MessageUtil;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public final class ReplayPlaybackService implements Listener, EchoesReplayApi {
  private static final double LABEL_Y_OFFSET = 2.1D;
  private static final int DEATH_ANIMATION_TICKS = 20;

  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final Map<UUID, ReplaySession> sessions = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> sessionsByViewer = new ConcurrentHashMap<>();

  public ReplayPlaybackService(JavaPlugin plugin, EchoesConfig config) {
    this.plugin = plugin;
    this.config = config;
  }

  public boolean play(Player viewer, Echo echo) {
    return startReplay(viewer, echo, null) == ReplayStartResult.STARTED;
  }

  public boolean play(Player viewer, Echo echo, double speed, Runnable completionCallback) {
    return startReplay(viewer, echo, speed, completionCallback) == ReplayStartResult.STARTED;
  }

  public ReplayStartResult startReplay(Player viewer, Echo echo, Runnable completionCallback) {
    return startReplay(viewer, echo, config.replaySpeed(), completionCallback);
  }

  public ReplayStartResult startReplay(
      Player viewer, Echo echo, double speed, Runnable completionCallback) {
    ReplayStartResult rejection = validateStart(viewer, echo);
    if (rejection != null) {
      sendStartFailure(viewer, rejection);
      return rejection;
    }
    UUID existing = sessionsByViewer.get(viewer.getUniqueId());
    if (existing != null && config.replayOneSessionPerPlayer()) {
      if (!config.replayReplaceExistingSession()) {
        sendStartFailure(viewer, ReplayStartResult.VIEWER_ALREADY_PLAYING);
        return ReplayStartResult.VIEWER_ALREADY_PLAYING;
      }
      cancelSession(existing, ReplayCancellationReason.SESSION_REPLACED, false);
    }
    if (sessions.size() >= config.replayMaxGlobalSessions()) {
      sendStartFailure(viewer, ReplayStartResult.GLOBAL_LIMIT_REACHED);
      return ReplayStartResult.GLOBAL_LIMIT_REACHED;
    }

    List<ReplayFrame> frames = List.copyOf(echo.replayFrames());
    ReplayFrame firstFrame = frames.getFirst();
    Location start = firstFrame.toLocation();
    if (start == null || start.getWorld() == null) {
      sendStartFailure(viewer, ReplayStartResult.MISSING_WORLD);
      return ReplayStartResult.MISSING_WORLD;
    }

    try {
      ReplayPlaybackSettings settings =
          new ReplayPlaybackSettings(config.replayTicksPerFrame(), speed);
      Mannequin mannequin = spawnSubject(start, firstFrame, echo, viewer);
      TextDisplay label = spawnLabel(start, echo.victimName(), true);
      List<Entity> entities = new ArrayList<>(List.of(mannequin, label));
      showOnlyTo(viewer, entities);

      UUID sessionId = UUID.randomUUID();
      ReplaySession session =
          new ReplaySession(
              sessionId,
              viewer.getUniqueId(),
              echo.id(),
              echo.victimUuid(),
              frames,
              entities,
              mannequin,
              label,
              settings,
              completionCallback);
      BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> tick(sessionId), 0L, 1L);
      session.attach(task, ReplayEquipmentSnapshot.from(firstFrame));
      sessions.put(sessionId, session);
      sessionsByViewer.put(viewer.getUniqueId(), sessionId);
      Bukkit.getPluginManager().callEvent(new ReplayStartEvent(sessionId, viewer, echo.id()));
      return ReplayStartResult.STARTED;
    } catch (RuntimeException exception) {
      plugin
          .getLogger()
          .log(Level.WARNING, "Could not start replay for Echo " + echo.id() + ".", exception);
      return ReplayStartResult.INVALID_ECHO;
    }
  }

  public void stop(UUID playerId) {
    UUID sessionId = sessionsByViewer.get(playerId);
    if (sessionId != null) {
      cancelSession(sessionId, ReplayCancellationReason.VIEWER_REQUEST, true);
    }
  }

  public void stopEcho(UUID echoId) {
    for (ReplaySession session : List.copyOf(sessions.values())) {
      if (session.echoId.equals(echoId)) {
        cancelSession(session.sessionId, ReplayCancellationReason.ECHO_REMOVED, true);
      }
    }
  }

  public void stopAll() {
    for (UUID sessionId : List.copyOf(sessions.keySet())) {
      cancelSession(sessionId, ReplayCancellationReason.PLUGIN_DISABLE, true);
    }
  }

  public int activeSessionCount() {
    return sessions.size();
  }

  public boolean pause(UUID playerId) {
    ReplaySession session = sessionForViewer(playerId);
    if (session == null || session.state != ReplayPlaybackState.PLAYING) {
      return false;
    }
    session.state = ReplayPlaybackState.PAUSED;
    return true;
  }

  public boolean resume(UUID playerId) {
    ReplaySession session = sessionForViewer(playerId);
    if (session == null || session.state != ReplayPlaybackState.PAUSED) {
      return false;
    }
    session.state = ReplayPlaybackState.PLAYING;
    return true;
  }

  public boolean setSpeed(UUID playerId, double speed) {
    ReplaySession session = sessionForViewer(playerId);
    if (session == null) {
      return false;
    }
    session.settings = new ReplayPlaybackSettings(config.replayTicksPerFrame(), speed);
    return true;
  }

  public ReplayPlaybackState state(UUID playerId) {
    ReplaySession session = sessionForViewer(playerId);
    return session == null ? ReplayPlaybackState.CANCELLED : session.state;
  }

  private ReplaySession sessionForViewer(UUID playerId) {
    UUID sessionId = sessionsByViewer.get(playerId);
    return sessionId == null ? null : sessions.get(sessionId);
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    if (config.replayAutoStopOnDisconnect()) {
      UUID sessionId = sessionsByViewer.get(event.getPlayer().getUniqueId());
      if (sessionId != null) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_DISCONNECTED, true);
      }
    }
  }

  @EventHandler
  public void onChangedWorld(PlayerChangedWorldEvent event) {
    if (config.replayAutoStopOnWorldChange()) {
      UUID sessionId = sessionsByViewer.get(event.getPlayer().getUniqueId());
      if (sessionId != null) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_CHANGED_WORLD, true);
      }
    }
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    for (ReplaySession session : sessions.values()) {
      if (!session.viewerId.equals(event.getPlayer().getUniqueId())) {
        session.entities.forEach(entity -> event.getPlayer().hideEntity(plugin, entity));
      }
    }
  }

  @EventHandler
  public void onWorldUnload(WorldUnloadEvent event) {
    for (ReplaySession session : List.copyOf(sessions.values())) {
      if (session.entities.stream()
          .filter(Entity::isValid)
          .map(Entity::getWorld)
          .anyMatch(world -> world.getUID().equals(event.getWorld().getUID()))) {
        cancelSession(session.sessionId, ReplayCancellationReason.WORLD_UNLOADED, true);
      }
    }
  }

  private ReplayStartResult validateStart(Player viewer, Echo echo) {
    if (!config.replayEnabled()) {
      return ReplayStartResult.REPLAY_DISABLED;
    }
    if (viewer == null || echo == null || echo.replayFrames().isEmpty() || echo.isExpired()) {
      return ReplayStartResult.INVALID_ECHO;
    }
    if (!config.replayAllowDeadViewers() && viewer.isDead()) {
      return ReplayStartResult.VIEWER_DEAD;
    }
    Location echoLocation = echo.location().toLocation();
    if (echoLocation == null
        || echoLocation.getWorld() == null
        || echo.replayFrames().getFirst().toLocation() == null) {
      return ReplayStartResult.MISSING_WORLD;
    }
    if (!sameWorld(viewer.getLocation(), echoLocation)) {
      return ReplayStartResult.MISSING_WORLD;
    }
    if (config.replayMaxDistance() > 0.0D
        && viewer.getLocation().distanceSquared(echoLocation)
            > config.replayMaxDistance() * config.replayMaxDistance()) {
      return ReplayStartResult.TOO_FAR;
    }
    return null;
  }

  private void tick(UUID sessionId) {
    ReplaySession session = sessions.get(sessionId);
    if (session == null) {
      return;
    }
    Player viewer = Bukkit.getPlayer(session.viewerId);
    try {
      if (viewer == null || !viewer.isOnline()) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_DISCONNECTED, true);
        return;
      }
      if (!config.replayAllowDeadViewers() && viewer.isDead()) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_DEAD, true);
        return;
      }
      if (session.state == ReplayPlaybackState.PAUSED) {
        return;
      }
      if (session.finalHold != null) {
        if (session.finalHold.advance()) {
          finishSession(sessionId);
        }
        return;
      }

      ReplayTimelineStep step = session.timeline.advance(session.settings.speed());
      ReplayFrame frame =
          ReplayInterpolator.interpolate(
              session.frames.get(step.fromIndex()),
              session.frames.get(step.toIndex()),
              step.progress());
      Location location = frame.toLocation();
      if (location == null || location.getWorld() == null) {
        cancelSession(sessionId, ReplayCancellationReason.MISSING_WORLD, true);
        return;
      }
      if (!sameWorld(viewer.getLocation(), location)) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_CHANGED_WORLD, true);
        return;
      }
      if (config.replayMaxDistance() > 0.0D
          && viewer.getLocation().distanceSquared(location)
              > config.replayMaxDistance() * config.replayMaxDistance()) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_TOO_FAR, true);
        return;
      }
      renderFrame(session, viewer, frame, location, step);
      if (step.atEnd()) {
        int holdTicks =
            session.deathAnimationPlayed
                ? Math.max(config.replayFinalHoldTicks(), DEATH_ANIMATION_TICKS)
                : config.replayFinalHoldTicks();
        session.finalHold = new ReplayFinalHold(holdTicks);
      }
    } catch (RuntimeException exception) {
      plugin
          .getLogger()
          .log(Level.WARNING, "Replay session " + sessionId + " failed; cleaning up.", exception);
      cancelSession(sessionId, ReplayCancellationReason.ERROR, true);
    }
  }

  private void renderFrame(
      ReplaySession session,
      Player viewer,
      ReplayFrame frame,
      Location location,
      ReplayTimelineStep step) {
    if (!session.mannequin.isValid() || !session.label.isValid()) {
      cancelSession(session.sessionId, ReplayCancellationReason.ERROR, true);
      return;
    }
    session.mannequin.teleport(location);
    session.label.teleport(location.clone().add(0.0D, LABEL_Y_OFFSET, 0.0D));
    session.mannequin.setSneaking(frame.sneaking());
    ReplayEquipmentSnapshot equipment = ReplayEquipmentSnapshot.from(frame);
    if (equipment.differsFrom(session.lastEquipment)) {
      applyEquipment(session.mannequin, equipment);
      session.lastEquipment = equipment;
    }

    renderParticipants(session, viewer, location.getWorld(), step);
    renderDroppedItems(session, viewer, step.fromIndex());
    renderActions(session, viewer, step.actions());
    session.tickCount++;
    if (config.particlesEnabled() && session.tickCount % particleCadence() == 0) {
      viewer.spawnParticle(
          parseParticle(config.replayParticle()),
          location.clone().add(0.0D, 1.0D, 0.0D),
          particleCount(),
          0.22D,
          0.32D,
          0.22D,
          0.0D);
    }
    if (config.replayAudioEnabled() && session.tickCount % 24 == 0) {
      viewer.playSound(
          location,
          soundForTheme(config.particleTheme()),
          SoundCategory.PLAYERS,
          config.replayAudioVolume(),
          config.replayAudioPitch());
    }
    Bukkit.getPluginManager()
        .callEvent(
            new ReplayFrameEvent(session.sessionId, viewer, session.echoId, step.fromIndex()));
  }

  private void renderParticipants(
      ReplaySession session, Player viewer, World world, ReplayTimelineStep step) {
    ReplayFrame from = session.frames.get(step.fromIndex());
    ReplayFrame to = session.frames.get(step.toIndex());
    Map<UUID, ReplayEntitySnapshot> fromEntities = indexEntities(from.entities());
    Map<UUID, ReplayEntitySnapshot> toEntities = indexEntities(to.entities());
    Set<UUID> ids = new HashSet<>(fromEntities.keySet());
    ids.addAll(toEntities.keySet());
    Set<UUID> visible = new HashSet<>();
    for (UUID id : ids) {
      ReplayEntitySnapshot first = fromEntities.get(id);
      ReplayEntitySnapshot second = toEntities.get(id);
      ReplayEntitySnapshot snapshot;
      if (first != null && second != null && first.entityType() == second.entityType()) {
        snapshot = ReplayInterpolator.interpolate(first, second, step.progress());
      } else if (first != null && (second == null && step.progress() < 1.0D)) {
        snapshot = first;
      } else if (second != null && step.progress() >= 1.0D) {
        snapshot = second;
      } else {
        continue;
      }
      visible.add(id);
      updateReplica(session, viewer, world, snapshot);
    }
    for (UUID id : new HashSet<>(session.replicas.keySet())) {
      if (!visible.contains(id)) {
        removeReplica(session, id);
      }
    }
  }

  private Map<UUID, ReplayEntitySnapshot> indexEntities(List<ReplayEntitySnapshot> entities) {
    Map<UUID, ReplayEntitySnapshot> indexed = new HashMap<>();
    entities.forEach(entity -> indexed.put(entity.entityId(), entity));
    return indexed;
  }

  private void updateReplica(
      ReplaySession session, Player viewer, World world, ReplayEntitySnapshot snapshot) {
    Entity replica = session.replicas.get(snapshot.entityId());
    if (replica == null || !replica.isValid()) {
      replica = spawnReplica(world, snapshot, viewer);
      if (replica == null) {
        return;
      }
      session.replicas.put(snapshot.entityId(), replica);
      session.entities.add(replica);
      List<Entity> created = new ArrayList<>(List.of(replica));
      if (snapshot.isPlayer() && config.ghostShowName()) {
        TextDisplay label = spawnLabel(replica.getLocation(), snapshot.playerName(), false);
        session.replicaLabels.put(snapshot.entityId(), label);
        session.entities.add(label);
        created.add(label);
      }
      showOnlyTo(viewer, created);
    }

    Location location =
        new Location(
            world, snapshot.x(), snapshot.y(), snapshot.z(), snapshot.yaw(), snapshot.pitch());
    replica.teleport(location);
    replica.setSneaking(snapshot.sneaking());
    if (replica instanceof LivingEntity living) {
      if (snapshot.swimming()) living.setPose(Pose.SWIMMING);
      ReplayEquipmentSnapshot equipment = ReplayEquipmentSnapshot.from(snapshot);
      if (equipment.differsFrom(session.replicaEquipment.get(snapshot.entityId()))) {
        applyEquipment(living, equipment);
        session.replicaEquipment.put(snapshot.entityId(), equipment);
      }
    }
    if (replica instanceof AbstractArrow) {
      replica.setVelocity(new Vector());
    }
    TextDisplay label = session.replicaLabels.get(snapshot.entityId());
    if (label != null && label.isValid()) {
      label.teleport(location.clone().add(0.0D, LABEL_Y_OFFSET, 0.0D));
    }
  }

  private Entity spawnReplica(World world, ReplayEntitySnapshot snapshot, Player viewer) {
    Location location =
        new Location(
            world, snapshot.x(), snapshot.y(), snapshot.z(), snapshot.yaw(), snapshot.pitch());
    try {
      if (snapshot.isPlayer()) {
        return world.spawn(
            location,
            Mannequin.class,
            mannequin -> {
              configureReplica(mannequin);
              mannequin.setImmovable(true);
              mannequin.setDescription(net.kyori.adventure.text.Component.empty());
              mannequin.setSkinParts(com.destroystokyo.paper.SkinParts.allParts());
              MannequinProfileUtil.apply(
                  plugin, mannequin, snapshot.playerId(), snapshot.playerName(), viewer);
            });
      }
      return world.spawnEntity(
          location,
          snapshot.entityType(),
          CreatureSpawnEvent.SpawnReason.CUSTOM,
          this::configureReplica);
    } catch (IllegalArgumentException | IllegalStateException exception) {
      plugin
          .getLogger()
          .log(
              Level.FINE,
              "Skipping unsupported replay entity type " + snapshot.entityType() + ".",
              exception);
      return null;
    }
  }

  private void configureReplica(Entity entity) {
    entity.setPersistent(false);
    entity.setVisibleByDefault(false);
    entity.setGravity(false);
    entity.setSilent(true);
    entity.setInvulnerable(true);
    entity.setGlowing(config.ghostGlowing() || config.ghostTransparency());
    if (entity instanceof LivingEntity living) {
      living.setAI(false);
      living.setCollidable(false);
      living.setCanPickupItems(false);
    }
    if (entity instanceof Boss boss) {
      BossBar bossBar = boss.getBossBar();
      if (bossBar != null) bossBar.setVisible(false);
    }
    if (entity instanceof AbstractArrow arrow) {
      arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
      arrow.setLifetimeTicks(Integer.MAX_VALUE);
    }
  }

  private void removeReplica(ReplaySession session, UUID id) {
    Entity replica = session.replicas.remove(id);
    if (replica != null && replica.isValid()) {
      replica.remove();
    }
    TextDisplay label = session.replicaLabels.remove(id);
    if (label != null && label.isValid()) {
      label.remove();
    }
    session.replicaEquipment.remove(id);
  }

  private void renderActions(ReplaySession session, Player viewer, List<ReplayAction> actions) {
    for (ReplayAction action : actions) {
      LivingEntity actor = livingActor(session, action.actorEntityId());
      if (actor == null || !actor.isValid()) {
        continue;
      }
      if (action.type() == ReplayActionType.SWING_MAIN_HAND) {
        actor.swingMainHand();
      } else if (action.type() == ReplayActionType.SWING_OFF_HAND) {
        actor.swingOffHand();
      } else if (action.type() == ReplayActionType.DAMAGE) {
        actor.playHurtAnimation(0.0F);
        if (config.particlesEnabled()) {
          viewer.spawnParticle(
              Particle.DAMAGE_INDICATOR,
              actor.getLocation().add(0.0D, 1.0D, 0.0D),
              4,
              0.25D,
              0.35D,
              0.25D,
              0.0D);
        }
        if (config.replayAudioEnabled()) {
          viewer.playSound(
              actor.getLocation(),
              "entity.player.hurt",
              SoundCategory.PLAYERS,
              config.replayAudioVolume(),
              config.replayAudioPitch());
        }
      } else if (action.type() == ReplayActionType.DEATH) {
        actor.playEffect(EntityEffect.ENTITY_DEATH);
        session.deathAnimationPlayed = true;
      } else if (action.type() == ReplayActionType.SHOOT_ARROW && config.replayAudioEnabled()) {
        viewer.playSound(
            actor.getLocation(),
            "entity.arrow.shoot",
            SoundCategory.PLAYERS,
            config.replayAudioVolume(),
            config.replayAudioPitch());
      }
    }
  }

  private LivingEntity livingActor(ReplaySession session, UUID actorId) {
    if (session.subjectId.equals(actorId)) {
      return session.mannequin;
    }
    Entity entity = session.replicas.get(actorId);
    return entity instanceof LivingEntity living ? living : null;
  }

  private void renderDroppedItems(ReplaySession session, Player viewer, int frameIndex) {
    int lastFrame = Math.min(frameIndex, session.frames.size() - 1);
    for (int index = session.lastItemDropFrame + 1; index <= lastFrame; index++) {
      ReplayFrame sourceFrame = session.frames.get(index);
      Location dropLocation = sourceFrame.toLocation();
      if (dropLocation == null || dropLocation.getWorld() == null) {
        continue;
      }
      for (ReplayItemDrop drop : sourceFrame.droppedItems()) {
        org.bukkit.entity.Item item =
            dropLocation
                .getWorld()
                .dropItem(dropLocation.clone().add(0.0D, 1.2D, 0.0D), drop.item());
        item.setPersistent(false);
        item.setVisibleByDefault(false);
        item.setInvulnerable(true);
        item.setCanPlayerPickup(false);
        item.setCanMobPickup(false);
        item.setPickupDelay(Integer.MAX_VALUE);
        item.setWillAge(false);
        item.setVelocity(drop.velocity());
        session.entities.add(item);
        viewer.showEntity(plugin, item);
      }
    }
    session.lastItemDropFrame = lastFrame;
  }

  private void finishSession(UUID sessionId) {
    ReplaySession session = sessions.get(sessionId);
    Player viewer = session == null ? null : Bukkit.getPlayer(session.viewerId);
    cleanup(sessionId, ReplayCancellationReason.COMPLETED);
    if (session != null && viewer != null) {
      session.state = ReplayPlaybackState.FINISHED;
      Bukkit.getPluginManager().callEvent(new ReplayFinishEvent(sessionId, viewer, session.echoId));
      if (session.completionCallback != null) {
        session.completionCallback.run();
      }
    }
  }

  private void cancelSession(UUID sessionId, ReplayCancellationReason reason, boolean fireEvent) {
    ReplaySession session = sessions.get(sessionId);
    Player viewer = session == null ? null : Bukkit.getPlayer(session.viewerId);
    cleanup(sessionId, reason);
    if (session != null) {
      session.state = ReplayPlaybackState.CANCELLED;
      session.cancellationReason = reason;
      if (fireEvent && viewer != null) {
        Bukkit.getPluginManager()
            .callEvent(new ReplayCancelEvent(sessionId, viewer, session.echoId, reason));
      }
    }
  }

  private void cleanup(UUID sessionId, ReplayCancellationReason reason) {
    ReplaySession session = sessions.remove(sessionId);
    if (session == null) {
      return;
    }
    sessionsByViewer.remove(session.viewerId, sessionId);
    if (session.task != null) {
      session.task.cancel();
    }
    for (Entity entity : session.entities) {
      if (entity.isValid()) {
        entity.remove();
      }
    }
    session.cancellationReason = reason;
  }

  private Mannequin spawnSubject(Location location, ReplayFrame frame, Echo echo, Player viewer) {
    Mannequin mannequin =
        location
            .getWorld()
            .spawn(
                location,
                Mannequin.class,
                entity -> {
                  configureReplica(entity);
                  entity.setImmovable(true);
                  entity.setInvisible(false);
                  entity.customName(null);
                  entity.setCustomNameVisible(false);
                  entity.setDescription(net.kyori.adventure.text.Component.empty());
                  entity.setSkinParts(com.destroystokyo.paper.SkinParts.allParts());
                  MannequinProfileUtil.apply(
                      plugin, entity, echo.victimUuid(), echo.victimName(), viewer);
                });
    applyEquipment(mannequin, ReplayEquipmentSnapshot.from(frame));
    return mannequin;
  }

  private TextDisplay spawnLabel(Location location, String name, boolean subject) {
    return location
        .getWorld()
        .spawn(
            location.clone().add(0.0D, LABEL_Y_OFFSET, 0.0D),
            TextDisplay.class,
            display -> {
              display.setPersistent(false);
              display.setVisibleByDefault(false);
              display.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
              display.setSeeThrough(true);
              display.setShadowed(false);
              display.setTextOpacity((byte) (config.ghostShowName() ? 100 : 0));
              String label =
                  subject
                      ? config
                          .replayLabelFormat()
                          .replace("%victim%", name == null ? "unknown" : name)
                      : "&7" + (name == null ? "unknown" : name);
              display.text(
                  config.ghostShowName()
                      ? MessageUtil.color(label)
                      : net.kyori.adventure.text.Component.empty());
            });
  }

  private void applyEquipment(LivingEntity entity, ReplayEquipmentSnapshot snapshot) {
    EntityEquipment equipment = entity.getEquipment();
    if (equipment == null) {
      return;
    }
    equipment.setItemInMainHand(snapshot.mainHand());
    equipment.setItemInOffHand(snapshot.offHand());
    equipment.setArmorContents(snapshot.armorContents());
  }

  private void showOnlyTo(Player viewer, List<? extends Entity> entities) {
    entities.forEach(entity -> viewer.showEntity(plugin, entity));
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (!player.getUniqueId().equals(viewer.getUniqueId())) {
        entities.forEach(entity -> player.hideEntity(plugin, entity));
      }
    }
  }

  private void sendStartFailure(Player viewer, ReplayStartResult result) {
    switch (result) {
      case MISSING_WORLD ->
          MessageUtil.sendConfMsg(viewer, config, "messages.replay-missing-world");
      case VIEWER_ALREADY_PLAYING ->
          MessageUtil.sendConfMsg(viewer, config, "messages.replay-already-active");
      case GLOBAL_LIMIT_REACHED ->
          MessageUtil.sendConfMsg(viewer, config, "messages.replay-limit-reached");
      case VIEWER_DEAD -> MessageUtil.sendConfMsg(viewer, config, "messages.replay-viewer-dead");
      case TOO_FAR -> MessageUtil.sendConfMsg(viewer, config, "messages.replay-too-far");
      case REPLAY_DISABLED -> MessageUtil.sendConfMsg(viewer, config, "messages.replay-disabled");
      case INVALID_ECHO -> MessageUtil.sendConfMsg(viewer, config, "messages.echo-not-found");
      case STARTED -> {}
    }
  }

  private Particle parseParticle(String configured) {
    try {
      return Particle.valueOf(configured.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      return Particle.WITCH;
    }
  }

  private String soundForTheme(String theme) {
    if (theme == null) {
      return "block.soul_sand.step";
    }
    return switch (theme.toLowerCase(Locale.ROOT)) {
      case "battle" -> "entity.player.attack.crit";
      case "ancient" -> "block.amethyst_block.chime";
      case "peaceful" -> "entity.allay.ambient_with_item";
      default -> "block.soul_sand.step";
    };
  }

  private int particleCadence() {
    return Math.max(2, (int) Math.round(6.0D / Math.max(0.1D, config.particleIntensity())));
  }

  private int particleCount() {
    return Math.max(
        1,
        (int)
            Math.round(config.replayParticleCount() * Math.max(0.1D, config.particleIntensity())));
  }

  private static boolean sameWorld(Location first, Location second) {
    World firstWorld = first == null ? null : first.getWorld();
    World secondWorld = second == null ? null : second.getWorld();
    return firstWorld != null
        && secondWorld != null
        && firstWorld.getUID().equals(secondWorld.getUID());
  }

  private static final class ReplaySession {
    private final UUID sessionId;
    private final UUID viewerId;
    private final UUID echoId;
    private final UUID subjectId;
    private final List<ReplayFrame> frames;
    private final List<Entity> entities;
    private final Mannequin mannequin;
    private final TextDisplay label;
    private final ReplayTimeline timeline;
    private final Runnable completionCallback;
    private final Map<UUID, Entity> replicas = new HashMap<>();
    private final Map<UUID, TextDisplay> replicaLabels = new HashMap<>();
    private final Map<UUID, ReplayEquipmentSnapshot> replicaEquipment = new HashMap<>();
    private ReplayPlaybackSettings settings;
    private BukkitTask task;
    private ReplayPlaybackState state = ReplayPlaybackState.STARTING;
    private ReplayEquipmentSnapshot lastEquipment;
    private ReplayCancellationReason cancellationReason;
    private int lastItemDropFrame = -1;
    private ReplayFinalHold finalHold;
    private boolean deathAnimationPlayed;
    private int tickCount;

    private ReplaySession(
        UUID sessionId,
        UUID viewerId,
        UUID echoId,
        UUID subjectId,
        List<ReplayFrame> frames,
        List<Entity> entities,
        Mannequin mannequin,
        TextDisplay label,
        ReplayPlaybackSettings settings,
        Runnable completionCallback) {
      this.sessionId = sessionId;
      this.viewerId = viewerId;
      this.echoId = echoId;
      this.subjectId = subjectId;
      this.frames = frames;
      this.entities = entities;
      this.mannequin = mannequin;
      this.label = label;
      this.settings = settings;
      this.timeline = new ReplayTimeline(frames);
      this.completionCallback = completionCallback;
    }

    private void attach(BukkitTask task, ReplayEquipmentSnapshot initialEquipment) {
      this.task = task;
      this.lastEquipment = initialEquipment;
      this.state = ReplayPlaybackState.PLAYING;
    }
  }
}
