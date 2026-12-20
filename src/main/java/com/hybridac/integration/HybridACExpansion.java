package com.hybridac.integration;

import com.hybridac.config.PluginConfig;
import com.hybridac.message.MessageService;
import com.hybridac.player.PlayerData;
import com.hybridac.player.PlayerDataService;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Supplier;

public final class HybridACExpansion extends PlaceholderExpansion {

    private final PlayerDataService playerDataService;
    private final MessageService messageService;
    private final Supplier<PluginConfig> configSupplier;

    public HybridACExpansion(PlayerDataService playerDataService, MessageService messageService, Supplier<PluginConfig> configSupplier) {
        this.playerDataService = playerDataService;
        this.messageService = messageService;
        this.configSupplier = configSupplier;
    }

    @Override
    public @NotNull String getAuthor() {
        return "HybridAC";
    }

    @Override
    public @NotNull String getIdentifier() {
        return "hybridac";
    }

    @Override
    public @NotNull String getVersion() {
        return "1.0.0";
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer offlinePlayer, @NotNull String params) {
        if (offlinePlayer == null || !offlinePlayer.isOnline()) {
            return "";
        }
        Player player = offlinePlayer.getPlayer();
        if (player == null || !params.equalsIgnoreCase("alerts")) {
            return null;
        }
        PlayerData data = playerDataService.get(player.getUniqueId());
        if (data == null) {
            return "";
        }
        List<Double> history = data.suspicionState().mlHistory();
        if (history.isEmpty()) {
            return "";
        }

        PluginConfig.Alerts alerts = configSupplier.get().alerts();
        String lowColor = messageService.format("monitor.color-low");
        String medColor = messageService.format("monitor.color-medium");
        String highColor = messageService.format("monitor.color-high");
        StringBuilder builder = new StringBuilder();

        for (int i = 0; i < history.size(); i++) {
            int pct = (int) Math.round(history.get(i) * 100.0D);
            String color = pct >= alerts.redThreshold() ? highColor : (pct >= alerts.yellowThreshold() ? medColor : lowColor);
            if (i > 0) {
                builder.append(' ');
            }
            builder.append(color).append(pct).append('%');
        }
        return builder.toString();
    }
}
