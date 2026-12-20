package com.hybridac.listener;

import com.hybridac.alert.AlertService;
import com.hybridac.monitor.ActionbarMonitorService;
import com.hybridac.player.PlayerData;
import com.hybridac.player.PlayerDataService;
import com.hybridac.recording.RecordingService;
import com.hybridac.violation.SanctionService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public final class PlayerConnectionListener implements Listener {

    private final PlayerDataService playerDataService;
    private final RecordingService recordingService;
    private final AlertService alertService;
    private final SanctionService sanctionService;
    private final ActionbarMonitorService monitorService;

    public PlayerConnectionListener(
            PlayerDataService playerDataService,
            RecordingService recordingService,
            AlertService alertService,
            SanctionService sanctionService,
            ActionbarMonitorService monitorService
    ) {
        this.playerDataService = playerDataService;
        this.recordingService = recordingService;
        this.alertService = alertService;
        this.sanctionService = sanctionService;
        this.monitorService = monitorService;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        playerDataService.getOrCreate(event.getPlayer());
        alertService.handlePlayerJoin(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PlayerData data = playerDataService.get(uuid);
        if (data != null) {
            data.clearPendingHits();
        }
        recordingService.stop(uuid);
        alertService.handlePlayerQuit(event.getPlayer());
        sanctionService.clear(uuid);
        monitorService.handlePlayerQuit(uuid);
        playerDataService.remove(uuid);
    }
}
