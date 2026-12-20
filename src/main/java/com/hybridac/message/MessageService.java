package com.hybridac.message;

import com.hybridac.util.ColorUtil;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MessageService {

    private final JavaPlugin plugin;
    private final File messagesDir;
    private volatile FileConfiguration configuration;
    private volatile String currentLanguage = "ru";

    public MessageService(JavaPlugin plugin) {
        this.plugin = plugin;
        this.messagesDir = new File(plugin.getDataFolder(), "messages");
    }

    public synchronized void load(String language) {
        if (language != null && !language.isBlank()) {
            this.currentLanguage = language.toLowerCase(Locale.ROOT).trim();
        }
        if (!messagesDir.exists()) {
            messagesDir.mkdirs();
        }
        saveDefault("ru.yml");
        saveDefault("en.yml");

        File langFile = new File(messagesDir, currentLanguage + ".yml");
        if (!langFile.exists()) {
            langFile = new File(messagesDir, "ru.yml");
        }
        if (!langFile.exists()) {
            langFile = new File(messagesDir, "en.yml");
        }
        if (langFile.exists()) {
            this.configuration = YamlConfiguration.loadConfiguration(langFile);
            return;
        }
        InputStream stream = plugin.getResource("messages/ru.yml");
        this.configuration = stream != null
                ? YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8))
                : new YamlConfiguration();
    }

    public String raw(String path) {
        return current().getString(path, path);
    }

    public String format(String path) {
        return format(path, Map.of());
    }

    public String format(String path, Map<String, String> placeholders) {
        return ColorUtil.colorize(raw(path), placeholders);
    }

    public List<String> formatList(String path, Map<String, String> placeholders) {
        return current().getStringList(path).stream()
                .map(line -> ColorUtil.colorize(line, placeholders))
                .toList();
    }

    public void send(CommandSender sender, String path) {
        send(sender, path, Map.of());
    }

    public void send(CommandSender sender, String path, Map<String, String> placeholders) {
        sender.sendMessage(format(path, placeholders));
    }

    public void sendList(CommandSender sender, String path, Map<String, String> placeholders) {
        formatList(path, placeholders).forEach(sender::sendMessage);
    }

    public void sendActionBar(Player player, String path, Map<String, String> placeholders) {
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(format(path, placeholders)));
    }

    private void saveDefault(String fileName) {
        File target = new File(messagesDir, fileName);
        if (!target.exists()) {
            try {
                plugin.saveResource("messages/" + fileName, false);
            } catch (Throwable ignored) {
            }
        }
    }

    private FileConfiguration current() {
        FileConfiguration cfg = this.configuration;
        if (cfg == null) {
            load(currentLanguage);
            cfg = this.configuration;
        }
        return cfg;
    }
}
