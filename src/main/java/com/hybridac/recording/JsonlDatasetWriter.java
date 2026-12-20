package com.hybridac.recording;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hybridac.ml.MlClient;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class JsonlDatasetWriter {

    public record ExportedRecording(Path jsonlPath, Path summaryPath) {
    }

    private final Path datasetDirectory;
    private final Path sessionDirectory;
    private final ObjectMapper objectMapper = MlClient.createObjectMapper();

    public JsonlDatasetWriter(Path datasetDirectory, Path sessionDirectory) {
        this.datasetDirectory = datasetDirectory;
        this.sessionDirectory = sessionDirectory;
    }

    public ExportedRecording export(RecordingSession session) throws IOException {
        Files.createDirectories(datasetDirectory);
        Files.createDirectories(sessionDirectory);

        String baseName = session.label().apiValue() + "_" + session.sessionId();
        Path jsonlPath = datasetDirectory.resolve(baseName + ".jsonl");
        Path summaryPath = sessionDirectory.resolve(baseName + ".json");

        try (BufferedWriter writer = Files.newBufferedWriter(jsonlPath)) {
            for (var hit : session.hits()) {
                writer.write(objectMapper.writeValueAsString(hit));
                writer.newLine();
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("session_id", session.sessionId());
        summary.put("player_uuid", session.playerUuid());
        summary.put("player_name", session.playerName());
        summary.put("label", session.label().apiValue());
        summary.put("world", session.world());
        summary.put("started_at", session.startedAt());
        summary.put("ended_at", session.endedAt());
        summary.put("hit_count", session.hitCount());
        summary.put("jsonl_path", jsonlPath.toString());
        Files.writeString(summaryPath, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(summary));

        return new ExportedRecording(jsonlPath, summaryPath);
    }
}
