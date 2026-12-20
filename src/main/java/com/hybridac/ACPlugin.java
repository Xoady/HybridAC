package com.hybridac;

import com.fasterxml.jackson.databind.JsonNode;
import com.hybridac.alert.AlertService;
import com.hybridac.command.HybridACCommand;
import com.hybridac.command.HybridACCommand.CommandContext;
import com.hybridac.config.PluginConfig;
import com.hybridac.integration.HybridACExpansion;
import com.hybridac.listener.AttackListener;
import com.hybridac.listener.MenuListener;
import com.hybridac.listener.MovementListener;
import com.hybridac.listener.PlayerConnectionListener;
import com.hybridac.listener.SanctionEffectListener;
import com.hybridac.message.MessageService;
import com.hybridac.ml.MlClient;
import com.hybridac.ml.MlService;
import com.hybridac.monitor.ActionbarMonitorService;
import com.hybridac.player.PlayerDataService;
import com.hybridac.recording.JsonlDatasetWriter;
import com.hybridac.recording.RecordingService;
import com.hybridac.stats.StatsService;
import com.hybridac.storage.CredentialsStorage;
import com.hybridac.storage.CredentialsStorage.CredentialsRecord;
import com.hybridac.storage.SQLiteStorageService;
import com.hybridac.util.TaskUtil;
import com.hybridac.violation.SanctionService;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public final class ACPlugin extends JavaPlugin {

    private volatile PluginConfig runtimeConfig;
    private CredentialsStorage credentialsStorage;
    private SQLiteStorageService storageService;
    private ActionbarMonitorService monitorService;
    private RecordingService recordingService;
    private AlertService alertService;
    private MessageService messageService;
    private AttackListener attackListener;
    private MlService mlService;
    private MlClient mlClient;
    private ExecutorService ioExecutor;
    private ExecutorService mlExecutor;
    private volatile String verifiedEndpoint;
    private volatile String verifiedBearer;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Logger logger = getLogger();
        this.credentialsStorage = new CredentialsStorage(this);

        try {
            PluginConfig config = applyCredentials(PluginConfig.load(this));
            this.runtimeConfig = config;

            this.messageService = new MessageService(this);
            this.messageService.load(config.language());

            this.storageService = new SQLiteStorageService(Path.of(config.storage().sqlitePath()), logger);
            this.storageService.initialize();
            StatsService statsService = new StatsService(storageService);

            this.ioExecutor = newDaemonExecutor(1, "HybridAC-IO");
            this.mlExecutor = newDaemonExecutor(4, "HybridAC-ML");

            PlayerDataService playerDataService = new PlayerDataService();
            this.monitorService = new ActionbarMonitorService(this, playerDataService, messageService, () -> this.runtimeConfig);
            this.mlClient = new MlClient(config.ml(), mlExecutor);
            this.alertService = new AlertService(config, messageService);
            SanctionService sanctionService = new SanctionService(this, storageService, statsService, config.punishment());
            this.mlService = new MlService(this, mlClient, storageService, statsService, alertService, sanctionService, monitorService, config);

            JsonlDatasetWriter writer = new JsonlDatasetWriter(
                    Path.of(config.storage().datasetDirectory()),
                    Path.of(config.storage().sessionDirectory())
            );
            this.recordingService = new RecordingService(this, writer, storageService, statsService, mlService, ioExecutor, logger, messageService);
            this.attackListener = new AttackListener(playerDataService, recordingService, mlService, config);

            var pm = getServer().getPluginManager();
            pm.registerEvents(new MovementListener(playerDataService), this);
            pm.registerEvents(new SanctionEffectListener(sanctionService), this);
            pm.registerEvents(new PlayerConnectionListener(playerDataService, recordingService, alertService, sanctionService, monitorService), this);
            pm.registerEvents(new MenuListener(this, messageService), this);
            pm.registerEvents(attackListener, this);

            if (pm.getPlugin("PlaceholderAPI") != null) {
                new HybridACExpansion(playerDataService, messageService, () -> this.runtimeConfig).register();
            }

            CommandContext commandContext = new CommandContext(
                    this,
                    playerDataService,
                    recordingService,
                    monitorService,
                    alertService,
                    messageService,
                    mlClient
            );
            PluginCommand command = getCommand("hybridac");
            if (command == null) {
                throw new IllegalStateException("hybridac command not found in plugin.yml");
            }
            HybridACCommand executor = new HybridACCommand(commandContext);
            command.setExecutor(executor);
            command.setTabCompleter(executor);

            scheduleLicenseCheck();
            logger.info("HybridAC enabled");
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to enable HybridAC", exception);
        }
    }

    @Override
    public void onDisable() {
        if (monitorService != null) {
            monitorService.shutdown();
        }
        if (recordingService != null) {
            recordingService.shutdown();
        }
        if (mlClient != null) {
            mlClient.shutdown();
        }
        shutdownExecutor(ioExecutor);
        shutdownExecutor(mlExecutor);
        if (storageService != null) {
            storageService.close();
        }
    }

    public void reloadRuntime() {
        PluginConfig config = applyCredentials(PluginConfig.load(this));
        this.runtimeConfig = config;
        messageService.load(config.language());
        attackListener.reconfigure(config);
        alertService.reconfigure(config);
        mlService.reconfigure(config);
        mlClient.reconfigure(config.ml());
        getLogger().info("HybridAC runtime config reloaded");
    }

    public void applyPairedCredentials() {
        this.verifiedEndpoint = null;
        this.verifiedBearer = null;
        reloadRuntime();
    }

    public PluginConfig runtimeConfig() {
        return runtimeConfig;
    }

    public CredentialsStorage credentialsStorage() {
        return credentialsStorage;
    }

    private PluginConfig applyCredentials(PluginConfig base) {
        PluginConfig.Ml original = base.ml();
        CredentialsRecord creds = credentialsStorage != null ? credentialsStorage.load().orElse(null) : null;

        String effectiveUrl = original.baseUrl();
        if (verifiedEndpoint != null && !verifiedEndpoint.isBlank()) {
            effectiveUrl = verifiedEndpoint;
        } else if (creds != null && creds.mlEndpoint() != null && !creds.mlEndpoint().isBlank()) {
            effectiveUrl = creds.mlEndpoint();
        }

        String effectiveKey = original.apiKey();
        if (verifiedBearer != null && !verifiedBearer.isBlank()) {
            effectiveKey = verifiedBearer;
        } else if (creds != null && !creds.effectiveToken().isBlank()) {
            effectiveKey = creds.effectiveToken();
        }

        String effectiveModel = creds != null && creds.model() != null && !creds.model().isBlank()
                ? creds.model()
                : original.model();

        return base.withMl(new PluginConfig.Ml(original.enabled(), stripTrailingSlash(effectiveUrl), effectiveKey, effectiveModel));
    }

    private void scheduleLicenseCheck() {
        CredentialsRecord creds = credentialsStorage.load().orElse(null);
        String checkKey = creds != null && creds.apiKey() != null && !creds.apiKey().isBlank()
                ? creds.apiKey()
                : (creds != null ? creds.effectiveToken() : runtimeConfig.ml().apiKey());

        if (checkKey == null || checkKey.isBlank()) {
            getLogger().info(messageService.raw("system.not-paired"));
            return;
        }
        TaskUtil.runAsync(this, () -> verifyLicense(checkKey));
    }

    private void verifyLicense(String apiKey) {
        try {
            String gatewayBase = extractGatewayBase(runtimeConfig.ml().baseUrl());
            String payload = mlClient.objectMapper().writeValueAsString(Map.of("api_key", apiKey));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(gatewayBase + "/api/v1/license/check"))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(4))
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = mlClient.httpClient().send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
                getLogger().warning("License check returned status " + response.statusCode() + ". Running in cached mode.");
                return;
            }
            JsonNode root = mlClient.objectMapper().readTree(response.body());
            if (!root.path("valid").asBoolean(false)) {
                getLogger().warning("License check rejected key. Running in cached mode.");
                return;
            }

            String endpoint = root.path("ml_endpoint").asText("");
            if (!endpoint.isBlank()) {
                this.verifiedEndpoint = normalizeMlEndpoint(endpoint);
            }
            String bearer = root.path("ml_bearer").asText("");
            if (!bearer.isBlank()) {
                this.verifiedBearer = bearer;
            }
            TaskUtil.runGlobal(this, this::reloadRuntime);
            getLogger().info("HybridAC license verified successfully");
        } catch (Exception exception) {
            getLogger().warning("Could not reach license server (" + exception.getMessage() + "). Running in cached mode.");
        }
    }

    public static String extractGatewayBase(String rawUrl) {
        String base = stripTrailingSlash(rawUrl == null || rawUrl.isBlank() ? "https://hybridac.ru" : rawUrl);
        if (base.endsWith("/api/v1/ml")) {
            return base.substring(0, base.length() - "/api/v1/ml".length());
        }
        if (base.endsWith("/api/v1")) {
            return base.substring(0, base.length() - "/api/v1".length());
        }
        return base;
    }

    public static String normalizeMlEndpoint(String endpoint) {
        String normalized = stripTrailingSlash(endpoint);
        if (normalized.endsWith("/infer")) {
            normalized = normalized.substring(0, normalized.length() - "/infer".length());
        }
        return stripTrailingSlash(normalized);
    }

    private static String stripTrailingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private ExecutorService newDaemonExecutor(int threads, String baseName) {
        return Executors.newFixedThreadPool(threads, new ThreadFactory() {
            private int index = 1;

            @Override
            public synchronized Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, threads == 1 ? baseName : baseName + "-" + (index++));
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    private void shutdownExecutor(ExecutorService executor) {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
