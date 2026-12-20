package com.hybridac.monitor;

import com.hybridac.config.PluginConfig;
import com.hybridac.message.MessageService;
import com.hybridac.player.PlayerData;
import com.hybridac.player.PlayerDataService;
import com.hybridac.util.TaskUtil;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class ActionbarMonitorService {

    private final Map<UUID, UUID> viewerToTarget = new ConcurrentHashMap<>();
    private final Plugin plugin;
    private final PlayerDataService playerDataService;
    private final MessageService messageService;
    private final Supplier<PluginConfig> configSupplier;
    private TaskUtil.CancellableTask tickerTask;

    public ActionbarMonitorService(
            Plugin plugin,
            PlayerDataService playerDataService,
            MessageService messageService,
            Supplier<PluginConfig> configSupplier
    ) {
        this.plugin = plugin;
        this.playerDataService = playerDataService;
        this.messageService = messageService;
        this.configSupplier = configSupplier;
        this.tickerTask = TaskUtil.runTimer(plugin, this::tick, 5L, 5L);
    }

    public void addMonitor(Player viewer, Player target) {
        viewerToTarget.put(viewer.getUniqueId(), target.getUniqueId());
        messageService.send(viewer, "commands.monitor.started", Map.of("target", target.getName()));
        renderSingle(viewer, target);
    }

    public boolean removeMonitor(Player viewer) {
        if (viewerToTarget.remove(viewer.getUniqueId()) == null) {
            return false;
        }
        messageService.send(viewer, "commands.monitor.stopped");
        sendActionBar(viewer, "");
        return true;
    }

    public void handlePlayerQuit(UUID playerUuid) {
        viewerToTarget.remove(playerUuid);
    }

    public void clearAll() {
        for (UUID viewerId : viewerToTarget.keySet()) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) {
                sendActionBar(viewer, "");
            }
        }
        viewerToTarget.clear();
    }

    public Map<UUID, UUID> activeMonitors() {
        return Collections.unmodifiableMap(viewerToTarget);
    }

    public void notifyInference(UUID targetUuid, String targetName, double cheatProbability, double cps) {
        if (viewerToTarget.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, UUID> entry : viewerToTarget.entrySet()) {
            if (!entry.getValue().equals(targetUuid)) {
                continue;
            }
            Player viewer = Bukkit.getPlayer(entry.getKey());
            if (viewer != null && viewer.isOnline()) {
                sendFormattedActionBar(viewer, targetName, cheatProbability, cps);
            }
        }
    }

    private void tick() {
        if (viewerToTarget.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, UUID> entry : viewerToTarget.entrySet()) {
            UUID viewerId = entry.getKey();
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null || !viewer.isOnline()) {
                viewerToTarget.remove(viewerId);
                continue;
            }
            Player target = Bukkit.getPlayer(entry.getValue());
            if (target == null || !target.isOnline()) {
                sendActionBar(viewer, messageService.format("monitor.offline"));
                continue;
            }
            renderSingle(viewer, target);
        }
    }

    private void renderSingle(Player viewer, Player target) {
        PlayerData data = playerDataService.get(target.getUniqueId());
        double prob = data == null ? 0.0D : data.suspicionState().displayProbability();
        double cps = data == null ? 0.0D : data.combatSession().cpsContext();
        sendFormattedActionBar(viewer, target.getName(), prob, cps);
    }

    private void sendFormattedActionBar(Player viewer, String targetName, double cheatProbability, double cps) {
        double pct = Math.min(100.0D, Math.max(0.0D, cheatProbability * 100.0D));
        PluginConfig.Alerts alerts = configSupplier.get().alerts();
        String colorKey = pct >= alerts.redThreshold()
                ? "monitor.color-high"
                : (pct >= alerts.yellowThreshold() ? "monitor.color-medium" : "monitor.color-low");
        String message = messageService.format("monitor.actionbar", Map.of(
                "player", targetName,
                "color", messageService.raw(colorKey),
                "probability", String.format(Locale.US, "%.1f", pct),
                "cps", String.format(Locale.US, "%.0f", cps)
        ));
        sendActionBar(viewer, message);
    }

    private void sendActionBar(Player viewer, String text) {
        if (TaskUtil.isFolia()) {
            TaskUtil.runEntity(plugin, viewer, () -> viewer.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text)));
        } else {
            viewer.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
        }
    }

    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        clearAll();
    }
}
