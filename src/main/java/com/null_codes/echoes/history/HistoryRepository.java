package com.null_codes.echoes.history;

import com.null_codes.echoes.config.EchoesConfig;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import org.bukkit.plugin.java.JavaPlugin;

public final class HistoryRepository {
  private final JavaPlugin plugin;
  private ExecutorService executor;
  private CompletableFuture<Void> ready = CompletableFuture.completedFuture(null);
  private Path databasePath;

  public HistoryRepository(JavaPlugin plugin) {
    this.plugin = plugin;
  }

  public void start(EchoesConfig config) {
    databasePath = plugin.getDataFolder().toPath().resolve(config.databaseFile());
    executor =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "Echoes-History-Database");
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
                      configure(connection);
                      migrate(connection);
                    }
                  } catch (Exception exception) {
                    throw new CompletionException(exception);
                  }
                },
                executor)
            .whenComplete(
                (ignored, throwable) -> logFailure("initialize history storage", throwable));
  }

  public CompletableFuture<Void> save(HistoryEvent event) {
    return saveAll(List.of(event));
  }

  public CompletableFuture<Void> saveAll(List<HistoryEvent> events) {
    if (events.isEmpty()) {
      return CompletableFuture.completedFuture(null);
    }
    return this.<Void>run(
            connection -> {
              String sql =
                  """
              INSERT OR IGNORE INTO history_events (
                id, type, occurred_at, world_uuid, world_name, x, y, z,
                actor_uuid, actor_name, target_uuid, target_name, subject, summary,
                source, significance, metadata
              ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
              """;
              boolean autoCommit = connection.getAutoCommit();
              connection.setAutoCommit(false);
              try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (HistoryEvent event : events) {
                  write(statement, event);
                  statement.addBatch();
                }
                statement.executeBatch();
                connection.commit();
              } catch (Exception exception) {
                connection.rollback();
                throw exception;
              } finally {
                connection.setAutoCommit(autoCommit);
              }
              return null;
            })
        .whenComplete(
            (ignored, throwable) ->
                logFailure("save " + events.size() + " history event(s)", throwable));
  }

  public CompletableFuture<HistoryPage> query(HistoryQuery query) {
    return run(connection -> {
          QuerySql where = buildWhere(query);
          long total;
          try (PreparedStatement statement =
              connection.prepareStatement("SELECT COUNT(*) FROM history_events " + where.sql())) {
            bind(statement, where.parameters());
            try (ResultSet resultSet = statement.executeQuery()) {
              total = resultSet.next() ? resultSet.getLong(1) : 0L;
            }
          }

          String order =
              switch (query.sort()) {
                case OLDEST -> "occurred_at ASC, id ASC";
                case SIGNIFICANCE -> "significance DESC, occurred_at DESC, id DESC";
                case NEWEST -> "occurred_at DESC, id DESC";
              };
          List<Object> parameters = new ArrayList<>(where.parameters());
          parameters.add((long) query.pageSize());
          parameters.add((long) query.page() * query.pageSize());
          List<HistoryEvent> events = new ArrayList<>();
          try (PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT * FROM history_events "
                      + where.sql()
                      + " ORDER BY "
                      + order
                      + " LIMIT ? OFFSET ?")) {
            bind(statement, parameters);
            try (ResultSet resultSet = statement.executeQuery()) {
              while (resultSet.next()) {
                events.add(read(resultSet));
              }
            }
          }
          return new HistoryPage(events, query.page(), query.pageSize(), total);
        })
        .whenComplete((ignored, throwable) -> logFailure("query history", throwable));
  }

  public CompletableFuture<Long> deleteBefore(long cutoffMillis) {
    return run(connection -> {
          try (PreparedStatement statement =
              connection.prepareStatement("DELETE FROM history_events WHERE occurred_at < ?")) {
            statement.setLong(1, cutoffMillis);
            return (long) statement.executeUpdate();
          }
        })
        .whenComplete((ignored, throwable) -> logFailure("purge old history", throwable));
  }

  public CompletableFuture<HistoryStorageStats> stats() {
    return run(connection -> {
          try (Statement statement = connection.createStatement();
              ResultSet resultSet =
                  statement.executeQuery(
                      "SELECT COUNT(*), MIN(occurred_at), MAX(occurred_at) FROM history_events")) {
            resultSet.next();
            long oldest = resultSet.getLong(2);
            Long oldestValue = resultSet.wasNull() ? null : oldest;
            long newest = resultSet.getLong(3);
            Long newestValue = resultSet.wasNull() ? null : newest;
            return new HistoryStorageStats(resultSet.getLong(1), oldestValue, newestValue);
          }
        })
        .whenComplete((ignored, throwable) -> logFailure("read history statistics", throwable));
  }

  public void shutdown() {
    if (executor == null) {
      return;
    }
    executor.shutdown();
    try {
      if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
        executor.shutdownNow();
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      executor.shutdownNow();
    }
  }

  private <T> CompletableFuture<T> run(Operation<T> operation) {
    return ready.thenCompose(
        ignored ->
            CompletableFuture.supplyAsync(
                () -> {
                  try (Connection connection = connect()) {
                    configure(connection);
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

  private void configure(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute("PRAGMA foreign_keys = ON");
      statement.execute("PRAGMA busy_timeout = 5000");
      statement.execute("PRAGMA journal_mode = WAL");
    }
  }

  private void migrate(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(
          """
          CREATE TABLE IF NOT EXISTS history_events (
            id TEXT PRIMARY KEY,
            type TEXT NOT NULL,
            occurred_at INTEGER NOT NULL,
            world_uuid TEXT NOT NULL,
            world_name TEXT NOT NULL,
            x REAL NOT NULL,
            y REAL NOT NULL,
            z REAL NOT NULL,
            actor_uuid TEXT,
            actor_name TEXT,
            target_uuid TEXT,
            target_name TEXT,
            subject TEXT,
            summary TEXT NOT NULL,
            source TEXT NOT NULL,
            significance REAL NOT NULL DEFAULT 0,
            metadata TEXT NOT NULL DEFAULT ''
          )
          """);
      statement.execute(
          "CREATE INDEX IF NOT EXISTS idx_history_time ON history_events(occurred_at)");
      statement.execute(
          "CREATE INDEX IF NOT EXISTS idx_history_actor ON history_events(actor_uuid, occurred_at)");
      statement.execute(
          "CREATE INDEX IF NOT EXISTS idx_history_world_location ON history_events(world_uuid, x, z, occurred_at)");
      statement.execute(
          "CREATE INDEX IF NOT EXISTS idx_history_type ON history_events(type, occurred_at)");
    }
  }

  private void write(PreparedStatement statement, HistoryEvent event) throws Exception {
    statement.setString(1, event.id().toString());
    statement.setString(2, event.type().name());
    statement.setLong(3, event.occurredAtMillis());
    statement.setString(4, event.worldId().toString());
    statement.setString(5, event.worldName());
    statement.setDouble(6, event.x());
    statement.setDouble(7, event.y());
    statement.setDouble(8, event.z());
    statement.setString(9, event.actorId() == null ? null : event.actorId().toString());
    statement.setString(10, event.actorName());
    statement.setString(11, event.targetId() == null ? null : event.targetId().toString());
    statement.setString(12, event.targetName());
    statement.setString(13, event.subject());
    statement.setString(14, event.summary());
    statement.setString(15, event.source());
    statement.setDouble(16, event.significance());
    statement.setString(17, serializeMetadata(event.metadata()));
  }

  private HistoryEvent read(ResultSet resultSet) throws Exception {
    String actor = resultSet.getString("actor_uuid");
    String target = resultSet.getString("target_uuid");
    return new HistoryEvent(
        UUID.fromString(resultSet.getString("id")),
        HistoryEventType.valueOf(resultSet.getString("type")),
        resultSet.getLong("occurred_at"),
        UUID.fromString(resultSet.getString("world_uuid")),
        resultSet.getString("world_name"),
        resultSet.getDouble("x"),
        resultSet.getDouble("y"),
        resultSet.getDouble("z"),
        actor == null ? null : UUID.fromString(actor),
        resultSet.getString("actor_name"),
        target == null ? null : UUID.fromString(target),
        resultSet.getString("target_name"),
        resultSet.getString("subject"),
        resultSet.getString("summary"),
        resultSet.getString("source"),
        resultSet.getDouble("significance"),
        deserializeMetadata(resultSet.getString("metadata")));
  }

  private QuerySql buildWhere(HistoryQuery query) {
    StringBuilder sql = new StringBuilder("WHERE type <> ?");
    List<Object> parameters = new ArrayList<>();
    parameters.add(HistoryEventType.EXPLOSION.name());
    if (!query.types().isEmpty()) {
      sql.append(" AND type IN (");
      sql.append(String.join(",", java.util.Collections.nCopies(query.types().size(), "?")));
      sql.append(")");
      query.types().stream().map(Enum::name).sorted().forEach(parameters::add);
    }
    if (query.actorId() != null) {
      sql.append(" AND (actor_uuid = ? OR target_uuid = ?)");
      parameters.add(query.actorId().toString());
      parameters.add(query.actorId().toString());
    }
    if (query.actorName() != null) {
      sql.append(
          " AND (lower(actor_name) LIKE ? ESCAPE '\\' OR lower(target_name) LIKE ? ESCAPE '\\')");
      String token = likeToken(query.actorName());
      parameters.add(token);
      parameters.add(token);
    }
    if (query.worldId() != null) {
      sql.append(" AND world_uuid = ?");
      parameters.add(query.worldId().toString());
    }
    if (query.fromMillis() != null) {
      sql.append(" AND occurred_at >= ?");
      parameters.add(query.fromMillis());
    }
    if (query.toMillis() != null) {
      sql.append(" AND occurred_at <= ?");
      parameters.add(query.toMillis());
    }
    if (query.text() != null) {
      sql.append(
          " AND (lower(summary) LIKE ? ESCAPE '\\' OR lower(subject) LIKE ? ESCAPE '\\' OR lower(metadata) LIKE ? ESCAPE '\\')");
      String token = likeToken(query.text());
      parameters.add(token);
      parameters.add(token);
      parameters.add(token);
    }
    if (query.hasLocation()) {
      sql.append(" AND ((x - ?) * (x - ?) + (y - ?) * (y - ?) + (z - ?) * (z - ?)) <= ?");
      parameters.add(query.x());
      parameters.add(query.x());
      parameters.add(query.y());
      parameters.add(query.y());
      parameters.add(query.z());
      parameters.add(query.z());
      parameters.add(query.radius() * query.radius());
    }
    return new QuerySql(sql.toString(), parameters);
  }

  private String likeToken(String value) {
    return "%"
        + value
            .toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        + "%";
  }

  private void bind(PreparedStatement statement, List<Object> parameters) throws SQLException {
    int index = 1;
    for (Object value : parameters) {
      statement.setObject(index++, value);
    }
  }

  private String serializeMetadata(Map<String, String> metadata) throws Exception {
    Properties properties = new Properties();
    metadata.forEach(properties::setProperty);
    StringWriter writer = new StringWriter();
    properties.store(writer, null);
    return writer.toString();
  }

  private Map<String, String> deserializeMetadata(String value) throws Exception {
    if (value == null || value.isBlank()) {
      return Map.of();
    }
    Properties properties = new Properties();
    properties.load(new StringReader(value));
    Map<String, String> metadata = new HashMap<>();
    properties
        .stringPropertyNames()
        .forEach(name -> metadata.put(name, properties.getProperty(name)));
    return metadata;
  }

  private void logFailure(String action, Throwable throwable) {
    if (throwable != null) {
      plugin.getLogger().log(Level.SEVERE, "Failed to " + action + ".", throwable);
    }
  }

  private record QuerySql(String sql, List<Object> parameters) {}

  @FunctionalInterface
  private interface Operation<T> {
    T execute(Connection connection) throws Exception;
  }
}
