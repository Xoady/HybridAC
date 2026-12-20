package com.hybridac.violation;

import com.hybridac.config.PluginConfig;
import com.hybridac.stats.StatsService;
import com.hybridac.storage.SQLiteStorageService;
import com.hybridac.util.TaskUtil;
import com.hybridac.violation.MlEvaluator.Verdict;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class SanctionService {

    private static final Pattern SAFE_NAME = Pattern.compile("[^A-Za-z0-9_]");

    private final JavaPlugin plugin;
    private final SQLiteStorageService storageService;
    private final StatsService statsService;
    private final Map<UUID, SessionState> sessionStates = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveSanctions> activeSanctions = new ConcurrentHashMap<>();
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
        sessionStates.remove(playerUuid);
        activeSanctions.remove(playerUuid);
    }

    public void handleVerdict(Player player, PlayerSuspicionState suspicionState, Verdict verdict) {
        if (!verdict.alert() && !verdict.punish()) {
            return;
        }
        PluginConfig.Punishment current = this.config;
        if (current.alertOnly() || current.thresholds().isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        long minIntervalMillis = current.minimumIntervalSeconds() * 1_000L;
        if (minIntervalMillis > 0L && now - suspicionState.lastActionMillis() < minIntervalMillis) {
            return;
        }

        double smoothedPercent = Math.min(100.0D, Math.max(0.0D, verdict.smoothedScore() * 100.0D));
        SessionState session = sessionStates.computeIfAbsent(player.getUniqueId(), ignored -> new SessionState());
        boolean executedAny = false;

        synchronized (session) {
            session.resetIfExpired(now, current.sessionWindowSeconds() * 1_000L);
            for (PluginConfig.Threshold threshold : current.thresholds()) {
                if (smoothedPercent < threshold.value()) {
                    continue;
                }
                if (threshold.value() >= 90.0D && !verdict.punish()) {
                    continue;
                }
                if (!session.applied.add(threshold.value())) {
                    continue;
                }
                executeThreshold(player, smoothedPercent, threshold, now);
                executedAny = true;
            }
        }

        if (executedAny) {
            suspicionState.markAction(now);
        }
    }

    public double applyOutgoingDamage(Player player, double damage) {
        ActiveSanctions sanctions = activeSanctions.get(player.getUniqueId());
        return sanctions == null ? damage : damage * sanctions.outgoingDamageMultiplier(System.currentTimeMillis());
    }

    public double applyIncomingDamage(Player player, double damage) {
        ActiveSanctions sanctions = activeSanctions.get(player.getUniqueId());
        return sanctions == null ? damage : damage * sanctions.incomingDamageMultiplier(System.currentTimeMillis());
    }

    public void applyArmorDamage(Player player) {
        ActiveSanctions sanctions = activeSanctions.get(player.getUniqueId());
        if (sanctions == null) {
            return;
        }
        double multiplier = sanctions.armorDamageMultiplier(System.currentTimeMillis());
        if (!Double.isFinite(multiplier) || multiplier <= 1.0D) {
            return;
        }
        int extraDamage = (int) Math.min(1000L, Math.max(1L, Math.round(multiplier - 1.0D)));
        PlayerInventory inventory = player.getInventory();
        ItemStack[] armor = inventory.getArmorContents();
        boolean updated = false;

        for (int i = 0; i < armor.length; i++) {
            ItemStack item = armor[i];
            if (item == null || item.getType() == Material.AIR) {
                continue;
            }
            int maxDurability = item.getType().getMaxDurability();
            if (maxDurability <= 0) {
                continue;
            }
            ItemMeta meta = item.getItemMeta();
            if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
                continue;
            }
            int nextDamage = damageable.getDamage() + extraDamage;
            if (nextDamage >= maxDurability) {
                armor[i] = null;
            } else {
                damageable.setDamage(nextDamage);
                item.setItemMeta(meta);
                armor[i] = item;
            }
            updated = true;
        }
        if (updated) {
            inventory.setArmorContents(armor);
        }
    }

    public Location freezeAnchor(Player player) {
        ActiveSanctions sanctions = activeSanctions.get(player.getUniqueId());
        if (sanctions == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        Location anchor = sanctions.freezeAnchor(now);
        if (anchor == null && !sanctions.hasActiveEffects(now)) {
            activeSanctions.remove(player.getUniqueId());
        }
        return anchor;
    }

    private void executeThreshold(Player player, double progress, PluginConfig.Threshold threshold, long now) {
        for (PluginConfig.Action action : threshold.actions()) {
            long untilMillis = now + Math.max(1L, action.durationSeconds()) * 1_000L;
            switch (action.normalizedType()) {
                case "COMMAND" -> dispatchCommands(player, progress, threshold.value(), action.commands());
                case "REDUCE_DAMAGE" -> sanctions(player.getUniqueId()).applyOutgoingDamage(sanitize(action.multiplier(), 0.0D, 1.0D), untilMillis);
                case "INCREASE_DAMAGE" -> sanctions(player.getUniqueId()).applyIncomingDamage(sanitize(action.multiplier(), 1.0D, 10.0D), untilMillis);
                case "ARMOR_BREAK" -> sanctions(player.getUniqueId()).applyArmorDamage(sanitize(action.multiplier(), 1.0D, 100.0D), untilMillis);
                case "FREEZE" -> sanctions(player.getUniqueId()).freeze(player.getLocation(), untilMillis);
                default -> plugin.getLogger().warning("Unknown punishment action type: " + action.type());
            }
        }
        storageService.savePunishment(
                player.getUniqueId(),
                player.getName(),
                progress,
                List.of("ml", "progress=" + format(progress), "threshold=" + format(threshold.value()))
        );
        statsService.incrementPunishments();
    }

    private void dispatchCommands(Player player, double progress, double threshold, List<String> commands) {
        String safePlayer = SAFE_NAME.matcher(player.getName()).replaceAll("");
        String formattedProgress = format(progress);
        String formattedThreshold = format(threshold);
        TaskUtil.runGlobal(plugin, () -> {
            for (String command : commands) {
                String resolved = command
                        .replace("%player%", safePlayer)
                        .replace("%check%", "ml")
                        .replace("%progress%", formattedProgress)
                        .replace("%threshold%", formattedThreshold)
                        .replace("%detail%", "ml=" + formattedProgress + "%")
                        .replace('\r', ' ')
                        .replace('\n', ' ')
                        .trim();
                if (!resolved.isEmpty()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);
                }
            }
        });
    }

    private ActiveSanctions sanctions(UUID playerUuid) {
        return activeSanctions.computeIfAbsent(playerUuid, ignored -> new ActiveSanctions());
    }

    private double sanitize(double value, double min, double max) {
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }

    private String format(double value) {
        if (Math.abs(value - Math.rint(value)) < 1.0E-9D) {
            return Integer.toString((int) Math.rint(value));
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static final class SessionState {
        private long lastSignalMillis;
        private final Set<Double> applied = new HashSet<>();

        private void resetIfExpired(long now, long windowMillis) {
            if (lastSignalMillis > 0L && windowMillis > 0L && now - lastSignalMillis > windowMillis) {
                applied.clear();
            }
            lastSignalMillis = now;
        }
    }

    private static final class ActiveSanctions {
        private double outgoingDamageMultiplier = 1.0D;
        private long outgoingDamageUntilMillis;
        private double incomingDamageMultiplier = 1.0D;
        private long incomingDamageUntilMillis;
        private double armorDamageMultiplier = 1.0D;
        private long armorDamageUntilMillis;
        private Location freezeAnchor;
        private long freezeUntilMillis;

        private synchronized void applyOutgoingDamage(double multiplier, long untilMillis) {
            cleanup(System.currentTimeMillis());
            outgoingDamageMultiplier = Math.min(outgoingDamageMultiplier, multiplier);
            outgoingDamageUntilMillis = Math.max(outgoingDamageUntilMillis, untilMillis);
        }

        private synchronized void applyIncomingDamage(double multiplier, long untilMillis) {
            cleanup(System.currentTimeMillis());
            incomingDamageMultiplier = Math.max(incomingDamageMultiplier, multiplier);
            incomingDamageUntilMillis = Math.max(incomingDamageUntilMillis, untilMillis);
        }

        private synchronized void applyArmorDamage(double multiplier, long untilMillis) {
            cleanup(System.currentTimeMillis());
            armorDamageMultiplier = Math.max(armorDamageMultiplier, multiplier);
            armorDamageUntilMillis = Math.max(armorDamageUntilMillis, untilMillis);
        }

        private synchronized void freeze(Location anchor, long untilMillis) {
            cleanup(System.currentTimeMillis());
            freezeAnchor = anchor == null ? null : anchor.clone();
            freezeUntilMillis = Math.max(freezeUntilMillis, untilMillis);
        }

        private synchronized double outgoingDamageMultiplier(long now) {
            cleanup(now);
            return outgoingDamageMultiplier;
        }

        private synchronized double incomingDamageMultiplier(long now) {
            cleanup(now);
            return incomingDamageMultiplier;
        }

        private synchronized double armorDamageMultiplier(long now) {
            cleanup(now);
            return armorDamageMultiplier;
        }

        private synchronized Location freezeAnchor(long now) {
            cleanup(now);
            return freezeAnchor == null ? null : freezeAnchor.clone();
        }

        private synchronized boolean hasActiveEffects(long now) {
            cleanup(now);
            return outgoingDamageUntilMillis > now
                    || incomingDamageUntilMillis > now
                    || armorDamageUntilMillis > now
                    || freezeUntilMillis > now;
        }

        private void cleanup(long now) {
            if (outgoingDamageUntilMillis <= now) {
                outgoingDamageMultiplier = 1.0D;
                outgoingDamageUntilMillis = 0L;
            }
            if (incomingDamageUntilMillis <= now) {
                incomingDamageMultiplier = 1.0D;
                incomingDamageUntilMillis = 0L;
            }
            if (armorDamageUntilMillis <= now) {
                armorDamageMultiplier = 1.0D;
                armorDamageUntilMillis = 0L;
            }
            if (freezeUntilMillis <= now) {
                freezeAnchor = null;
                freezeUntilMillis = 0L;
            }
        }
    }
}
