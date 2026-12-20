package com.hybridac.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hybridac.model.Models.StatsSnapshot;
import com.hybridac.model.Models.SuspicionSnapshot;
import com.hybridac.recording.RecordingSession;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.Closeable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class SQLiteStorageService implements Closeable {

    private static final List<String> SCHEMA = List.of(
            "CREATE TABLE IF NOT EXISTS stats (key TEXT PRIMARY KEY, value INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS punish_logs (id INTEGER PRIMARY KEY AUTOINCREMENT, player_uuid TEXT NOT NULL, player_name TEXT NOT NULL, score REAL NOT NULL, reasons TEXT NOT NULL, created_at INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS recording_metadata (session_id TEXT PRIMARY KEY, player_uuid TEXT NOT NULL, player_name TEXT NOT NULL, label TEXT NOT NULL, world TEXT NOT NULL, started_at INTEGER NOT NULL, ended_at INTEGER NOT NULL, hit_count INTEGER NOT NULL, file_path TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS ml_request_history (id INTEGER PRIMARY KEY AUTOINCREMENT, player_uuid TEXT NOT NULL, request_type TEXT NOT NULL, payload_size INTEGER NOT NULL, response_code INTEGER NOT NULL, model_version TEXT NOT NULL, created_at INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS suspicion_summaries (player_uuid TEXT PRIMARY KEY, code_score REAL NOT NULL, ml_score REAL NOT NULL, bot_score REAL NOT NULL, hybrid_score REAL NOT NULL, evidence_count INTEGER NOT NULL, reasons TEXT NOT NULL, updated_at INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS model_metadata (id INTEGER PRIMARY KEY CHECK (id = 1), last_model_version TEXT NOT NULL, last_training_time TEXT NOT NULL)"
    );

    private final Path databasePath;
    private final Logger logger;
    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "HybridAC-DB-Writer");
        thread.setDaemon(true);
        return thread;
    });
    private HikariDataSource dataSource;

    public SQLiteStorageService(Path databasePath, Logger logger) {
        this.databasePath = databasePath;
        this.logger = logger;
    }

    public void initialize() throws Exception {
        Path parent = databasePath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite:" + databasePath);
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(1);
        config.setPoolName("HybridAC-SQLite");
        config.setConnectionTestQuery("SELECT 1");
        config.setConnectionInitSql("PRAGMA journal_mode=WAL; PRAGMA busy_timeout=5000; PRAGMA synchronous=NORMAL;");
        this.dataSource = new HikariDataSource(config);

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            for (String ddl : SCHEMA) {
                statement.executeUpdate(ddl);
            }
        }
    }

    public void incrementCounter(String key, long delta) {
        submitWrite("incrementCounter", () -> {
            String sql = "INSERT INTO stats(key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = value + excluded.value";
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, key);
                statement.setLong(2, delta);
                statement.executeUpdate();
            }
        });
    }

    public StatsSnapshot loadStatsSnapshot() {
        Map<String, Long> statMap = new HashMap<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT key, value FROM stats");
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                statMap.put(rs.getString("key"), rs.getLong("value"));
            }
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to load stats snapshot", exception);
        }

        String modelVersion = "unavailable";
        String trainingTime = "never";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT last_model_version, last_training_time FROM model_metadata WHERE id = 1");
             ResultSet rs = statement.executeQuery()) {
            if (rs.next()) {
                modelVersion = rs.getString("last_model_version");
                trainingTime = rs.getString("last_training_time");
            }
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to load model metadata", exception);
        }

        return new StatsSnapshot(
                statMap.getOrDefault("total_legit_hits", 0L),
                statMap.getOrDefault("total_cheat_hits", 0L),
                statMap.getOrDefault("total_recordings", 0L),
                statMap.getOrDefault("total_punishments", 0L),
                statMap.getOrDefault("total_ml_inferences", 0L),
                modelVersion,
                trainingTime
        );
    }

    public void saveRecordingMetadata(RecordingSession session, String filePath) {
        submitWrite("saveRecordingMetadata", () -> {
            String sql = "INSERT OR REPLACE INTO recording_metadata(session_id, player_uuid, player_name, label, world, started_at, ended_at, hit_count, file_path) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, session.sessionId().toString());
                statement.setString(2, session.playerUuid().toString());
                statement.setString(3, session.playerName());
                statement.setString(4, session.label().apiValue());
                statement.setString(5, session.world());
                statement.setLong(6, session.startedAt());
                statement.setLong(7, session.endedAt());
                statement.setInt(8, session.hitCount());
                statement.setString(9, filePath);
                statement.executeUpdate();
            }
        });
    }

    public void savePunishment(UUID playerUuid, String playerName, double score, List<String> reasons) {
        submitWrite("savePunishment", () -> {
            String sql = "INSERT INTO punish_logs(player_uuid, player_name, score, reasons, created_at) VALUES (?, ?, ?, ?, ?)";
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerUuid.toString());
                statement.setString(2, playerName);
                statement.setDouble(3, score);
                statement.setString(4, objectMapper.writeValueAsString(reasons));
                statement.setLong(5, System.currentTimeMillis());
                statement.executeUpdate();
            }
        });
    }

    public void saveMlRequest(UUID playerUuid, String type, int payloadSize, int responseCode, String modelVersion) {
        String safeModel = modelVersion != null && !modelVersion.isBlank() ? modelVersion : "lite";
        submitWrite("saveMlRequest", () -> {
            String sql = "INSERT INTO ml_request_history(player_uuid, request_type, payload_size, response_code, model_version, created_at) VALUES (?, ?, ?, ?, ?, ?)";
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerUuid.toString());
                statement.setString(2, type);
                statement.setInt(3, payloadSize);
                statement.setInt(4, responseCode);
                statement.setString(5, safeModel);
                statement.setLong(6, System.currentTimeMillis());
                statement.executeUpdate();
            }
        });
    }

    public void saveSuspicionSummary(UUID playerUuid, SuspicionSnapshot snapshot) {
        submitWrite("saveSuspicionSummary", () -> {
            String sql = """
                    INSERT INTO suspicion_summaries(player_uuid, code_score, ml_score, bot_score, hybrid_score, evidence_count, reasons, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(player_uuid) DO UPDATE SET
                        code_score = excluded.code_score,
                        ml_score = excluded.ml_score,
                        bot_score = excluded.bot_score,
                        hybrid_score = excluded.hybrid_score,
                        evidence_count = excluded.evidence_count,
                        reasons = excluded.reasons,
                        updated_at = excluded.updated_at
                    """;
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, playerUuid.toString());
                statement.setDouble(2, 0.0D);
                statement.setDouble(3, snapshot.mlScore());
                statement.setDouble(4, 0.0D);
                statement.setDouble(5, snapshot.smoothedConfidence());
                statement.setInt(6, snapshot.evidenceCount());
                statement.setString(7, objectMapper.writeValueAsString(snapshot.reasons()));
                statement.setLong(8, System.currentTimeMillis());
                statement.executeUpdate();
            }
        });
    }

    public void saveModelMetadata(String modelVersion, String lastTrainingTime) {
        String safeModel = modelVersion != null && !modelVersion.isBlank() ? modelVersion : "lite";
        String safeTime = lastTrainingTime != null && !lastTrainingTime.isBlank() ? lastTrainingTime : "never";
        submitWrite("saveModelMetadata", () -> {
            String sql = """
                    INSERT INTO model_metadata(id, last_model_version, last_training_time)
                    VALUES (1, ?, ?)
                    ON CONFLICT(id) DO UPDATE SET
                        last_model_version = excluded.last_model_version,
                        last_training_time = excluded.last_training_time
                    """;
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, safeModel);
                statement.setString(2, safeTime);
                statement.executeUpdate();
            }
        });
    }

    @Override
    public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) {
                writer.shutdownNow();
            }
        } catch (InterruptedException exception) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @FunctionalInterface
    private interface SqlTask {
        void run() throws Exception;
    }

    private void submitWrite(String op, SqlTask task) {
        if (writer.isShutdown() || dataSource == null || dataSource.isClosed()) {
            return;
        }
        writer.submit(() -> {
            try {
                task.run();
            } catch (Exception exception) {
                logger.log(Level.WARNING, "SQLite write failed in " + op, exception);
            }
        });
    }
}
