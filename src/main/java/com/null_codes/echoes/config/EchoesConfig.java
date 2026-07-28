package com.null_codes.echoes.config;

import com.null_codes.echoes.ambient.AmbientMemorySettings;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class EchoesConfig {
  private static final int HARD_MAX_RECORDED_FRAMES = 12_000;
  private static final long DAY_MILLIS = TimeUnit.DAYS.toMillis(1L);

  private final JavaPlugin plugin;
  private boolean recordingEnabled;
  private int recordingIntervalTicks;
  private int recordingDurationSeconds;
  private double recordingEntityRadius;
  private int recordingMaxEntitiesPerFrame;
  private String databaseFile;
  private boolean discoveryEnabled;
  private double discoveryRadius;
  private int discoveryCheckIntervalTicks;
  private boolean discoverySoundEnabled;
  private String discoverySound;
  private float discoverySoundVolume;
  private float discoverySoundPitch;
  private boolean ambientEnabled;
  private int ambientIntervalTicks;
  private double ambientRadius;
  private double ambientChance;
  private String ambientParticle;
  private int ambientParticleCount;
  private String ambientSound;
  private double ambientSoundChance;
  private float ambientSoundVolume;
  private float ambientSoundPitch;
  private int replayPlaybackIntervalTicks;
  private boolean replayEnabled;
  private int replayMaxGlobalSessions;
  private boolean replayOneSessionPerPlayer;
  private boolean replayReplaceExistingSession;
  private int replayTicksPerFrame;
  private double replaySpeed;
  private int replayFinalHoldTicks;
  private boolean replayAutoStopOnDisconnect;
  private boolean replayAutoStopOnWorldChange;
  private boolean replayAllowDeadViewers;
  private double replayMaxDistance;
  private boolean ghostGlowing;
  private boolean ghostTransparency;
  private boolean ghostShowName;
  private boolean particlesEnabled;
  private String particleTheme;
  private double particleIntensity;
  private boolean replayAudioEnabled;
  private float replayAudioVolume;
  private float replayAudioPitch;
  private String replayParticle;
  private int replayParticleCount;
  private String replayLabelFormat;
  private int maxNearbyResults;

  private boolean ambientMemoriesEnabled;
  private int ambientMemoryMinimumAgeSeconds;
  private int ambientMemoryMaximumAgeDays;
  private double ambientMemoryMinimumScore;
  private double ambientTraceThreshold;
  private double ambientMemoryThreshold;
  private double ambientMajorThreshold;
  private double ambientHistoricThreshold;
  private int ambientMemoryMovementThresholdBlocks;
  private int ambientMemoryCandidateLimit;
  private int ambientMemoryClusterSeconds;
  private int ambientMemoryRediscoveryCooldownSeconds;
  private int ambientMemoryPlayerCooldownSeconds;
  private int ambientMemoryRecentLimit;
  private int ambientMemoryPresentationSeconds;
  private boolean ambientMemoryTextEnabled;
  private boolean ambientMemorySoundEnabled;
  private boolean ambientMemoryParticlesEnabled;
  private boolean ambientPublicParticipantNames;

  private boolean landmarksEnabled;
  private boolean landmarkAutomaticCandidates;
  private boolean landmarkAutoActivate;
  private double landmarkMaximumRadius;
  private double landmarkDiscoveryRadius;
  private int landmarkEntryCooldownSeconds;
  private int landmarkMaxSourceEchoes;
  private int landmarkClusterWindowSeconds;
  private boolean landmarkPublicParticipantNames;
  private boolean investigationEnabled;
  private int investigationMaxConcurrentSessions;
  private boolean investigationReplaceExistingSession;
  private int investigationSessionTimeoutSeconds;
  private int investigationSearchPageSize;
  private int investigationMaxReplayRecords;
  private double investigationMaxRadius;
  private double investigationReplayRadius;
  private int investigationMaxTimeWindowSeconds;
  private int investigationReplayWindowSeconds;
  private double investigationDefaultPlaybackSpeed;
  private Set<Double> investigationAllowedPlaybackSpeeds =
      Set.of(0.25D, 0.5D, 1.0D, 2.0D, 4.0D, 8.0D);
  private boolean investigationStopOnWorldChange;
  private int investigationSafeTeleportSearchDistance;
  private boolean echoesEnabled;
  private boolean deathEnabled;
  private boolean createForPvp;
  private boolean createForPve;
  private boolean createForEnvironmental;
  private int pvpAttributionSeconds;
  private int minimumReplayFrames;
  private int perPlayerCooldownSeconds;
  private int maxActiveGlobal;
  private int maxActivePerChunk;
  private int maxCreatedPerPlayerPerHour;
  private OverflowStrategy overflowStrategy;
  private boolean expirationEnabled;
  private int defaultExpirationDays;
  private int pvpExpirationDays;
  private int pveExpirationDays;
  private int environmentalExpirationDays;
  private int adminExpirationDays;
  private int cleanupIntervalMinutes;
  private WorldListMode worldListMode;
  private Set<String> allowlistWorlds = Set.of();
  private Set<String> denylistWorlds = Set.of();

  public EchoesConfig(JavaPlugin plugin) {
    this.plugin = plugin;
  }

  public void reload() {
    FileConfiguration config = plugin.getConfig();
    recordingEnabled = config.getBoolean("recording.enabled", true);
    recordingIntervalTicks = positiveInt(config, "recording.interval-ticks", 5, 1, 20 * 60);
    recordingDurationSeconds = positiveInt(config, "recording.duration-seconds", 15, 1, 60 * 60);
    recordingEntityRadius =
        boundedDouble(config, "recording.entity-radius-blocks", 24.0D, 0.0D, 128.0D);
    recordingMaxEntitiesPerFrame =
        positiveInt(config, "recording.max-entities-per-frame", 16, 1, 64);
    databaseFile = validatedDatabaseFile(config.getString("database.file", "echoes.db"));

    discoveryEnabled = config.getBoolean("discovery.enabled", true);
    discoveryRadius = boundedDouble(config, "discovery.radius-blocks", 24.0D, 0.0D, 512.0D);
    discoveryCheckIntervalTicks =
        positiveInt(config, "discovery.check-interval-ticks", 40, 1, 20 * 60);
    discoverySoundEnabled = config.getBoolean("discovery.sound.enabled", true);
    discoverySound =
        nonBlank(
            config.getString("discovery.sound.name"),
            "block.amethyst_block.chime",
            "discovery.sound.name");
    discoverySoundVolume =
        (float) boundedDouble(config, "discovery.sound.volume", 0.65D, 0.0D, 10.0D);
    discoverySoundPitch = (float) boundedDouble(config, "discovery.sound.pitch", 1.2D, 0.1D, 2.0D);

    ambientEnabled = config.getBoolean("ambient.enabled", true);
    ambientIntervalTicks = positiveInt(config, "ambient.interval-ticks", 100, 1, 20 * 60 * 10);
    ambientRadius = boundedDouble(config, "ambient.radius-blocks", 32.0D, 0.0D, 512.0D);
    ambientChance = boundedDouble(config, "ambient.chance", 0.35D, 0.0D, 1.0D);
    ambientParticle =
        nonBlank(config.getString("ambient.particle"), "soul_fire_flame", "ambient.particle");
    ambientParticleCount = positiveInt(config, "ambient.particle-count", 4, 1, 256);
    ambientSound = config.getString("ambient.sound", "block.amethyst_block.chime");
    ambientSoundChance = boundedDouble(config, "ambient.sound-chance", 0.18D, 0.0D, 1.0D);
    ambientSoundVolume = (float) boundedDouble(config, "ambient.sound-volume", 0.35D, 0.0D, 10.0D);
    ambientSoundPitch = (float) boundedDouble(config, "ambient.sound-pitch", 1.45D, 0.1D, 2.0D);

    replayEnabled = config.getBoolean("replay.enabled", true);
    replayMaxGlobalSessions = positiveInt(config, "replay.max-global-sessions", 20, 1, 1000);
    replayOneSessionPerPlayer = config.getBoolean("replay.one-session-per-player", true);
    replayReplaceExistingSession = config.getBoolean("replay.replace-existing-session", true);
    replayTicksPerFrame = recordingIntervalTicks;

    replaySpeed =
        boundedDouble(
            config, firstPath(config, "replay.playback.speed", "replay.speed"), 1.0D, 0.1D, 8.0D);
    replayPlaybackIntervalTicks = replayTicksPerFrame;
    replayFinalHoldTicks = positiveInt(config, "replay.final-hold-ticks", 10, 1, 200);
    replayAutoStopOnDisconnect = config.getBoolean("replay.auto-stop-on-disconnect", true);
    replayAutoStopOnWorldChange = config.getBoolean("replay.auto-stop-on-world-change", true);
    replayAllowDeadViewers = config.getBoolean("replay.allow-dead-viewers", false);
    replayMaxDistance = boundedDouble(config, "replay.max-distance-blocks", 0.0D, 0.0D, 1024.0D);

    ghostGlowing = config.getBoolean("ghost.glowing", false);
    ghostTransparency = config.getBoolean("ghost.transparency", true);
    ghostShowName = config.getBoolean("ghost.show-name", false);

    particlesEnabled = config.getBoolean("particles.enabled", true);
    particleTheme =
        nonBlank(config.getString("particles.theme", "ghost"), "ghost", "particles.theme");
    particleIntensity = boundedDouble(config, "particles.intensity", 1.0D, 0.0D, 10.0D);
    replayParticle = particleForTheme(particleTheme);
    replayParticleCount = Math.max(1, (int) Math.round(2.0D * particleIntensity));

    replayAudioEnabled = config.getBoolean("audio.enabled", true);
    replayAudioVolume = (float) boundedDouble(config, "audio.volume", 1.0D, 0.0D, 10.0D);
    replayAudioPitch = (float) boundedDouble(config, "audio.pitch", 1.0D, 0.1D, 2.0D);
    replayLabelFormat = config.getString("replay.label-format", "&7Echo of &f%victim%");

    maxNearbyResults = positiveInt(config, "limits.max-nearby-results", 8, 1, 1000);

    ambientMemoriesEnabled = config.getBoolean("ambient.memories.enabled", true);
    ambientMemoryMinimumAgeSeconds =
        positiveInt(config, "ambient.memories.minimum-age-seconds", 300, 0, 30 * 24 * 60 * 60);
    ambientMemoryMaximumAgeDays =
        positiveInt(config, "ambient.memories.maximum-age-days", 365, 1, 3650);
    ambientMemoryMinimumScore =
        boundedDouble(config, "ambient.memories.minimum-score", 42.0D, 0.0D, 200.0D);
    ambientTraceThreshold =
        boundedDouble(config, "ambient.memories.tiers.trace", 25.0D, 0.0D, 200.0D);
    ambientMemoryThreshold =
        boundedDouble(
            config, "ambient.memories.tiers.memory", 45.0D, ambientTraceThreshold, 200.0D);
    ambientMajorThreshold =
        boundedDouble(
            config, "ambient.memories.tiers.major-memory", 75.0D, ambientMemoryThreshold, 200.0D);
    ambientHistoricThreshold =
        boundedDouble(
            config, "ambient.memories.tiers.historic-event", 100.0D, ambientMajorThreshold, 200.0D);
    ambientMemoryMovementThresholdBlocks =
        positiveInt(config, "ambient.memories.movement-threshold-blocks", 16, 4, 128);
    ambientMemoryCandidateLimit =
        positiveInt(config, "ambient.memories.maximum-candidate-records", 12, 1, 100);
    ambientMemoryClusterSeconds =
        positiveInt(config, "ambient.memories.cluster-window-seconds", 180, 1, 24 * 60 * 60);
    ambientMemoryRediscoveryCooldownSeconds =
        positiveInt(
            config, "ambient.memories.per-memory-cooldown-seconds", 3600, 10, 7 * 24 * 60 * 60);
    ambientMemoryPlayerCooldownSeconds =
        positiveInt(config, "ambient.memories.per-player-cooldown-seconds", 180, 5, 24 * 60 * 60);
    ambientMemoryRecentLimit =
        positiveInt(config, "ambient.memories.recent-memory-limit", 64, 4, 1000);
    ambientMemoryPresentationSeconds =
        positiveInt(config, "ambient.memories.presentation-seconds", 6, 1, 60);
    ambientMemoryTextEnabled = config.getBoolean("ambient.memories.text-enabled", true);
    ambientMemorySoundEnabled = config.getBoolean("ambient.memories.sound-enabled", true);
    ambientMemoryParticlesEnabled = config.getBoolean("ambient.memories.particles-enabled", true);
    ambientPublicParticipantNames =
        config.getBoolean("ambient.memories.public-participant-names", false);

    landmarksEnabled = config.getBoolean("landmarks.enabled", true);
    landmarkAutomaticCandidates = config.getBoolean("landmarks.automatic-candidates", false);
    landmarkAutoActivate = config.getBoolean("landmarks.auto-activate", false);
    landmarkMaximumRadius =
        boundedDouble(config, "landmarks.maximum-radius-blocks", 96.0D, 4.0D, 512.0D);
    landmarkDiscoveryRadius =
        boundedDouble(
            config, "landmarks.discovery-radius-blocks", 64.0D, 4.0D, landmarkMaximumRadius);
    landmarkEntryCooldownSeconds =
        positiveInt(config, "landmarks.entry-cooldown-seconds", 900, 30, 7 * 24 * 60 * 60);
    landmarkMaxSourceEchoes = positiveInt(config, "landmarks.maximum-source-echoes", 12, 1, 100);
    landmarkClusterWindowSeconds =
        positiveInt(config, "landmarks.cluster-window-seconds", 600, 1, 30 * 24 * 60 * 60);
    landmarkPublicParticipantNames = config.getBoolean("landmarks.public-participant-names", false);
    investigationEnabled = config.getBoolean("investigation.enabled", true);
    investigationMaxConcurrentSessions =
        positiveInt(
            config, "investigation.max-concurrent-sessions", replayMaxGlobalSessions, 1, 1000);
    investigationReplaceExistingSession =
        config.getBoolean("investigation.replace-existing-session", true);
    investigationSessionTimeoutSeconds =
        positiveInt(config, "investigation.session-timeout-seconds", 900, 30, 24 * 60 * 60);
    investigationSearchPageSize = positiveInt(config, "investigation.search-page-size", 8, 1, 100);
    investigationMaxReplayRecords =
        positiveInt(config, "investigation.max-replay-records", 8, 1, 100);
    investigationMaxRadius =
        boundedDouble(config, "investigation.max-radius-blocks", 96.0D, 1.0D, 1024.0D);
    investigationReplayRadius =
        boundedDouble(
            config, "investigation.replay-radius-blocks", 32.0D, 0.0D, investigationMaxRadius);
    investigationMaxTimeWindowSeconds =
        positiveInt(config, "investigation.max-time-window-seconds", 3600, 1, 30 * 24 * 60 * 60);
    investigationReplayWindowSeconds =
        positiveInt(
            config,
            "investigation.replay-window-seconds",
            120,
            0,
            investigationMaxTimeWindowSeconds);
    investigationAllowedPlaybackSpeeds =
        parseSpeeds(config.getDoubleList("investigation.allowed-playback-speeds"));
    investigationDefaultPlaybackSpeed =
        boundedDouble(config, "investigation.default-playback-speed", 1.0D, 0.1D, 8.0D);
    if (!isAllowedInvestigationPlaybackSpeed(investigationDefaultPlaybackSpeed)) {
      warn(
          "investigation.default-playback-speed",
          String.valueOf(investigationDefaultPlaybackSpeed),
          "1.0");
      investigationDefaultPlaybackSpeed = 1.0D;
    }
    investigationStopOnWorldChange = config.getBoolean("investigation.stop-on-world-change", true);
    investigationSafeTeleportSearchDistance =
        positiveInt(config, "investigation.safe-teleport-search-distance", 6, 0, 32);
    echoesEnabled = config.getBoolean("echoes.enabled", true);
    deathEnabled = config.getBoolean("echoes.death.enabled", true);
    createForPvp = config.getBoolean("echoes.death.create-for-pvp", true);
    createForPve = config.getBoolean("echoes.death.create-for-pve", true);
    createForEnvironmental = config.getBoolean("echoes.death.create-for-environmental", true);
    pvpAttributionSeconds =
        positiveInt(config, "echoes.death.pvp-attribution-seconds", 10, 0, 60 * 60);
    minimumReplayFrames =
        positiveInt(config, "echoes.death.minimum-replay-frames", 3, 0, HARD_MAX_RECORDED_FRAMES);
    perPlayerCooldownSeconds =
        positiveInt(config, "echoes.cooldowns.per-player-seconds", 60, 0, 24 * 60 * 60);
    maxActiveGlobal =
        positiveInt(
            config,
            "echoes.limits.max-active-global",
            config.getInt("limits.max-active-echoes", 500),
            1,
            100_000);
    maxActivePerChunk = positiveInt(config, "echoes.limits.max-active-per-chunk", 5, 1, 10_000);
    maxCreatedPerPlayerPerHour =
        positiveInt(config, "echoes.limits.max-created-per-player-per-hour", 20, 0, 100_000);
    overflowStrategy =
        parseOverflow(config.getString("echoes.limits.overflow-strategy", "reject-new"));
    expirationEnabled = config.getBoolean("echoes.expiration.enabled", true);
    defaultExpirationDays = positiveInt(config, "echoes.expiration.default-days", 30, 0, 3650);
    pvpExpirationDays = positiveInt(config, "echoes.expiration.pvp-days", 60, 0, 3650);
    pveExpirationDays = positiveInt(config, "echoes.expiration.pve-days", 30, 0, 3650);
    environmentalExpirationDays =
        positiveInt(config, "echoes.expiration.environmental-days", 14, 0, 3650);
    adminExpirationDays = positiveInt(config, "echoes.expiration.admin-created-days", 0, 0, 3650);
    cleanupIntervalMinutes =
        positiveInt(config, "echoes.expiration.cleanup-interval-minutes", 30, 1, 24 * 60);
    worldListMode = parseWorldListMode(config.getString("echoes.worlds.mode", "denylist"));
    allowlistWorlds = normalize(config.getStringList("echoes.worlds.allowlist"));
    denylistWorlds = normalize(config.getStringList("echoes.worlds.denylist"));
  }

  public boolean isWorldEnabled(World world) {
    if (world == null) {
      return false;
    }
    return isWorldAllowed(world.getUID().toString(), world.getName());
  }

  public boolean isWorldEnabled(EchoLocation location) {
    if (location == null || location.worldId() == null) {
      return false;
    }
    return isWorldAllowed(location.worldId().toString(), location.worldName());
  }

  private boolean isWorldAllowed(String uuid, String name) {
    String normalizedUuid = uuid == null ? "" : uuid.toLowerCase(Locale.ROOT);
    String normalizedName = name == null ? "" : name.toLowerCase(Locale.ROOT);
    if (worldListMode == WorldListMode.ALLOWLIST) {
      return allowlistWorlds.contains(normalizedUuid) || allowlistWorlds.contains(normalizedName);
    }
    return !denylistWorlds.contains(normalizedUuid) && !denylistWorlds.contains(normalizedName);
  }

  public Long expirationFor(EchoType type, long createdAtMillis) {
    if (!expirationEnabled) {
      return null;
    }
    int days =
        switch (type) {
          case PVP_DEATH -> pvpExpirationDays;
          case PVE_DEATH -> pveExpirationDays;
          case ENVIRONMENTAL_DEATH -> environmentalExpirationDays;
          case ADMIN -> adminExpirationDays;
          default -> defaultExpirationDays;
        };
    if (days <= 0) {
      return null;
    }
    return createdAtMillis + Math.multiplyExact((long) days, DAY_MILLIS);
  }

  public boolean isEchoTypeEnabled(EchoType type) {
    return switch (type) {
      case PVP_DEATH -> deathEnabled && createForPvp;
      case PVE_DEATH -> deathEnabled && createForPve;
      case ENVIRONMENTAL_DEATH -> deathEnabled && createForEnvironmental;
      case DEATH -> deathEnabled;
      case MILESTONE, ADMIN -> true;
    };
  }

  public String message(String path, String fallback) {
    return plugin.getConfig().getString(path, fallback);
  }

  public String prefix() {
    return plugin.getConfig().getString("messages.prefix", "");
  }

  public int maxRecordedFrames() {
    return calculateMaxRecordedFrames(recordingDurationSeconds, recordingIntervalTicks);
  }

  public static int calculateMaxRecordedFrames(int durationSeconds, int intervalTicks) {
    if (durationSeconds <= 0 || intervalTicks <= 0) {
      return 1;
    }
    long ticks = (long) durationSeconds * 20L;
    long frames = Math.max(1L, ticks / intervalTicks);
    return (int) Math.min(HARD_MAX_RECORDED_FRAMES, frames);
  }

  private int positiveInt(FileConfiguration config, String path, int fallback, int min, int max) {
    int value = config.getInt(path, fallback);
    if (value < min || value > max) {
      warn(path, String.valueOf(value), String.valueOf(fallback));
      return fallback;
    }
    return value;
  }

  private String firstPath(FileConfiguration config, String preferred, String fallback) {
    return config.contains(preferred) ? preferred : fallback;
  }

  private String firstPath(FileConfiguration config, String first, String second, String third) {
    if (config.contains(first)) {
      return first;
    }
    return config.contains(second) ? second : third;
  }

  private String particleForTheme(String theme) {
    if (theme == null) {
      return "WITCH";
    }
    return switch (theme.toLowerCase(Locale.ROOT)) {
      case "soul", "ghost" -> "SOUL_FIRE_FLAME";
      case "battle" -> "CRIT";
      case "ancient" -> "WITCH";
      case "peaceful" -> "END_ROD";
      default -> "WITCH";
    };
  }

  private double boundedDouble(
      FileConfiguration config, String path, double fallback, double min, double max) {
    double value = config.getDouble(path, fallback);
    if (Double.isNaN(value) || value < min || value > max) {
      warn(path, String.valueOf(value), String.valueOf(fallback));
      return fallback;
    }
    return value;
  }

  private String validatedDatabaseFile(String configured) {
    String value = nonBlank(configured, "echoes.db", "database.file");
    if (value.contains("..") || value.contains("/") || value.contains("\\")) {
      warn("database.file", value, "echoes.db");
      return "echoes.db";
    }
    return value;
  }

  private String nonBlank(String value, String fallback, String path) {
    if (value == null || value.isBlank()) {
      warn(path, String.valueOf(value), fallback);
      return fallback;
    }
    return value;
  }

  private Set<Double> parseSpeeds(List<Double> configured) {
    if (configured == null || configured.isEmpty()) {
      return Set.of(0.25D, 0.5D, 1.0D, 2.0D, 4.0D, 8.0D);
    }
    Set<Double> speeds = new HashSet<>();
    for (Double speed : configured) {
      if (speed != null && !Double.isNaN(speed) && speed >= 0.1D && speed <= 8.0D) {
        speeds.add(speed);
      }
    }
    if (speeds.isEmpty()) {
      warn(
          "investigation.allowed-playback-speeds",
          configured.toString(),
          "[0.25, 0.5, 1, 2, 4, 8]");
      return Set.of(0.25D, 0.5D, 1.0D, 2.0D, 4.0D, 8.0D);
    }
    return Set.copyOf(speeds);
  }

  private OverflowStrategy parseOverflow(String value) {
    if ("remove-oldest".equalsIgnoreCase(value)) {
      return OverflowStrategy.REMOVE_OLDEST;
    }
    if (!"reject-new".equalsIgnoreCase(value)) {
      warn("echoes.limits.overflow-strategy", value, "reject-new");
    }
    return OverflowStrategy.REJECT_NEW;
  }

  private WorldListMode parseWorldListMode(String value) {
    if ("allowlist".equalsIgnoreCase(value)) {
      return WorldListMode.ALLOWLIST;
    }
    if (!"denylist".equalsIgnoreCase(value)) {
      warn("echoes.worlds.mode", value, "denylist");
    }
    return WorldListMode.DENYLIST;
  }

  private void warn(String path, String value, String fallback) {
    plugin
        .getLogger()
        .warning("Invalid config value for " + path + " (" + value + "); using " + fallback + ".");
  }

  private static Set<String> normalize(Iterable<String> values) {
    Set<String> normalized = new HashSet<>();
    for (String value : values) {
      if (value != null && !value.isBlank()) {
        normalized.add(value.toLowerCase(Locale.ROOT));
      }
    }
    return normalized;
  }

  public boolean recordingEnabled() {
    return recordingEnabled;
  }

  public int recordingIntervalTicks() {
    return recordingIntervalTicks;
  }

  public int recordingDurationTicks() {
    return recordingDurationSeconds * 20;
  }

  public int maxTimelineFrames() {
    return calculateMaxTimelineFrames(recordingDurationSeconds);
  }

  public static int calculateMaxTimelineFrames(int durationSeconds) {
    long ticks = Math.max(1L, (long) durationSeconds * 20L + 1L);
    return (int) Math.min(HARD_MAX_RECORDED_FRAMES, ticks);
  }

  public double recordingEntityRadius() {
    return recordingEntityRadius;
  }

  public int recordingMaxEntitiesPerFrame() {
    return recordingMaxEntitiesPerFrame;
  }

  public String databaseFile() {
    return databaseFile;
  }

  public boolean discoveryEnabled() {
    return discoveryEnabled;
  }

  public double discoveryRadius() {
    return discoveryRadius;
  }

  public int discoveryCheckIntervalTicks() {
    return discoveryCheckIntervalTicks;
  }

  public boolean discoverySoundEnabled() {
    return discoverySoundEnabled;
  }

  public String discoverySound() {
    return discoverySound;
  }

  public float discoverySoundVolume() {
    return discoverySoundVolume;
  }

  public float discoverySoundPitch() {
    return discoverySoundPitch;
  }

  public boolean ambientEnabled() {
    return ambientEnabled;
  }

  public int ambientIntervalTicks() {
    return ambientIntervalTicks;
  }

  public double ambientRadius() {
    return ambientRadius;
  }

  public double ambientChance() {
    return ambientChance;
  }

  public String ambientParticle() {
    return ambientParticle;
  }

  public int ambientParticleCount() {
    return ambientParticleCount;
  }

  public String ambientSound() {
    return ambientSound;
  }

  public double ambientSoundChance() {
    return ambientSoundChance;
  }

  public float ambientSoundVolume() {
    return ambientSoundVolume;
  }

  public float ambientSoundPitch() {
    return ambientSoundPitch;
  }

  public int replayPlaybackIntervalTicks() {
    return replayPlaybackIntervalTicks;
  }

  public boolean replayEnabled() {
    return replayEnabled;
  }

  public int replayMaxGlobalSessions() {
    return replayMaxGlobalSessions;
  }

  public boolean replayOneSessionPerPlayer() {
    return replayOneSessionPerPlayer;
  }

  public boolean replayReplaceExistingSession() {
    return replayReplaceExistingSession;
  }

  public int replayTicksPerFrame() {
    return replayTicksPerFrame;
  }

  public double replaySpeed() {
    return replaySpeed;
  }

  public int replayFinalHoldTicks() {
    return replayFinalHoldTicks;
  }

  public boolean replayAutoStopOnDisconnect() {
    return replayAutoStopOnDisconnect;
  }

  public boolean replayAutoStopOnWorldChange() {
    return replayAutoStopOnWorldChange;
  }

  public boolean replayAllowDeadViewers() {
    return replayAllowDeadViewers;
  }

  public double replayMaxDistance() {
    return replayMaxDistance;
  }

  public boolean ghostGlowing() {
    return ghostGlowing;
  }

  public boolean ghostTransparency() {
    return ghostTransparency;
  }

  public boolean ghostShowName() {
    return ghostShowName;
  }

  public boolean particlesEnabled() {
    return particlesEnabled;
  }

  public String particleTheme() {
    return particleTheme;
  }

  public double particleIntensity() {
    return particleIntensity;
  }

  public boolean replayAudioEnabled() {
    return replayAudioEnabled;
  }

  public float replayAudioVolume() {
    return replayAudioVolume;
  }

  public float replayAudioPitch() {
    return replayAudioPitch;
  }

  public String replayParticle() {
    return replayParticle;
  }

  public int replayParticleCount() {
    return replayParticleCount;
  }

  public String replayLabelFormat() {
    return replayLabelFormat;
  }

  public int maxActiveEchoes() {
    return maxActiveGlobal;
  }

  public int maxNearbyResults() {
    return maxNearbyResults;
  }

  public boolean ambientMemoriesEnabled() {
    return ambientMemoriesEnabled;
  }

  public AmbientMemorySettings ambientMemorySettings() {
    return new AmbientMemorySettings(
        TimeUnit.SECONDS.toMillis(ambientMemoryMinimumAgeSeconds),
        TimeUnit.DAYS.toMillis(ambientMemoryMaximumAgeDays),
        ambientMemoryMinimumScore,
        ambientTraceThreshold,
        ambientMemoryThreshold,
        ambientMajorThreshold,
        ambientHistoricThreshold,
        ambientMemoryCandidateLimit);
  }

  public int ambientMemoryMovementThresholdBlocks() {
    return ambientMemoryMovementThresholdBlocks;
  }

  public int ambientMemoryCandidateLimit() {
    return ambientMemoryCandidateLimit;
  }

  public long ambientMemoryClusterWindowMillis() {
    return TimeUnit.SECONDS.toMillis(ambientMemoryClusterSeconds);
  }

  public long ambientMemoryRediscoveryCooldownMillis() {
    return TimeUnit.SECONDS.toMillis(ambientMemoryRediscoveryCooldownSeconds);
  }

  public long ambientMemoryPlayerCooldownMillis() {
    return TimeUnit.SECONDS.toMillis(ambientMemoryPlayerCooldownSeconds);
  }

  public int ambientMemoryRecentLimit() {
    return ambientMemoryRecentLimit;
  }

  public int ambientMemoryPresentationSeconds() {
    return ambientMemoryPresentationSeconds;
  }

  public boolean ambientMemoryTextEnabled() {
    return ambientMemoryTextEnabled;
  }

  public boolean ambientMemorySoundEnabled() {
    return ambientMemorySoundEnabled;
  }

  public boolean ambientMemoryParticlesEnabled() {
    return ambientMemoryParticlesEnabled;
  }

  public boolean ambientPublicParticipantNames() {
    return ambientPublicParticipantNames;
  }

  public boolean landmarksEnabled() {
    return landmarksEnabled;
  }

  public boolean landmarkAutomaticCandidates() {
    return landmarkAutomaticCandidates;
  }

  public boolean landmarkAutoActivate() {
    return landmarkAutoActivate;
  }

  public double landmarkMaximumRadius() {
    return landmarkMaximumRadius;
  }

  public double landmarkDiscoveryRadius() {
    return landmarkDiscoveryRadius;
  }

  public long landmarkEntryCooldownMillis() {
    return TimeUnit.SECONDS.toMillis(landmarkEntryCooldownSeconds);
  }

  public int landmarkMaxSourceEchoes() {
    return landmarkMaxSourceEchoes;
  }

  public long landmarkClusterWindowMillis() {
    return TimeUnit.SECONDS.toMillis(landmarkClusterWindowSeconds);
  }

  public boolean landmarkPublicParticipantNames() {
    return landmarkPublicParticipantNames;
  }

  public boolean investigationEnabled() {
    return investigationEnabled;
  }

  public int investigationMaxConcurrentSessions() {
    return investigationMaxConcurrentSessions;
  }

  public boolean investigationReplaceExistingSession() {
    return investigationReplaceExistingSession;
  }

  public int investigationSessionTimeoutSeconds() {
    return investigationSessionTimeoutSeconds;
  }

  public int investigationSearchPageSize() {
    return investigationSearchPageSize;
  }

  public int investigationMaxReplayRecords() {
    return investigationMaxReplayRecords;
  }

  public double investigationMaxRadius() {
    return investigationMaxRadius;
  }

  public double investigationReplayRadius() {
    return investigationReplayRadius;
  }

  public long investigationMaxTimeWindowMillis() {
    return TimeUnit.SECONDS.toMillis(investigationMaxTimeWindowSeconds);
  }

  public long investigationReplayWindowMillis() {
    return TimeUnit.SECONDS.toMillis(investigationReplayWindowSeconds);
  }

  public double investigationDefaultPlaybackSpeed() {
    return investigationDefaultPlaybackSpeed;
  }

  public Set<Double> investigationAllowedPlaybackSpeeds() {
    return investigationAllowedPlaybackSpeeds;
  }

  public boolean isAllowedInvestigationPlaybackSpeed(double speed) {
    return investigationAllowedPlaybackSpeeds.stream()
        .anyMatch(allowed -> Math.abs(allowed - speed) < 0.0001D);
  }

  public boolean investigationStopOnWorldChange() {
    return investigationStopOnWorldChange;
  }

  public int investigationSafeTeleportSearchDistance() {
    return investigationSafeTeleportSearchDistance;
  }

  public boolean echoesEnabled() {
    return echoesEnabled;
  }

  public int pvpAttributionSeconds() {
    return pvpAttributionSeconds;
  }

  public int minimumReplayFrames() {
    return minimumReplayFrames;
  }

  public int perPlayerCooldownSeconds() {
    return perPlayerCooldownSeconds;
  }

  public int maxActiveGlobal() {
    return maxActiveGlobal;
  }

  public int maxActivePerChunk() {
    return maxActivePerChunk;
  }

  public int maxCreatedPerPlayerPerHour() {
    return maxCreatedPerPlayerPerHour;
  }

  public OverflowStrategy overflowStrategy() {
    return overflowStrategy;
  }

  public int cleanupIntervalMinutes() {
    return cleanupIntervalMinutes;
  }

  public WorldListMode worldListMode() {
    return worldListMode;
  }

  public enum OverflowStrategy {
    REJECT_NEW,
    REMOVE_OLDEST
  }

  public enum WorldListMode {
    ALLOWLIST,
    DENYLIST
  }
}
