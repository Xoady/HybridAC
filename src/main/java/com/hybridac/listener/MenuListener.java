package com.hybridac.listener;

import com.hybridac.menu.SuspectedMenu;
import com.hybridac.message.MessageService;
import com.hybridac.util.TaskUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;

public final class MenuListener implements Listener {

    private final Plugin plugin;
    private final MessageService messageService;

    public MenuListener(Plugin plugin, MessageService messageService) {
        this.plugin = plugin;
        this.messageService = messageService;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SuspectedMenu menu)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player moderator) || event.getRawSlot() < 0) {
            return;
        }
        UUID targetUuid = menu.playerUuid(event.getRawSlot());
        if (targetUuid == null) {
            return;
        }
        Player target = Bukkit.getPlayer(targetUuid);
        if (target == null || !target.isOnline()) {
            messageService.send(moderator, "menu.player-offline");
            return;
        }
        String targetName = target.getName();
        moderator.closeInventory();
        moderator.teleportAsync(target.getLocation()).thenAccept(success -> {
            if (Boolean.TRUE.equals(success)) {
                TaskUtil.runEntity(plugin, moderator, () -> {
                    if (moderator.isOnline()) {
                        messageService.send(moderator, "menu.teleported", Map.of("player", targetName));
                    }
                });
            }
        });
    }
}
