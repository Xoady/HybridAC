package com.hybridac.recording;

import com.fasterxml.jackson.databind.JsonNode;
import com.hybridac.ml.MlClient;
import com.hybridac.model.Models.HitSample;
import com.hybridac.model.Models.HitboxPart;
import com.hybridac.model.Models.RecordingLabel;
import com.hybridac.model.Models.VectorSnapshot;
import com.hybridac.recording.JsonlDatasetWriter.ExportedRecording;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonlDatasetWriterTest {

    @TempDir
    Path tempDir;

    @Test
    void exportsSnakeCaseJsonlAndSummary() throws Exception {
        RecordingSession session = new RecordingSession(
                UUID.randomUUID(),
                "Tester",
                RecordingLabel.LEGIT,
                "world",
                "TestServer",
                UUID.randomUUID(),
                "Recorder",
                "smoke"
        );
        session.append(new HitSample(
                UUID.randomUUID(), UUID.randomUUID(), "PLAYER", "world",
                System.currentTimeMillis(), 50, 8.0D, 10.0D, 1.0D, 2.0D, 0.5D, 1.5D, 0.4D, 0.1D, 0.2D, 3.0D,
                new VectorSnapshot(1.0D, 0.0D, 0.0D),
                new VectorSnapshot(1.0D, 0.0D, 0.0D),
                0.03D, HitboxPart.CHEST, true, true,
                new VectorSnapshot(0.1D, 0.0D, 0.0D),
                0.0D, 0.2D, false, false, 0, 0.9D, true, 0.99D
        ));
        session.close();

        JsonlDatasetWriter writer = new JsonlDatasetWriter(tempDir.resolve("datasets"), tempDir.resolve("sessions"));
        ExportedRecording exported = writer.export(session);

        assertTrue(Files.exists(exported.jsonlPath()));
        assertTrue(Files.exists(exported.summaryPath()));
        List<String> lines = Files.readAllLines(exported.jsonlPath());
        assertEquals(1, lines.size());
        JsonNode hitNode = MlClient.createObjectMapper().readTree(lines.get(0));
        assertTrue(hitNode.has("yaw_delta"));
        assertTrue(hitNode.has("hitbox_part"));
    }
}
