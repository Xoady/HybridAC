package com.hybridac.storage;

import com.hybridac.model.Models.RecordingLabel;
import com.hybridac.model.Models.StatsSnapshot;
import com.hybridac.model.Models.SuspicionSnapshot;
import com.hybridac.recording.RecordingSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SQLiteStorageServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void initializesWritesAndReloadsAllTables() throws Exception {
        Path dbPath = tempDir.resolve("hybridac.db");
        Logger logger = Logger.getLogger("HybridAC-SQLiteTest");
        UUID playerUuid = UUID.randomUUID();

        try (SQLiteStorageService storage = new SQLiteStorageService(dbPath, logger)) {
            storage.initialize();
            storage.incrementCounter("total_legit_hits", 12L);
            storage.incrementCounter("total_cheat_hits", 5L);
            storage.incrementCounter("total_recordings", 1L);
            storage.incrementCounter("total_punishments", 2L);
            storage.incrementCounter("total_ml_inferences", 9L);
            storage.saveModelMetadata("Hybrid 1 Mini", "2026-12-25T12:00:00Z");

            RecordingSession session = new RecordingSession(
                    playerUuid,
                    "Tester",
                    RecordingLabel.LEGIT,
                    "world",
                    "TestServer",
                    UUID.randomUUID(),
                    "Recorder",
                    "compat-check"
            );
            session.close();
            storage.saveRecordingMetadata(session, tempDir.resolve("session.jsonl").toString());
            storage.savePunishment(playerUuid, "Tester", 88.5D, List.of("ml", "flag=1"));
            storage.saveMlRequest(playerUuid, "infer", 20, 200, "Hybrid 1 Mini");
            storage.saveSuspicionSummary(playerUuid, new SuspicionSnapshot(0.82D, 0.79D, 3, List.of("ml")));
        }

        assertTrue(Files.exists(dbPath));

        try (SQLiteStorageService reopened = new SQLiteStorageService(dbPath, logger)) {
            reopened.initialize();
            StatsSnapshot snapshot = reopened.loadStatsSnapshot();
            assertEquals(12L, snapshot.totalLegitHits());
            assertEquals(5L, snapshot.totalCheatHits());
            assertEquals(1L, snapshot.totalRecordings());
            assertEquals(2L, snapshot.totalPunishments());
            assertEquals(9L, snapshot.totalMlInferences());
            assertEquals("Hybrid 1 Mini", snapshot.lastModelVersion());
            assertEquals("2026-12-25T12:00:00Z", snapshot.lastTrainingTime());
        }

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
             Statement statement = connection.createStatement()) {
            assertEquals(1, queryCount(statement, "recording_metadata"));
            assertEquals(1, queryCount(statement, "punish_logs"));
            assertEquals(1, queryCount(statement, "ml_request_history"));
            assertEquals(1, queryCount(statement, "suspicion_summaries"));
            assertEquals(1, queryCount(statement, "model_metadata"));
        }
    }

    private int queryCount(Statement statement, String table) throws Exception {
        try (ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertTrue(rs.next());
            return rs.getInt(1);
        }
    }
}
