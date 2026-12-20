package com.hybridac.config;

import com.hybridac.util.MathUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

public record PluginConfig(
        String language,
        boolean enabled,
        double verboseThreshold,
        Set<String> allowedWorlds,
        Set<String> blockedWorlds,
        Alerts alerts,
        Detection detection,
        Ml ml,
        Storage storage,
        Punishment punishment,
        Menu menu
) {

    public static final String DEFAULT_MODEL = "lite";
    public static final String DEFAULT_BASE_URL = "https://hybridac.ru/api/v1/ml";

    public record Alerts(boolean silentMode, int yellowThreshold, int redThreshold) {
    }

    public record Detection(
            int windowSize,
            int minimumHitWindow,
            double alertThreshold,
            double punishThreshold,
            double hysteresis,
            double smoothingFactor
    ) {
    }

    public record Ml(boolean enabled, String baseUrl, String apiKey, String model) {
    }

    public record Storage(String sqlitePath, String datasetDirectory, String sessionDirectory) {
    }

    public record Punishment(
            boolean enabled,
            long resetSeconds,
            long cooldownSeconds,
            Map<Integer, List<String>> flags
    ) {
        public Punishment {
            Map<Integer, List<String>> copy = new TreeMap<>();
            if (flags != null) {
                for (Map.Entry<Integer, List<String>> entry : flags.entrySet()) {
                    if (entry.getKey() == null || entry.getKey() <= 0 || entry.getValue() == null) {
                        continue;
                    }
                    List<String> cleaned = entry.getValue().stream()
                            .filter(cmd -> cmd != null && !cmd.isBlank())
                            .map(String::trim)
                            .toList();
                    if (!cleaned.isEmpty()) {
                        copy.put(entry.getKey(), cleaned);
                    }
                }
            }
            flags = Collections.unmodifiableMap(copy);
        }
    }

    public record Menu(
            String title,
            int size,
            double minProbability,
            String headMaterial,
            String headName,
            List<String> headLore,
            String borderMaterial,
            String borderName,
            List<Integer> borderSlots
    ) {
    }

    public boolean isWorldAllowed(String worldName) {
        String normalized = worldName.toLowerCase(Locale.ROOT);
        if (blockedWorlds.contains(normalized)) {
            return false;
        }
        return allowedWorlds.isEmpty() || allowedWorlds.contains(normalized);
    }

    public PluginConfig withMl(Ml newMl) {
        return new PluginConfig(language, enabled, verboseThreshold, allowedWorlds, blockedWorlds, alerts, detection, newMl, storage, punishment, menu);
    }

    public static PluginConfig load(JavaPlugin plugin) {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        ConfigurationSection pluginSec = config.getConfigurationSection("plugin");
        ConfigurationSection alertSec = config.getConfigurationSection("alerts");
        ConfigurationSection bufferSec = config.getConfigurationSection("buffers");
        ConfigurationSection hybridSec = config.getConfigurationSection("hybrid");
        ConfigurationSection mlSec = config.getConfigurationSection("ml");
        ConfigurationSection storageSec = config.getConfigurationSection("storage");
        ConfigurationSection punishSec = config.getConfigurationSection("punishment");

        String language = config.getString("language", config.getString("plugin.language", "ru"));
        int windowSize = clampInt(bufferSec != null ? bufferSec.getInt("window-size", 40) : 40, 4, 200);
        int rawMinWindow = hybridSec != null ? hybridSec.getInt("minimum-hit-window", 20) : 20;
        int minHitWindow = clampInt(rawMinWindow, 1, windowSize);

        double verboseThreshold = clampUnit(pluginSec != null ? pluginSec.getDouble("verbose-threshold", 0.65D) : 0.65D, 0.65D);
        double alertThreshold = clampUnit(hybridSec != null ? hybridSec.getDouble("alert-threshold", 0.75D) : 0.75D, 0.75D);
        double punishThreshold = clampUnit(hybridSec != null ? hybridSec.getDouble("punish-threshold", 0.90D) : 0.90D, 0.90D);
        if (punishThreshold < alertThreshold) {
            punishThreshold = alertThreshold;
        }
        double hysteresis = clampUnit(hybridSec != null ? hybridSec.getDouble("hysteresis", 0.05D) : 0.05D, 0.05D);
        double smoothing = clampUnit(hybridSec != null ? hybridSec.getDouble("smoothing-factor", 0.35D) : 0.35D, 0.35D);

        int yellow = clampInt(alertSec != null ? alertSec.getInt("yellow-threshold", 40) : 40, 0, 100);
        int red = clampInt(alertSec != null ? alertSec.getInt("red-threshold", 70) : 70, yellow, 100);

        String model = mlSec != null ? mlSec.getString("model", DEFAULT_MODEL) : DEFAULT_MODEL;
        if (model == null || model.isBlank()) {
            model = DEFAULT_MODEL;
        }

        return new PluginConfig(
                language,
                pluginSec == null || pluginSec.getBoolean("enabled", true),
                verboseThreshold,
                lowerSet(config.getStringList("plugin.allowed-worlds")),
                lowerSet(config.getStringList("plugin.blocked-worlds")),
                new Alerts(alertSec != null && alertSec.getBoolean("silent-mode", false), yellow, red),
                new Detection(windowSize, minHitWindow, alertThreshold, punishThreshold, hysteresis, smoothing),
                new Ml(
                        mlSec == null || mlSec.getBoolean("enabled", true),
                        mlSec != null ? mlSec.getString("base-url", DEFAULT_BASE_URL) : DEFAULT_BASE_URL,
                        mlSec != null ? mlSec.getString("api-key", "") : "",
                        model.trim()
                ),
                new Storage(
                        storageSec != null ? storageSec.getString("sqlite-path", "plugins/HybridAC/hybridac.db") : "plugins/HybridAC/hybridac.db",
                        storageSec != null ? storageSec.getString("dataset-directory", "plugins/HybridAC/datasets") : "plugins/HybridAC/datasets",
                        storageSec != null ? storageSec.getString("session-directory", "plugins/HybridAC/sessions") : "plugins/HybridAC/sessions"
                ),
                parsePunishment(punishSec),
                parseMenu(config.getConfigurationSection("menu"))
        );
    }

    private static Punishment parsePunishment(ConfigurationSection punishSec) {
        if (punishSec == null) {
            return new Punishment(true, 60L, 5L, Map.of());
        }
        boolean enabled = punishSec.getBoolean("enabled", true);
        long resetSeconds = Math.max(0L, Math.min(86_400L, punishSec.getLong("reset-seconds", 60L)));
        long cooldownSeconds = Math.max(0L, Math.min(3_600L, punishSec.getLong("cooldown-seconds", 5L)));

        Map<Integer, List<String>> flags = new TreeMap<>();
        ConfigurationSection flagsSec = punishSec.getConfigurationSection("flags");
        if (flagsSec != null) {
            for (String key : flagsSec.getKeys(false)) {
                int flagNumber;
                try {
                    flagNumber = Integer.parseInt(key.trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
                if (flagNumber <= 0) {
                    continue;
                }
                List<String> commands = toStringList(flagsSec.get(key)).stream()
                        .filter(cmd -> cmd != null && !cmd.isBlank())
                        .map(String::trim)
                        .toList();
                if (!commands.isEmpty()) {
                    flags.put(flagNumber, commands);
                }
            }
        }
        return new Punishment(enabled, resetSeconds, cooldownSeconds, flags);
    }

    private static Menu parseMenu(ConfigurationSection menuSec) {
        List<String> defaultLore = List.of("&7Probability: &f%probability%%", "&eClick to teleport");
        List<Integer> defaultSlots = List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 45, 46, 47, 48, 49, 50, 51, 52, 53);
        if (menuSec == null) {
            return new Menu("&#FFFFFFSuspected Players", 54, 0.60D, "PLAYER_HEAD", "&f%player%", defaultLore, "BLACK_STAINED_GLASS_PANE", " ", defaultSlots);
        }
        ConfigurationSection headSec = menuSec.getConfigurationSection("items.player-head");
        ConfigurationSection borderSec = menuSec.getConfigurationSection("items.border-item");
        int size = menuSec.getInt("size", 54);
        if (size < 9 || size > 54 || size % 9 != 0) {
            size = 54;
        }
        return new Menu(
                menuSec.getString("title", "&#FFFFFFSuspected Players"),
                size,
                clampUnit(menuSec.getDouble("min-probability", 0.60D), 0.60D),
                headSec != null ? headSec.getString("material", "PLAYER_HEAD") : "PLAYER_HEAD",
                headSec != null ? headSec.getString("name", "&f%player%") : "&f%player%",
                headSec != null ? headSec.getStringList("lore") : defaultLore,
                borderSec != null ? borderSec.getString("material", "BLACK_STAINED_GLASS_PANE") : "BLACK_STAINED_GLASS_PANE",
                borderSec != null ? borderSec.getString("name", " ") : " ",
                borderSec != null ? borderSec.getIntegerList("slots") : defaultSlots
        );
    }

    private static Set<String> lowerSet(List<String> values) {
        return values.stream().map(v -> v.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampUnit(double value, double fallback) {
        return Double.isFinite(value) ? MathUtil.clamp(value, 0.0D, 1.0D) : fallback;
    }

    private static List<String> toStringList(Object value) {
        if (value instanceof List<?> entries) {
            return entries.stream().map(String::valueOf).toList();
        }
        return value == null ? List.of() : List.of(String.valueOf(value));
    }
}
