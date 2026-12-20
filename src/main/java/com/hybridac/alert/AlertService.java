package com.hybridac.alert;

import com.hybridac.config.PluginConfig;
import com.hybridac.message.MessageService;
import com.hybridac.violation.MlEvaluator.Verdict;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AlertService {

    private static final long COOLDOWN_MILLIS = 1_250L;

    private final Set<UUID> subscribers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastPublished = new ConcurrentHashMap<>();
    private final MessageService messageService;
    private volatile PluginConfig config;

    public AlertService(PluginConfig config, MessageService messageService) {
        this.config = config;
        this.messageService = messageService;
    }

    public void reconfigure(PluginConfig config) {
        this.config = config;
    }

    public boolean toggle(Player moderator) {
        UUID uuid = moderator.getUniqueId();
        if (subscribers.remove(uuid)) {
            return false;
        }
        subscribers.add(uuid);
        return true;
    }

    public void publish(Player target, Verdict verdict, String modelVersion) {
        if (config.alerts().silentMode() || subscribers.isEmpty() || (!verdict.alert() && !verdict.punish())) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = lastPublished.getOrDefault(target.getUniqueId(), 0L);
        if (now - last < COOLDOWN_MILLIS) {
            return;
        }
        lastPublished.put(target.getUniqueId(), now);

        int pct = (int) Math.round(Math.max(0.0D, Math.min(1.0D, verdict.smoothedScore())) * 100.0D);
        String model = modelVersion != null && !modelVersion.isBlank() ? modelVersion : PluginConfig.DEFAULT_MODEL;
        String message = messageService.format("alerts.stream", Map.of(
                "player", target.getName(),
                "confidence", Integer.toString(pct),
                "probability", Integer.toString(pct),
                "checks", model
        ));

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (subscribers.contains(online.getUniqueId())
                    && (online.hasPermission("hybridac.alerts") || online.hasPermission("hybridac.admin"))) {
                online.sendMessage(message);
            }
        }
    }

    public void handlePlayerJoin(Player joined) {
        if (joined.hasPermission("hybridac.alerts") || joined.hasPermission("hybridac.admin")) {
            subscribers.add(joined.getUniqueId());
        }
    }

    public void handlePlayerQuit(Player quit) {
        subscribers.remove(quit.getUniqueId());
        lastPublished.remove(quit.getUniqueId());
    }
}
