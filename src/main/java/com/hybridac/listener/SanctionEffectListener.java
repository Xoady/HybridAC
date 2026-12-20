package com.hybridac.listener;

import com.hybridac.violation.SanctionService;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerMoveEvent;

public final class SanctionEffectListener implements Listener {

    private static final double FREEZE_EPSILON_SQUARED = 0.0004D;

    private final SanctionService sanctionService;

    public SanctionEffectListener(SanctionService sanctionService) {
        this.sanctionService = sanctionService;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        double damage = event.getDamage();
        if (event.getDamager() instanceof Player damager) {
            damage = sanctionService.applyOutgoingDamage(damager, damage);
        }
        if (event.getEntity() instanceof Player victim) {
            damage = sanctionService.applyIncomingDamage(victim, damage);
            sanctionService.applyArmorDamage(victim);
        }
        if (Double.isFinite(damage) && damage >= 0.0D) {
            event.setDamage(damage);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to == null || to.getWorld() == null) {
            return;
        }
        Location anchor = sanctionService.freezeAnchor(event.getPlayer());
        if (anchor == null || anchor.getWorld() == null) {
            return;
        }
        if (!anchor.getWorld().equals(to.getWorld())) {
            event.getPlayer().teleportAsync(anchor);
            return;
        }
        if (to.distanceSquared(anchor) <= FREEZE_EPSILON_SQUARED) {
            return;
        }
        Location corrected = to.clone();
        corrected.setX(anchor.getX());
        corrected.setY(anchor.getY());
        corrected.setZ(anchor.getZ());
        event.setTo(corrected);
    }
}
