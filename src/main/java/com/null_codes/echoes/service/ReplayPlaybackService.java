package com.null_codes.echoes.service;

import com.null_codes.echoes.api.EchoesReplayApi;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.ReplayFrame;
import com.null_codes.echoes.replay.ReplayCancellationReason;
import com.null_codes.echoes.replay.ReplayEquipmentSnapshot;
import com.null_codes.echoes.replay.ReplayInterpolator;
import com.null_codes.echoes.replay.ReplayItemDrop;
import com.null_codes.echoes.replay.ReplayPlaybackSettings;
import com.null_codes.echoes.replay.ReplayPlaybackState;
import com.null_codes.echoes.replay.ReplayStartResult;
import com.null_codes.echoes.replay.event.ReplayCancelEvent;
import com.null_codes.echoes.replay.event.ReplayFinishEvent;
import com.null_codes.echoes.replay.event.ReplayFrameEvent;
import com.null_codes.echoes.replay.event.ReplayStartEvent;
import com.null_codes.echoes.util.MannequinProfileUtil;
import com.null_codes.echoes.util.MessageUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class ReplayPlaybackService implements Listener, EchoesReplayApi {
  private static final double LABEL_Y_OFFSET = 2.1D;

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
      Mannequin mannequin = spawnMannequin(start, firstFrame, echo, viewer);
      TextDisplay label = spawnLabel(start, echo);
      List<Entity> entities = new ArrayList<>();
      entities.add(mannequin);
      entities.add(label);
      showOnlyTo(viewer, entities);

      UUID sessionId = UUID.randomUUID();
      ReplaySession session =
          new ReplaySession(
              sessionId,
              viewer.getUniqueId(),
              echo.id(),
              frames,
              entities,
              settings,
              System.currentTimeMillis(),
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
      if (session.echoId().equals(echoId)) {
        cancelSession(session.sessionId(), ReplayCancellationReason.ECHO_REMOVED, true);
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
    if (session == null || session.state() != ReplayPlaybackState.PLAYING) {
      return false;
    }
    session.state(ReplayPlaybackState.PAUSED);
    return true;
  }

  public boolean resume(UUID playerId) {
    ReplaySession session = sessionForViewer(playerId);
    if (session == null || session.state() != ReplayPlaybackState.PAUSED) {
      return false;
    }
    session.state(ReplayPlaybackState.PLAYING);
    return true;
  }

  public boolean setSpeed(UUID playerId, double speed) {
    ReplaySession session = sessionForViewer(playerId);
    if (session == null) {
      return false;
    }
    session.settings(new ReplayPlaybackSettings(config.replayTicksPerFrame(), speed));
    return true;
  }

  public ReplayPlaybackState state(UUID playerId) {
    ReplaySession session = sessionForViewer(playerId);
    return session == null ? ReplayPlaybackState.CANCELLED : session.state();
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
      if (!session.viewerId().equals(event.getPlayer().getUniqueId())) {
        for (Entity entity : session.entities()) {
          event.getPlayer().hideEntity(plugin, entity);
        }
      }
    }
  }

  @EventHandler
  public void onWorldUnload(WorldUnloadEvent event) {
    for (ReplaySession session : List.copyOf(sessions.values())) {
      boolean inWorld =
          session.entities().stream()
              .map(Entity::getWorld)
              .anyMatch(world -> world.getUID().equals(event.getWorld().getUID()));
      if (inWorld) {
        cancelSession(session.sessionId(), ReplayCancellationReason.WORLD_UNLOADED, true);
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
    Player viewer = Bukkit.getPlayer(session.viewerId());
    try {
      if (viewer == null || !viewer.isOnline()) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_DISCONNECTED, true);
        return;
      }
      if (!config.replayAllowDeadViewers() && viewer.isDead()) {
        cancelSession(sessionId, ReplayCancellationReason.VIEWER_DEAD, true);
        return;
      }
      if (session.state() == ReplayPlaybackState.PAUSED) {
        return;
      }
      if (session.frameCursor() >= session.frames().size() - 1) {
        finishSession(sessionId);
        return;
      }

      session.advance();
      int fromIndex = (int) Math.floor(session.frameCursor());
      int toIndex = Math.min(fromIndex + 1, session.frames().size() - 1);
      double progress = session.frameCursor() - fromIndex;
      ReplayFrame frame =
          ReplayInterpolator.interpolate(
              session.frames().get(fromIndex), session.frames().get(toIndex), progress);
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
      renderFrame(session, viewer, frame, location, fromIndex);
    } catch (RuntimeException exception) {
      plugin
          .getLogger()
          .log(Level.WARNING, "Replay session " + sessionId + " failed; cleaning up.", exception);
      cancelSession(sessionId, ReplayCancellationReason.ERROR, true);
    }
  }

  private void renderFrame(
      ReplaySession session, Player viewer, ReplayFrame frame, Location location, int frameIndex) {
    Mannequin mannequin = session.mannequin();
    TextDisplay label = session.label();
    if (mannequin == null || label == null || !mannequin.isValid() || !label.isValid()) {
      cancelSession(session.sessionId(), ReplayCancellationReason.ERROR, true);
      return;
    }
    mannequin.teleport(location);
    label.teleport(location.clone().add(0.0D, LABEL_Y_OFFSET, 0.0D));
    mannequin.setSneaking(frame.sneaking());
    ReplayEquipmentSnapshot equipment = ReplayEquipmentSnapshot.from(frame);
    if (equipment.differsFrom(session.lastEquipment())) {
      applyEquipment(mannequin, equipment);
      session.lastEquipment(equipment);
    }
    renderDroppedItems(session, viewer, frameIndex);
    if (config.particlesEnabled() && session.tickCount() % particleCadence() == 0) {
      viewer.spawnParticle(
          parseParticle(config.replayParticle()),
          location.clone().add(0.0D, 1.0D, 0.0D),
          particleCount(),
          0.22D,
          0.32D,
          0.22D,
          0.0D);
    }
    if (config.replayAudioEnabled() && session.tickCount() % 24 == 0) {
      viewer.playSound(
          location,
          soundForTheme(config.particleTheme()),
          SoundCategory.PLAYERS,
          config.replayAudioVolume(),
          config.replayAudioPitch());
    }
    Bukkit.getPluginManager()
        .callEvent(new ReplayFrameEvent(session.sessionId(), viewer, session.echoId(), frameIndex));
  }

  private void renderDroppedItems(ReplaySession session, Player viewer, int frameIndex) {
    int lastFrame = Math.min(frameIndex, session.frames().size() - 1);
    for (int index = session.lastItemDropFrame() + 1; index <= lastFrame; index++) {
      ReplayFrame sourceFrame = session.frames().get(index);
      Location dropLocation = sourceFrame.toLocation();
      if (dropLocation == null || dropLocation.getWorld() == null) {
        continue;
      }
      for (ReplayItemDrop drop : sourceFrame.droppedItems()) {
        Item item =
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
        session.entities().add(item);
        viewer.showEntity(plugin, item);
      }
    }
    session.lastItemDropFrame(lastFrame);
  }

  private void finishSession(UUID sessionId) {
    ReplaySession session = sessions.get(sessionId);
    Player viewer = session == null ? null : Bukkit.getPlayer(session.viewerId());
    cleanup(sessionId, ReplayCancellationReason.COMPLETED);
    if (session != null && viewer != null) {
      session.state(ReplayPlaybackState.FINISHED);
      Bukkit.getPluginManager()
          .callEvent(new ReplayFinishEvent(sessionId, viewer, session.echoId()));
      session.runCompletionCallback();
    }
  }

  private void cancelSession(UUID sessionId, ReplayCancellationReason reason, boolean fireEvent) {
    ReplaySession session = sessions.get(sessionId);
    Player viewer = session == null ? null : Bukkit.getPlayer(session.viewerId());
    cleanup(sessionId, reason);
    if (session != null) {
      session.state(ReplayPlaybackState.CANCELLED);
      session.cancellationReason(reason);
      if (fireEvent && viewer != null) {
        Bukkit.getPluginManager()
            .callEvent(new ReplayCancelEvent(sessionId, viewer, session.echoId(), reason));
      }
    }
  }

  private void cleanup(UUID sessionId, ReplayCancellationReason reason) {
    ReplaySession session = sessions.remove(sessionId);
    if (session == null) {
      return;
    }
    sessionsByViewer.remove(session.viewerId(), sessionId);
    BukkitTask task = session.task();
    if (task != null) {
      task.cancel();
    }
    for (Entity entity : session.entities()) {
      if (entity.isValid()) {
        entity.remove();
      }
    }
    session.cancellationReason(reason);
  }

  private Mannequin spawnMannequin(Location location, ReplayFrame frame, Echo echo, Player viewer) {
    Mannequin mannequin =
        location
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
                  entity.setGlowing(config.ghostGlowing() || config.ghostTransparency());
                  // Minecraft entities do not support partial alpha. Invisibility made an
                  // unarmored mannequin disappear entirely, so transparency uses a ghostly
                  // outline while keeping the player model visible.
                  entity.setInvisible(false);
                  entity.setCustomName(null);
                  entity.setCustomNameVisible(false);
                  entity.setDescription(net.kyori.adventure.text.Component.empty());
                  entity.setSkinParts(com.destroystokyo.paper.SkinParts.allParts());
                  MannequinProfileUtil.apply(
                      plugin, entity, echo.victimUuid(), echo.victimName(), viewer);
                });
    applyEquipment(mannequin, ReplayEquipmentSnapshot.from(frame));
    return mannequin;
  }

  private TextDisplay spawnLabel(Location location, Echo echo) {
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
              display.text(
                  config.ghostShowName()
                      ? MessageUtil.color(
                          config.replayLabelFormat().replace("%victim%", echo.victimName()))
                      : net.kyori.adventure.text.Component.empty());
            });
  }

  private void applyEquipment(Mannequin mannequin, ReplayEquipmentSnapshot snapshot) {
    EntityEquipment equipment = mannequin.getEquipment();
    if (equipment == null) {
      return;
    }
    equipment.setItemInMainHand(snapshot.mainHand());
    equipment.setItemInOffHand(snapshot.offHand());
    equipment.setArmorContents(snapshot.armorContents());
  }

  private void showOnlyTo(Player viewer, List<Entity> entities) {
    for (Entity entity : entities) {
      viewer.showEntity(plugin, entity);
    }
    for (Player player : Bukkit.getOnlinePlayers()) {
      if (player.getUniqueId().equals(viewer.getUniqueId())) {
        continue;
      }
      for (Entity entity : entities) {
        player.hideEntity(plugin, entity);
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
    private final List<ReplayFrame> frames;
    private final List<Entity> entities;
    private ReplayPlaybackSettings settings;
    private final long startTimestamp;
    private final Runnable completionCallback;
    private BukkitTask task;
    private ReplayPlaybackState state = ReplayPlaybackState.STARTING;
    private double frameCursor;
    private int tickCount;
    private ReplayEquipmentSnapshot lastEquipment;
    private ReplayCancellationReason cancellationReason;
    private int lastItemDropFrame = -1;

    private ReplaySession(
        UUID sessionId,
        UUID viewerId,
        UUID echoId,
        List<ReplayFrame> frames,
        List<Entity> entities,
        ReplayPlaybackSettings settings,
        long startTimestamp,
        Runnable completionCallback) {
      this.sessionId = sessionId;
      this.viewerId = viewerId;
      this.echoId = echoId;
      this.frames = frames;
      this.entities = entities;
      this.settings = settings;
      this.startTimestamp = startTimestamp;
      this.completionCallback = completionCallback;
    }

    private void attach(BukkitTask task, ReplayEquipmentSnapshot initialEquipment) {
      this.task = task;
      this.lastEquipment = initialEquipment;
      this.state = ReplayPlaybackState.PLAYING;
    }

    private void advance() {
      frameCursor = Math.min(frames.size() - 1.0D, frameCursor + settings.framesPerTick());
      tickCount++;
    }

    private Mannequin mannequin() {
      return entities.get(0) instanceof Mannequin mannequin ? mannequin : null;
    }

    private TextDisplay label() {
      return entities.size() > 1 && entities.get(1) instanceof TextDisplay label ? label : null;
    }

    private void runCompletionCallback() {
      if (completionCallback != null) {
        completionCallback.run();
      }
    }

    private UUID sessionId() {
      return sessionId;
    }

    private UUID viewerId() {
      return viewerId;
    }

    private UUID echoId() {
      return echoId;
    }

    private List<ReplayFrame> frames() {
      return frames;
    }

    private List<Entity> entities() {
      return entities;
    }

    private BukkitTask task() {
      return task;
    }

    private double frameCursor() {
      return frameCursor;
    }

    private int tickCount() {
      return tickCount;
    }

    private ReplayEquipmentSnapshot lastEquipment() {
      return lastEquipment;
    }

    private void lastEquipment(ReplayEquipmentSnapshot lastEquipment) {
      this.lastEquipment = lastEquipment;
    }

    private int lastItemDropFrame() {
      return lastItemDropFrame;
    }

    private void lastItemDropFrame(int lastItemDropFrame) {
      this.lastItemDropFrame = lastItemDropFrame;
    }

    private void state(ReplayPlaybackState state) {
      this.state = state;
    }

    private void settings(ReplayPlaybackSettings settings) {
      this.settings = settings;
    }

    private void cancellationReason(ReplayCancellationReason cancellationReason) {
      this.cancellationReason = cancellationReason;
    }

    @SuppressWarnings("unused")
    private long startTimestamp() {
      return startTimestamp;
    }

    @SuppressWarnings("unused")
    private ReplayPlaybackState state() {
      return state;
    }

    @SuppressWarnings("unused")
    private ReplayCancellationReason cancellationReason() {
      return cancellationReason;
    }
  }
}
