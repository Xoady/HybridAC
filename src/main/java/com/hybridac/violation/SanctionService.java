package com.hybridac.violation;

import com.hybridac.config.PluginConfig;
import com.hybridac.stats.StatsService;
import com.hybridac.storage.SQLiteStorageService;
import com.hybridac.util.TaskUtil;
import com.hybridac.violation.MlEvaluator.Verdict;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class SanctionService {

    private static final Pattern SAFE_NAME = Pattern.compile("[^A-Za-z0-9_]");

    private final JavaPlugin plugin;
    private final SQLiteStorageService storageService;
    private final StatsService statsService;
    private final FlagTracker flagTracker = new FlagTracker();
    private volatile PluginConfig.Punishment config;

    public SanctionService(JavaPlugin plugin, SQLiteStorageService storageService, StatsService statsService, PluginConfig.Punishment config) {
        this.plugin = plugin;
        this.storageService = storageService;
        this.statsService = statsService;
        this.config = config;
    }

    public void reconfigure(PluginConfig.Punishment config) {
        this.config = config;
    }

    public void clear(UUID playerUuid) {
        flagTracker.clear(playerUuid);
    }

    public void handleVerdict(Player player, PlayerSuspicionState suspicionState, Verdict verdict) {
        if (!verdict.alert() && !verdict.punish()) {
            return;
        }
        PluginConfig.Punishment current = this.config;
        if (!current.enabled() || current.flags().isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        int flag = flagTracker.recordFlag(player.getUniqueId(), now, current.resetSeconds(), current.cooldownSeconds());
        if (flag <= 0) {
            return;
        }

        suspicionState.markAction(now);
        List<String> commands = current.flags().get(flag);
        if (commands == null || commands.isEmpty()) {
            return;
        }

        double smoothedPercent = Math.min(100.0D, Math.max(0.0D, verdict.smoothedScore() * 100.0D));
        dispatchCommands(player.getName(), flag, smoothedPercent, commands);
        storageService.savePunishment(
                player.getUniqueId(),
                player.getName(),
                smoothedPercent,
                List.of("ml", "flag=" + flag, "probability=" + formatPercent(smoothedPercent))
        );
        statsService.incrementPunishments();
    }

    private void dispatchCommands(String playerName, int flag, double probabilityPercent, List<String> commands) {
        TaskUtil.runGlobal(plugin, () -> {
            for (String command : commands) {
                String resolved = formatCommand(command, playerName, flag, probabilityPercent);
                if (!resolved.isEmpty()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);
                }
            }
        });
    }

    static String formatCommand(String template, String playerName, int flag, double probabilityPercent) {
        if (template == null || template.isBlank()) {
            return "";
        }
        String safePlayer = playerName == null ? "" : SAFE_NAME.matcher(playerName).replaceAll("");
        String formattedPercent = formatPercent(probabilityPercent);
        String resolved = template
                .replace("%player%", safePlayer)
                .replace("%flag%", Integer.toString(flag))
                .replace("%probability%", formattedPercent)
                .replace("%progress%", formattedPercent)
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim();
        if (resolved.startsWith("/")) {
            resolved = resolved.substring(1).trim();
        }
        return resolved;
    }

    private static String formatPercent(double value) {
        double clamped = Double.isFinite(value) ? Math.max(0.0D, Math.min(100.0D, value)) : 0.0D;
        if (Math.abs(clamped - Math.rint(clamped)) < 1.0E-9D) {
            return Integer.toString((int) Math.rint(clamped));
        }
        return String.format(Locale.ROOT, "%.2f", clamped);
    }

    static final class FlagTracker {
        private final Map<UUID, FlagState> states = new ConcurrentHashMap<>();

        int recordFlag(UUID playerUuid, long nowMillis, long resetSeconds, long cooldownSeconds) {
            FlagState state = states.computeIfAbsent(playerUuid, ignored -> new FlagState());
            long resetMillis = Math.max(0L, resetSeconds) * 1_000L;
            long cooldownMillis = Math.max(0L, cooldownSeconds) * 1_000L;
            synchronized (state) {
                if (cooldownMillis > 0L && state.lastFlagMillis > 0L && nowMillis - state.lastFlagMillis < cooldownMillis) {
                    return 0;
                }
                if (resetMillis > 0L && state.lastFlagMillis > 0L && nowMillis - state.lastFlagMillis > resetMillis) {
                    state.count = 0;
                }
                state.lastFlagMillis = nowMillis;
                return ++state.count;
            }
        }

        void clear(UUID playerUuid) {
            states.remove(playerUuid);
        }

        private static final class FlagState {
            private int count;
            private long lastFlagMillis;
        }
    }
}
