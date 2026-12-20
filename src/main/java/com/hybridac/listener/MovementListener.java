package com.hybridac.listener;

import com.hybridac.player.PlayerData;
import com.hybridac.player.PlayerDataService;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;

public final class MovementListener implements Listener {

    private static final double TELEPORT_DISTANCE_SQ = 64.0D;

    private final PlayerDataService playerDataService;

    public MovementListener(PlayerDataService playerDataService) {
        this.playerDataService = playerDataService;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getPlayer().hasMetadata("NPC")) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (from.getWorld() == null || !from.getWorld().equals(to.getWorld()) || from.distanceSquared(to) > TELEPORT_DISTANCE_SQ) {
            PlayerData data = playerDataService.get(event.getPlayer().getUniqueId());
            if (data != null) {
                data.combatSession().resetRotations();
            }
            return;
        }
        if (from.getYaw() == to.getYaw() && from.getPitch() == to.getPitch()) {
            return;
        }
        playerDataService.getOrCreate(event.getPlayer()).combatSession().recordRotation(to.getYaw(), to.getPitch());
    }
}
