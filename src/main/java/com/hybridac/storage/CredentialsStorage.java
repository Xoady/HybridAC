package com.hybridac.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;

public final class CredentialsStorage {

    private final File file;
    private final ObjectMapper mapper = new ObjectMapper();
    private final JavaPlugin plugin;
    private volatile CredentialsRecord cached;

    public CredentialsStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        File dir = new File(plugin.getDataFolder(), "storage");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        this.file = new File(dir, "credentials.json");
        this.cached = readFromFile().orElse(null);
    }

    public record CredentialsRecord(
            String apiKey,
            String mlBearer,
            String serverName,
            String plan,
            String model,
            String mlEndpoint,
            long pairedAt
    ) {
        public String effectiveToken() {
            if (mlBearer != null && !mlBearer.isBlank()) {
                return mlBearer;
            }
            return apiKey != null && !apiKey.isBlank() ? apiKey : "";
        }
    }

    public synchronized Optional<CredentialsRecord> load() {
        if (cached != null) {
            return Optional.of(cached);
        }
        cached = readFromFile().orElse(null);
        return Optional.ofNullable(cached);
    }

    public synchronized void save(CredentialsRecord record) {
        Path tempPath = file.toPath().resolveSibling("credentials.json.tmp");
        try {
            mapper.writerWithDefaultPrettyPrinter().writeValue(tempPath.toFile(), record);
            try {
                Files.move(tempPath, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempPath, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            restrictPermissions(file.toPath());
            this.cached = record;
        } catch (IOException exception) {
            try {
                Files.deleteIfExists(tempPath);
            } catch (IOException ignored) {
            }
            plugin.getLogger().log(Level.SEVERE, "Failed to save credentials to " + file.getAbsolutePath(), exception);
        }
    }

    private void restrictPermissions(Path path) {
        try {
            Files.setPosixFilePermissions(path, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException | IOException ignored) {
        }
    }

    private Optional<CredentialsRecord> readFromFile() {
        if (!file.exists() || file.length() == 0) {
            return Optional.empty();
        }
        try {
            JsonNode root = mapper.readTree(file);
            if (root == null || !root.isObject()) {
                return Optional.empty();
            }
            return Optional.of(new CredentialsRecord(
                    root.path("apiKey").asText(""),
                    root.path("mlBearer").asText(""),
                    root.path("serverName").asText(""),
                    root.path("plan").asText(""),
                    root.path("model").asText(""),
                    root.path("mlEndpoint").asText(""),
                    root.path("pairedAt").asLong(0L)
            ));
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Failed to parse credentials from " + file.getAbsolutePath(), exception);
            return Optional.empty();
        }
    }
}
