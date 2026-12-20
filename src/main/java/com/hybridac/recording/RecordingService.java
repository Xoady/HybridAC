package com.hybridac.recording;

import com.hybridac.message.MessageService;
import com.hybridac.ml.MlService;
import com.hybridac.model.Models.HitSample;
import com.hybridac.model.Models.RecordingLabel;
import com.hybridac.recording.JsonlDatasetWriter.ExportedRecording;
import com.hybridac.stats.StatsService;
import com.hybridac.storage.SQLiteStorageService;
import com.hybridac.util.TaskUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class RecordingService {

    private final Map<UUID, RecordingSession> sessions = new ConcurrentHashMap<>();
    private final Set<UUID> detectionExemptPlayers = ConcurrentHashMap.newKeySet();
    private final Plugin plugin;
    private final JsonlDatasetWriter datasetWriter;
    private final SQLiteStorageService storageService;
    private final StatsService statsService;
    private final MlService mlService;
    private final ExecutorService ioExecutor;
    private final Logger logger;
    private final MessageService messageService;

    public RecordingService(
            Plugin plugin,
            JsonlDatasetWriter datasetWriter,
            SQLiteStorageService storageService,
            StatsService statsService,
            MlService mlService,
            ExecutorService ioExecutor,
            Logger logger,
            MessageService messageService
    ) {
        this.plugin = plugin;
        this.datasetWriter = datasetWriter;
        this.storageService = storageService;
        this.statsService = statsService;
        this.mlService = mlService;
        this.ioExecutor = ioExecutor;
        this.logger = logger;
        this.messageService = messageService;
    }

    public boolean start(Player player, RecordingLabel label, CommandSender initiatedBy, String comment) {
        UUID initiatedByUuid = initiatedBy instanceof Player commandPlayer ? commandPlayer.getUniqueId() : null;
        RecordingSession session = new RecordingSession(
                player.getUniqueId(),
                player.getName(),
                label,
                player.getWorld().getName(),
                Bukkit.getServer().getName(),
                initiatedByUuid,
                initiatedBy.getName(),
                comment
        );
        boolean started = sessions.putIfAbsent(player.getUniqueId(), session) == null;
        if (started) {
            detectionExemptPlayers.add(player.getUniqueId());
        }
        return started;
    }

    public Optional<RecordingSession> getSession(UUID playerUuid) {
        return Optional.ofNullable(sessions.get(playerUuid));
    }

    public boolean isDetectionExempt(UUID playerUuid) {
        return detectionExemptPlayers.contains(playerUuid);
    }

    public void recordHit(UUID playerUuid, HitSample sample) {
        RecordingSession session = sessions.get(playerUuid);
        if (session != null) {
            session.append(sample);
            notifyProgress(session);
        }
    }

    public Optional<RecordingSession> stop(UUID playerUuid) {
        detectionExemptPlayers.remove(playerUuid);
        RecordingSession session = sessions.remove(playerUuid);
        if (session == null) {
            return Optional.empty();
        }
        session.close();
        if (!ioExecutor.isShutdown()) {
            ioExecutor.submit(() -> persist(session, true));
        } else {
            persist(session, false);
        }
        return Optional.of(session);
    }

    public void shutdown() {
        List<RecordingSession> active = new ArrayList<>(sessions.values());
        sessions.clear();
        detectionExemptPlayers.clear();
        for (RecordingSession session : active) {
            session.close();
            if (session.hitCount() > 0) {
                persist(session, false);
            }
        }
    }

    private void persist(RecordingSession session, boolean upload) {
        try {
            ExportedRecording exported = datasetWriter.export(session);
            storageService.saveRecordingMetadata(session, exported.jsonlPath().toString());
            statsService.incrementRecordings();
            if (session.label() == RecordingLabel.LEGIT) {
                statsService.incrementLegitHits(session.hitCount());
            } else {
                statsService.incrementCheatHits(session.hitCount());
            }
            if (upload) {
                mlService.uploadDataset(session, exported.jsonlPath());
            }
        } catch (Exception exception) {
            logger.log(Level.WARNING, "Failed to persist recording " + session.sessionId(), exception);
        }
    }

    private void notifyProgress(RecordingSession session) {
        int hitCount = session.hitCount();
        Map<String, String> placeholders = Map.of(
                "label", session.label().apiValue(),
                "player", session.playerName(),
                "hits", Integer.toString(hitCount),
                "initiator", session.initiatedByName()
        );
        if (session.initiatedByUuid() != null) {
            Player initiator = Bukkit.getPlayer(session.initiatedByUuid());
            if (initiator != null && initiator.isOnline()) {
                if (TaskUtil.isFolia()) {
                    TaskUtil.runEntity(plugin, initiator, () -> messageService.sendActionBar(initiator, "recording.progress", placeholders));
                } else {
                    messageService.sendActionBar(initiator, "recording.progress", placeholders);
                }
                return;
            }
        }
        if (hitCount % 10 == 0) {
            logger.info("HybridAC record " + session.label().apiValue() + " for " + session.playerName() + ": " + hitCount + " hits");
        }
    }
}
