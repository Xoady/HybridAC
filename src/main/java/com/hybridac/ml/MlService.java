package com.hybridac.ml;

import com.hybridac.ACPlugin;
import com.hybridac.alert.AlertService;
import com.hybridac.config.PluginConfig;
import com.hybridac.ml.MlDto.DatasetUploadRequest;
import com.hybridac.ml.MlDto.InferenceRequest;
import com.hybridac.model.Models.HitSample;
import com.hybridac.model.Models.MlVerdict;
import com.hybridac.monitor.ActionbarMonitorService;
import com.hybridac.player.PlayerData;
import com.hybridac.recording.RecordingSession;
import com.hybridac.stats.StatsService;
import com.hybridac.storage.SQLiteStorageService;
import com.hybridac.util.TaskUtil;
import com.hybridac.violation.MlEvaluator;
import com.hybridac.violation.MlEvaluator.Verdict;
import com.hybridac.violation.SanctionService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class MlService {

    private static final long FLUSH_DELAY_TICKS = 100L;

    private final ACPlugin plugin;
    private final Logger logger;
    private final MlClient mlClient;
    private final SQLiteStorageService storageService;
    private final StatsService statsService;
    private final AlertService alertService;
    private final SanctionService sanctionService;
    private final ActionbarMonitorService monitorService;
    private volatile PluginConfig config;
    private volatile MlEvaluator evaluator;
    private volatile String lastRecordedModelVersion = "";

    public MlService(
            ACPlugin plugin,
            MlClient mlClient,
            SQLiteStorageService storageService,
            StatsService statsService,
            AlertService alertService,
            SanctionService sanctionService,
            ActionbarMonitorService monitorService,
            PluginConfig config
    ) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
        this.mlClient = mlClient;
        this.storageService = storageService;
        this.statsService = statsService;
        this.alertService = alertService;
        this.sanctionService = sanctionService;
        this.monitorService = monitorService;
        this.config = config;
        this.evaluator = new MlEvaluator(config.detection());
    }

    public void reconfigure(PluginConfig config) {
        this.config = config;
        this.evaluator = new MlEvaluator(config.detection());
        this.sanctionService.reconfigure(config.punishment());
    }

    public void uploadDataset(RecordingSession session, Path filePath) {
        PluginConfig current = this.config;
        if (!current.ml().enabled() || session.hitCount() == 0) {
            return;
        }

        DatasetUploadRequest request = new DatasetUploadRequest(
                session.sessionId().toString(),
                session.playerUuid().toString(),
                session.playerName(),
                session.label().apiValue(),
                session.world(),
                session.startedAt(),
                session.hits(),
                current.ml().model(),
                session.comment(),
                session.serverName()
        );

        mlClient.uploadDataset(request).whenComplete((result, throwable) -> {
            if (throwable != null) {
                logger.log(Level.WARNING, "Dataset upload failed for " + filePath + ": " + rootCauseMessage(throwable));
                storageService.saveMlRequest(session.playerUuid(), "dataset_upload", session.hitCount(), 500, "upload_failed");
                return;
            }
            boolean accepted = result.body() != null && result.body().accepted();
            storageService.saveMlRequest(session.playerUuid(), "dataset_upload", session.hitCount(), result.statusCode(), accepted ? "uploaded" : "upload_rejected");
        });
    }

    public void handleHit(Player player, PlayerData playerData, HitSample sample) {
        PluginConfig current = this.config;
        if (!current.ml().enabled()) {
            return;
        }
        int windowSize = current.detection().windowSize();
        int minHitWindow = current.detection().minimumHitWindow();
        long token = playerData.enqueueHit(sample, windowSize);
        if (token < 0L) {
            List<HitSample> batch = playerData.drainIfReady(0L, 1, true);
            if (!batch.isEmpty()) {
                submitInference(player.getUniqueId(), player.getName(), playerData, batch);
            }
            return;
        }
        if (token > 0L) {
            UUID playerUuid = player.getUniqueId();
            TaskUtil.runEntityDelayed(plugin, player, () -> {
                List<HitSample> batch = playerData.drainIfReady(token, minHitWindow, false);
                if (batch.isEmpty()) {
                    return;
                }
                Player online = Bukkit.getPlayer(playerUuid);
                if (online != null && online.isOnline()) {
                    submitInference(playerUuid, online.getName(), playerData, batch);
                }
            }, FLUSH_DELAY_TICKS);
        }
    }

    private void submitInference(UUID playerUuid, String playerName, PlayerData playerData, List<HitSample> hits) {
        PluginConfig current = this.config;
        if (!current.ml().enabled() || hits.isEmpty()) {
            return;
        }

        InferenceRequest request = new InferenceRequest(playerUuid.toString(), hits.size(), hits, current.ml().model());
        mlClient.infer(request).whenComplete((result, throwable) -> {
            if (throwable != null) {
                logger.log(Level.WARNING, "ML inference failed for " + playerName + ": " + rootCauseMessage(throwable));
                storageService.saveMlRequest(playerUuid, "infer", hits.size(), 500, "infer_failed");
                return;
            }
            if (result.body() == null) {
                storageService.saveMlRequest(playerUuid, "infer", hits.size(), result.statusCode(), "empty_response");
                return;
            }

            String modelVer = notBlankOr(result.body().modelVersion(), current.ml().model());
            String featureVer = notBlankOr(result.body().featureVersion(), "window-v2");
            double rawProb = result.body().probabilityCheat();
            double probability = Double.isFinite(rawProb) ? Math.max(0.0D, Math.min(1.0D, rawProb)) : 0.0D;

            Instant inferredAt = Instant.now();
            MlVerdict mlVerdict = new MlVerdict(probability, result.body().label(), modelVer, featureVer, inferredAt);

            statsService.incrementMlInferences();
            if (!modelVer.equals(lastRecordedModelVersion)) {
                lastRecordedModelVersion = modelVer;
                statsService.updateModelMetadata(modelVer, inferredAt.toString());
            }
            storageService.saveMlRequest(playerUuid, "infer", hits.size(), result.statusCode(), modelVer);

            Player online = Bukkit.getPlayer(playerUuid);
            if (online == null || !online.isOnline()) {
                return;
            }
            TaskUtil.runEntity(plugin, online, () -> {
                Player currentOnline = Bukkit.getPlayer(playerUuid);
                if (currentOnline == null || !currentOnline.isOnline()) {
                    return;
                }
                playerData.suspicionState().recordMlVerdict(mlVerdict);
                Verdict verdict = evaluator.evaluate(playerData.suspicionState());
                storageService.saveSuspicionSummary(playerUuid, playerData.suspicionState().snapshot());
                alertService.publish(currentOnline, verdict, modelVer);
                sanctionService.handleVerdict(currentOnline, playerData.suspicionState(), verdict);
                monitorService.notifyInference(playerUuid, currentOnline.getName(), playerData.suspicionState().displayProbability(), playerData.combatSession().cpsContext());
            });
        });
    }

    private String notBlankOr(String value, String fallback) {
        return value != null && !value.isBlank() ? value : fallback;
    }

    private String rootCauseMessage(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }
}
