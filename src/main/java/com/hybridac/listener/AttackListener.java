package com.hybridac.listener;

import com.hybridac.config.PluginConfig;
import com.hybridac.ml.MlService;
import com.hybridac.model.Models.HitSample;
import com.hybridac.player.PlayerData;
import com.hybridac.player.PlayerDataService;
import com.hybridac.recording.RecordingService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

public final class AttackListener implements Listener {

    private final PlayerDataService playerDataService;
    private final RecordingService recordingService;
    private final MlService mlService;
    private final HitSampleFactory hitSampleFactory = new HitSampleFactory();
    private volatile PluginConfig config;

    public AttackListener(
            PlayerDataService playerDataService,
            RecordingService recordingService,
            MlService mlService,
            PluginConfig config
    ) {
        this.playerDataService = playerDataService;
        this.recordingService = recordingService;
        this.mlService = mlService;
        this.config = config;
    }

    public void reconfigure(PluginConfig config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !(event.getEntity() instanceof Player target)) {
            return;
        }
        if (player.getUniqueId().equals(target.getUniqueId()) || player.hasMetadata("NPC") || target.hasMetadata("NPC")) {
            return;
        }
        if (!config.enabled() || !config.isWorldAllowed(player.getWorld().getName())) {
            return;
        }

        PlayerData playerData = playerDataService.getOrCreate(player);
        HitSample sample = hitSampleFactory.create(player, target, playerData);
        playerData.combatSession().recordHit(sample);
        recordingService.recordHit(player.getUniqueId(), sample);

        if (!recordingService.isDetectionExempt(player.getUniqueId())) {
            mlService.handleHit(player, playerData, sample);
        }
    }
}
