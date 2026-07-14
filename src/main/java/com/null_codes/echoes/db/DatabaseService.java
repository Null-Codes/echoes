package com.null_codes.echoes.db;

import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.investigation.EchoQuery;
import com.null_codes.echoes.investigation.EchoQueryResult;
import com.null_codes.echoes.landmark.Landmark;
import com.null_codes.echoes.landmark.LandmarkSource;
import com.null_codes.echoes.landmark.LandmarkStatus;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import com.null_codes.echoes.replay.ReplayFrameCodec;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import org.bukkit.plugin.java.JavaPlugin;

public final class DatabaseService {
  private static final int SCHEMA_VERSION = 4;

  private final JavaPlugin plugin;
  private ExecutorService executor;
  private CompletableFuture<Void> ready = CompletableFuture.completedFuture(null);
  private Path databasePath;

  public DatabaseService(JavaPlugin plugin) {
    this.plugin = plugin;
  }

  public void start(EchoesConfig config) {
    plugin.getDataFolder().mkdirs();
    databasePath = plugin.getDataFolder().toPath().resolve(config.databaseFile());
    executor =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "Echoes-Database");
              thread.setDaemon(false);
              return thread;
            });
    ready =
        CompletableFuture.runAsync(
                () -> {
                  try {
                    Class.forName("org.sqlite.JDBC");
                    Files.createDirectories(databasePath.getParent());
                    try (Connection connection = connect()) {
                      configureConnection(connection);
                      migrateSchema(connection);
                    }
                  } catch (Exception exception) {
                    throw new CompletionException(exception);
                  }
                },
                executor)
            .whenComplete(
                (ignored, throwable) -> {
                  if (throwable != null) {
                    plugin
                        .getLogger()
                        .log(
                            Level.SEVERE,
                            "Failed to initialize Echoes database. Echo persistence is unavailable.",
                            throwable);
                  }
                });
  }

  public CompletableFuture<Void> saveEcho(Echo echo) {
    return this.<Void>run(
            connection -> {
              String sql =
                  """
                    INSERT OR REPLACE INTO echoes (
                        id, type, theme, world_uuid, world_name, x, y, z, yaw, pitch,
                        victim_uuid, victim_name, killer_uuid, killer_name, created_at, expires_at,
                        frames, metadata, discovery_count, playback_count
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """;
              try (PreparedStatement statement = connection.prepareStatement(sql)) {
                EchoLocation location = echo.location();
                statement.setString(1, echo.id().toString());
                statement.setString(2, echo.type().name());
                statement.setString(3, echo.theme());
                statement.setString(4, location.worldId().toString());
                statement.setString(5, location.worldName());
                statement.setDouble(6, location.x());
                statement.setDouble(7, location.y());
                statement.setDouble(8, location.z());
                statement.setFloat(9, location.yaw());
                statement.setFloat(10, location.pitch());
                statement.setString(11, echo.victimUuid().toString());
                statement.setString(12, echo.victimName());
                statement.setString(
                    13, echo.killerUuid() == null ? null : echo.killerUuid().toString());
                statement.setString(14, echo.killerName());
                statement.setLong(15, echo.createdAtMillis());
                if (echo.expiresAtMillis() == null) {
                  statement.setObject(16, null);
                } else {
                  statement.setLong(16, echo.expiresAtMillis());
                }
                statement.setBytes(17, ReplayFrameCodec.serialize(echo.replayFrames()));
                statement.setString(18, serializeMetadata(echo.metadata()));
                statement.setInt(19, echo.discoveryCount());
                statement.setInt(20, echo.playbackCount());
                statement.executeUpdate();
              }
              return null;
            })
        .whenComplete((ignored, throwable) -> logFailure("save echo " + echo.id(), throwable));
  }

  public CompletableFuture<Void> updateEchoStats(
      UUID echoId, int discoveryCount, int playbackCount) {
    return this.<Void>run(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "UPDATE echoes SET discovery_count = ?, playback_count = ? WHERE id = ?")) {
                statement.setInt(1, Math.max(0, discoveryCount));
                statement.setInt(2, Math.max(0, playbackCount));
                statement.setString(3, echoId.toString());
                statement.executeUpdate();
              }
              return null;
            })
        .whenComplete((ignored, throwable) -> logFailure("update echo stats " + echoId, throwable));
  }

  public CompletableFuture<List<Echo>> loadNonExpiredEchoes() {
    return run(connection -> {
          String sql =
              """
                    SELECT id, type, theme, world_uuid, world_name, x, y, z, yaw, pitch,
                           victim_uuid, victim_name, killer_uuid, killer_name, created_at, expires_at,
                           frames, metadata, discovery_count, playback_count
                    FROM echoes
                    WHERE expires_at IS NULL OR expires_at > ?
                    ORDER BY created_at DESC
                    """;
          List<Echo> echoes = new ArrayList<>();
          try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, System.currentTimeMillis());
            try (ResultSet resultSet = statement.executeQuery()) {
              while (resultSet.next()) {
                try {
                  echoes.add(readEcho(resultSet));
                } catch (Exception exception) {
                  plugin
                      .getLogger()
                      .log(
                          Level.WARNING,
                          "Skipped corrupt Echo record "
                              + resultSet.getString("id")
                              + ". The database row was preserved.",
                          exception);
                }
              }
            }
          }
          return echoes;
        })
        .whenComplete((ignored, throwable) -> logFailure("load echoes", throwable));
  }

  public CompletableFuture<EchoQueryResult> queryEchoes(EchoQuery query) {
    return run(connection -> {
          QuerySql sql = buildQuerySql(query);
          List<Echo> echoes = new ArrayList<>();
          try (PreparedStatement statement = connection.prepareStatement(sql.sql())) {
            int parameter = 1;
            for (Object value : sql.parameters()) {
              if (value instanceof String string) {
                statement.setString(parameter++, string);
              } else if (value instanceof Long number) {
                statement.setLong(parameter++, number);
              } else if (value instanceof Double number) {
                statement.setDouble(parameter++, number);
              } else {
                statement.setObject(parameter++, value);
              }
            }
            try (ResultSet resultSet = statement.executeQuery()) {
              while (resultSet.next()) {
                try {
                  echoes.add(readEcho(resultSet));
                } catch (Exception exception) {
                  plugin
                      .getLogger()
                      .log(
                          Level.WARNING,
                          "Skipped corrupt Echo record "
                              + resultSet.getString("id")
                              + " during investigation query.",
                          exception);
                }
              }
            }
          }
          boolean hasNext = echoes.size() > query.pageSize();
          if (hasNext) {
            echoes = new ArrayList<>(echoes.subList(0, query.pageSize()));
          }
          return new EchoQueryResult(query, echoes, hasNext);
        })
        .whenComplete((ignored, throwable) -> logFailure("query echoes", throwable));
  }

  public CompletableFuture<Boolean> deleteEcho(UUID echoId) {
    return run(connection -> {
          try (PreparedStatement discoveries =
              connection.prepareStatement("DELETE FROM echo_discoveries WHERE echo_id = ?")) {
            discoveries.setString(1, echoId.toString());
            discoveries.executeUpdate();
          }
          try (PreparedStatement echoes =
              connection.prepareStatement("DELETE FROM echoes WHERE id = ?")) {
            echoes.setString(1, echoId.toString());
            return echoes.executeUpdate() > 0;
          }
        })
        .whenComplete((ignored, throwable) -> logFailure("delete echo " + echoId, throwable));
  }

  public CompletableFuture<Void> purgeExpired() {
    return this.<Void>run(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      "DELETE FROM echoes WHERE expires_at IS NOT NULL AND expires_at <= ?")) {
                statement.setLong(1, System.currentTimeMillis());
                statement.executeUpdate();
              }
              return null;
            })
        .whenComplete((ignored, throwable) -> logFailure("purge expired echoes", throwable));
  }

  public CompletableFuture<Map<UUID, Set<UUID>>> loadDiscoveries() {
    return run(connection -> {
          Map<UUID, Set<UUID>> discoveries = new HashMap<>();
          try (PreparedStatement statement =
                  connection.prepareStatement("SELECT echo_id, player_uuid FROM echo_discoveries");
              ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
              try {
                UUID echoId = UUID.fromString(resultSet.getString("echo_id"));
                UUID playerId = UUID.fromString(resultSet.getString("player_uuid"));
                discoveries.computeIfAbsent(echoId, ignored -> new HashSet<>()).add(playerId);
              } catch (IllegalArgumentException exception) {
                plugin
                    .getLogger()
                    .warning("Skipped corrupt discovery row; database row was preserved.");
              }
            }
          }
          return discoveries;
        })
        .whenComplete((ignored, throwable) -> logFailure("load discoveries", throwable));
  }

  public CompletableFuture<Void> saveDiscovery(UUID echoId, UUID playerId) {
    return this.<Void>run(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      """
                    INSERT OR IGNORE INTO echo_discoveries (echo_id, player_uuid, discovered_at)
                    VALUES (?, ?, ?)
                    """)) {
                statement.setString(1, echoId.toString());
                statement.setString(2, playerId.toString());
                statement.setLong(3, System.currentTimeMillis());
                statement.executeUpdate();
              }
              return null;
            })
        .whenComplete((ignored, throwable) -> logFailure("save discovery", throwable));
  }

  public CompletableFuture<Set<UUID>> loadDisabledPlayers() {
    return run(connection -> {
          Set<UUID> disabledPlayers = new HashSet<>();
          try (PreparedStatement statement =
                  connection.prepareStatement(
                      "SELECT player_uuid FROM player_settings WHERE discovery_enabled = 0");
              ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
              try {
                disabledPlayers.add(UUID.fromString(resultSet.getString("player_uuid")));
              } catch (IllegalArgumentException exception) {
                plugin
                    .getLogger()
                    .warning("Skipped corrupt player settings row; database row was preserved.");
              }
            }
          }
          return disabledPlayers;
        })
        .whenComplete((ignored, throwable) -> logFailure("load player settings", throwable));
  }

  public CompletableFuture<Void> saveDiscoveryEnabled(UUID playerId, boolean enabled) {
    return this.<Void>run(
            connection -> {
              try (PreparedStatement statement =
                  connection.prepareStatement(
                      """
                    INSERT INTO player_settings (player_uuid, discovery_enabled, updated_at)
                    VALUES (?, ?, ?)
                    ON CONFLICT(player_uuid) DO UPDATE SET
                        discovery_enabled = excluded.discovery_enabled,
                        updated_at = excluded.updated_at
                    """)) {
                statement.setString(1, playerId.toString());
                statement.setInt(2, enabled ? 1 : 0);
                statement.setLong(3, System.currentTimeMillis());
                statement.executeUpdate();
              }
              return null;
            })
        .whenComplete((ignored, throwable) -> logFailure("save player setting", throwable));
  }

  public CompletableFuture<List<Landmark>> loadLandmarks() {
    return run(connection -> {
          List<Landmark> landmarks = new ArrayList<>();
          String sql =
              """
                    SELECT id, display_name, world_uuid, world_name, x, y, z, radius, source, status,
                           significance_score, created_at, history_start, history_end, source_echo_ids,
                           summary, lore, admin_note, created_by, lore_locked, updated_at
                    FROM landmarks
                    WHERE status <> 'REJECTED'
                    ORDER BY display_name ASC
                    """;
          try (PreparedStatement statement = connection.prepareStatement(sql);
              ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
              landmarks.add(readLandmark(resultSet));
            }
          }
          return landmarks;
        })
        .whenComplete((ignored, throwable) -> logFailure("load landmarks", throwable));
  }

  public CompletableFuture<Void> saveLandmark(Landmark landmark) {
    return this.<Void>run(
            connection -> {
              String sql =
                  """
                    INSERT INTO landmarks (
                        id, display_name, world_uuid, world_name, x, y, z, radius, source, status,
                        significance_score, created_at, history_start, history_end, source_echo_ids,
                        summary, lore, admin_note, created_by, lore_locked, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        display_name = excluded.display_name,
                        world_uuid = excluded.world_uuid,
                        world_name = excluded.world_name,
                        x = excluded.x,
                        y = excluded.y,
                        z = excluded.z,
                        radius = excluded.radius,
                        source = excluded.source,
                        status = excluded.status,
                        significance_score = excluded.significance_score,
                        history_start = excluded.history_start,
                        history_end = excluded.history_end,
                        source_echo_ids = excluded.source_echo_ids,
                        summary = excluded.summary,
                        lore = excluded.lore,
                        admin_note = excluded.admin_note,
                        lore_locked = excluded.lore_locked,
                        updated_at = excluded.updated_at
                    """;
              try (PreparedStatement statement = connection.prepareStatement(sql)) {
                EchoLocation center = landmark.center();
                statement.setString(1, landmark.id().toString());
                statement.setString(2, landmark.displayName());
                statement.setString(3, center.worldId().toString());
                statement.setString(4, center.worldName());
                statement.setDouble(5, center.x());
                statement.setDouble(6, center.y());
                statement.setDouble(7, center.z());
                statement.setDouble(8, landmark.radius());
                statement.setString(9, landmark.source().name());
                statement.setString(10, landmark.status().name());
                statement.setDouble(11, landmark.significanceScore());
                statement.setLong(12, landmark.createdAtMillis());
                statement.setLong(13, landmark.historyStartMillis());
                statement.setLong(14, landmark.historyEndMillis());
                statement.setString(15, serializeUuidList(landmark.sourceEchoIds()));
                statement.setString(16, landmark.summary());
                statement.setString(17, landmark.lore());
                statement.setString(18, landmark.adminNote());
                statement.setString(
                    19, landmark.createdBy() == null ? null : landmark.createdBy().toString());
                statement.setInt(20, landmark.loreLocked() ? 1 : 0);
                statement.setLong(21, landmark.updatedAtMillis());
                statement.executeUpdate();
              }
              return null;
            })
        .whenComplete(
            (ignored, throwable) -> logFailure("save landmark " + landmark.id(), throwable));
  }

  public void shutdown() {
    if (executor != null) {
      executor.shutdown();
      try {
        if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
          plugin
              .getLogger()
              .warning("Timed out waiting for Echoes database tasks to finish; forcing shutdown.");
          executor.shutdownNow();
        }
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
        executor.shutdownNow();
      }
    }
  }

  private <T> CompletableFuture<T> run(DatabaseOperation<T> operation) {
    return ready.thenCompose(
        ignored ->
            CompletableFuture.supplyAsync(
                () -> {
                  try (Connection connection = connect()) {
                    configureConnection(connection);
                    return operation.execute(connection);
                  } catch (Exception exception) {
                    throw new CompletionException(exception);
                  }
                },
                executor));
  }

  private Connection connect() throws SQLException {
    return DriverManager.getConnection("jdbc:sqlite:" + databasePath.toAbsolutePath());
  }

  private void configureConnection(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute("PRAGMA foreign_keys = ON");
      statement.execute("PRAGMA busy_timeout = 5000");
    }
  }

  private void migrateSchema(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute("PRAGMA journal_mode = WAL");
      statement.execute(
          """
                    CREATE TABLE IF NOT EXISTS echoes (
                        id TEXT PRIMARY KEY,
                        type TEXT NOT NULL,
                        theme TEXT NOT NULL,
                        world_uuid TEXT NOT NULL,
                        world_name TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL,
                        pitch REAL NOT NULL,
                        victim_uuid TEXT NOT NULL,
                        victim_name TEXT NOT NULL,
                        killer_uuid TEXT,
                        killer_name TEXT,
                        created_at INTEGER NOT NULL,
                        frames BLOB NOT NULL
                    )
                    """);
      statement.execute("CREATE INDEX IF NOT EXISTS idx_echoes_created_at ON echoes(created_at)");
      statement.execute(
          """
                    CREATE TABLE IF NOT EXISTS echo_discoveries (
                        echo_id TEXT NOT NULL,
                        player_uuid TEXT NOT NULL,
                        discovered_at INTEGER NOT NULL,
                        PRIMARY KEY (echo_id, player_uuid),
                        FOREIGN KEY (echo_id) REFERENCES echoes(id) ON DELETE CASCADE
                    )
                    """);
      statement.execute(
          "CREATE INDEX IF NOT EXISTS idx_echo_discoveries_player ON echo_discoveries(player_uuid)");
      statement.execute(
          """
                    CREATE TABLE IF NOT EXISTS player_settings (
                        player_uuid TEXT PRIMARY KEY,
                        discovery_enabled INTEGER NOT NULL DEFAULT 1,
                        updated_at INTEGER NOT NULL
                    )
                    """);
      statement.execute(
          """
                    CREATE TABLE IF NOT EXISTS landmarks (
                        id TEXT PRIMARY KEY,
                        display_name TEXT NOT NULL,
                        world_uuid TEXT NOT NULL,
                        world_name TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        radius REAL NOT NULL,
                        source TEXT NOT NULL,
                        status TEXT NOT NULL,
                        significance_score REAL NOT NULL,
                        created_at INTEGER NOT NULL,
                        history_start INTEGER NOT NULL,
                        history_end INTEGER NOT NULL,
                        source_echo_ids TEXT NOT NULL DEFAULT '',
                        summary TEXT NOT NULL DEFAULT '',
                        lore TEXT NOT NULL DEFAULT '',
                        admin_note TEXT NOT NULL DEFAULT '',
                        created_by TEXT,
                        lore_locked INTEGER NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL
                    )
                    """);
      statement.execute("CREATE INDEX IF NOT EXISTS idx_landmarks_world ON landmarks(world_uuid)");
      statement.execute("CREATE INDEX IF NOT EXISTS idx_landmarks_status ON landmarks(status)");
      statement.execute("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
    }

    ensureColumn(connection, "echoes", "expires_at", "INTEGER");
    ensureColumn(connection, "echoes", "metadata", "TEXT NOT NULL DEFAULT ''");
    ensureColumn(connection, "echoes", "discovery_count", "INTEGER NOT NULL DEFAULT 0");
    ensureColumn(connection, "echoes", "playback_count", "INTEGER NOT NULL DEFAULT 0");

    try (Statement statement = connection.createStatement()) {
      statement.execute("CREATE INDEX IF NOT EXISTS idx_echoes_expires_at ON echoes(expires_at)");
      try (ResultSet resultSet =
          statement.executeQuery("SELECT version FROM schema_version LIMIT 1")) {
        if (!resultSet.next()) {
          statement.executeUpdate(
              "INSERT INTO schema_version (version) VALUES (" + SCHEMA_VERSION + ")");
        } else if (resultSet.getInt("version") < SCHEMA_VERSION) {
          statement.executeUpdate("UPDATE schema_version SET version = " + SCHEMA_VERSION);
        }
      }
    }
  }

  private void ensureColumn(Connection connection, String table, String column, String definition)
      throws SQLException {
    try (PreparedStatement statement =
            connection.prepareStatement("PRAGMA table_info(" + table + ")");
        ResultSet resultSet = statement.executeQuery()) {
      while (resultSet.next()) {
        if (column.equalsIgnoreCase(resultSet.getString("name"))) {
          return;
        }
      }
    }
    try (Statement statement = connection.createStatement()) {
      statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }
  }

  private Echo readEcho(ResultSet resultSet) throws Exception {
    UUID id = UUID.fromString(resultSet.getString("id"));
    EchoType type = EchoType.valueOf(resultSet.getString("type"));
    String theme = resultSet.getString("theme");
    EchoLocation location =
        new EchoLocation(
            UUID.fromString(resultSet.getString("world_uuid")),
            resultSet.getString("world_name"),
            resultSet.getDouble("x"),
            resultSet.getDouble("y"),
            resultSet.getDouble("z"),
            resultSet.getFloat("yaw"),
            resultSet.getFloat("pitch"));
    UUID victimUuid = UUID.fromString(resultSet.getString("victim_uuid"));
    String victimName = resultSet.getString("victim_name");
    String killerUuidValue = resultSet.getString("killer_uuid");
    UUID killerUuid = killerUuidValue == null ? null : UUID.fromString(killerUuidValue);
    String killerName = resultSet.getString("killer_name");
    long createdAt = resultSet.getLong("created_at");
    long expiresAtValue = resultSet.getLong("expires_at");
    Long expiresAt = resultSet.wasNull() ? null : expiresAtValue;
    return new Echo(
        id,
        victimUuid,
        victimName,
        killerUuid,
        killerName,
        type,
        theme,
        createdAt,
        expiresAt,
        location,
        ReplayFrameCodec.deserialize(resultSet.getBytes("frames")),
        deserializeMetadata(resultSet.getString("metadata")),
        resultSet.getInt("discovery_count"),
        resultSet.getInt("playback_count"));
  }

  private Landmark readLandmark(ResultSet resultSet) throws SQLException {
    EchoLocation center =
        new EchoLocation(
            UUID.fromString(resultSet.getString("world_uuid")),
            resultSet.getString("world_name"),
            resultSet.getDouble("x"),
            resultSet.getDouble("y"),
            resultSet.getDouble("z"),
            0.0F,
            0.0F);
    String createdByValue = resultSet.getString("created_by");
    return new Landmark(
        UUID.fromString(resultSet.getString("id")),
        resultSet.getString("display_name"),
        center,
        resultSet.getDouble("radius"),
        LandmarkSource.valueOf(resultSet.getString("source")),
        LandmarkStatus.valueOf(resultSet.getString("status")),
        resultSet.getDouble("significance_score"),
        resultSet.getLong("created_at"),
        resultSet.getLong("history_start"),
        resultSet.getLong("history_end"),
        deserializeUuidList(resultSet.getString("source_echo_ids")),
        resultSet.getString("summary"),
        resultSet.getString("lore"),
        resultSet.getString("admin_note"),
        createdByValue == null ? null : UUID.fromString(createdByValue),
        resultSet.getInt("lore_locked") != 0,
        resultSet.getLong("updated_at"));
  }

  private String serializeUuidList(List<UUID> values) {
    return values.stream().map(UUID::toString).collect(java.util.stream.Collectors.joining(","));
  }

  private List<UUID> deserializeUuidList(String value) {
    if (value == null || value.isBlank()) {
      return List.of();
    }
    List<UUID> ids = new ArrayList<>();
    for (String token : value.split(",")) {
      if (!token.isBlank()) {
        ids.add(UUID.fromString(token.trim()));
      }
    }
    return ids;
  }

  private QuerySql buildQuerySql(EchoQuery query) {
    StringBuilder sql =
        new StringBuilder(
            """
              SELECT id, type, theme, world_uuid, world_name, x, y, z, yaw, pitch,
                     victim_uuid, victim_name, killer_uuid, killer_name, created_at, expires_at,
                     frames, metadata, discovery_count, playback_count
              FROM echoes
              WHERE 1 = 1
              """);
    List<Object> parameters = new ArrayList<>();
    if (query.playerToken() != null) {
      sql.append(
          """
           AND (
             lower(victim_name) LIKE ? ESCAPE '\\'
             OR lower(killer_name) LIKE ? ESCAPE '\\'
             OR lower(victim_uuid) LIKE ? ESCAPE '\\'
             OR lower(COALESCE(killer_uuid, '')) LIKE ? ESCAPE '\\'
           )
          """);
      String token = "%" + escapeLike(query.playerToken()) + "%";
      parameters.add(token);
      parameters.add(token);
      parameters.add(token);
      parameters.add(token);
    }
    if (query.worldToken() != null) {
      sql.append(
          " AND (lower(world_name) LIKE ? ESCAPE '\\' OR lower(world_uuid) LIKE ? ESCAPE '\\')");
      String token = "%" + escapeLike(query.worldToken()) + "%";
      parameters.add(token);
      parameters.add(token);
    }
    if (query.type() != null) {
      sql.append(" AND type = ?");
      parameters.add(query.type().name());
    }
    if (query.fromMillis() != null) {
      sql.append(" AND created_at >= ?");
      parameters.add(query.fromMillis());
    }
    if (query.toMillis() != null) {
      sql.append(" AND created_at <= ?");
      parameters.add(query.toMillis());
    }
    if (query.hasRadius()) {
      sql.append(
          """
           AND world_uuid = ?
           AND ((x - ?) * (x - ?) + (y - ?) * (y - ?) + (z - ?) * (z - ?)) <= ?
          """);
      double radiusSquared = query.radiusBlocks() * query.radiusBlocks();
      parameters.add(query.radiusWorldId().toString());
      parameters.add(query.radiusX());
      parameters.add(query.radiusX());
      parameters.add(query.radiusY());
      parameters.add(query.radiusY());
      parameters.add(query.radiusZ());
      parameters.add(query.radiusZ());
      parameters.add(radiusSquared);
    }
    String direction = query.sortDirection() == EchoQuery.SortDirection.ASCENDING ? "ASC" : "DESC";
    sql.append(" ORDER BY created_at ").append(direction).append(", id ").append(direction);
    sql.append(" LIMIT ? OFFSET ?");
    parameters.add((long) query.pageSize() + 1L);
    parameters.add((long) (query.page() - 1) * query.pageSize());
    return new QuerySql(sql.toString(), parameters);
  }

  private String escapeLike(String value) {
    return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }

  private String serializeMetadata(Map<String, String> metadata) throws IOException {
    Properties properties = new Properties();
    metadata.forEach(properties::setProperty);
    StringWriter writer = new StringWriter();
    properties.store(writer, null);
    return writer.toString();
  }

  private Map<String, String> deserializeMetadata(String value) throws IOException {
    if (value == null || value.isBlank()) {
      return Map.of();
    }
    Properties properties = new Properties();
    properties.load(new StringReader(value));
    Map<String, String> metadata = new HashMap<>();
    for (String name : properties.stringPropertyNames()) {
      metadata.put(name, properties.getProperty(name));
    }
    return metadata;
  }

  private void logFailure(String action, Throwable throwable) {
    if (throwable != null) {
      plugin.getLogger().log(Level.SEVERE, "Failed to " + action + ".", throwable);
    }
  }

  private record QuerySql(String sql, List<Object> parameters) {}

  @FunctionalInterface
  private interface DatabaseOperation<T> {
    T execute(Connection connection) throws Exception;
  }
}
