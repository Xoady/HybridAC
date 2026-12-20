package com.hybridac.menu;

import com.hybridac.config.PluginConfig;
import com.hybridac.player.PlayerData;
import com.hybridac.player.PlayerDataService;
import com.hybridac.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SuspectedMenu implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, UUID> slotToPlayerUuid = new HashMap<>();

    public SuspectedMenu(PluginConfig.Menu settings) {
        this.inventory = Bukkit.createInventory(this, settings.size(), ColorUtil.colorize(settings.title()));
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public UUID playerUuid(int slot) {
        return slotToPlayerUuid.get(slot);
    }

    public void populate(PlayerDataService playerDataService, PluginConfig.Menu settings) {
        inventory.clear();
        slotToPlayerUuid.clear();

        Material borderMat = Material.matchMaterial(settings.borderMaterial());
        if (borderMat == null) {
            borderMat = Material.BLACK_STAINED_GLASS_PANE;
        }
        ItemStack border = new ItemStack(borderMat);
        ItemMeta borderMeta = border.getItemMeta();
        if (borderMeta != null) {
            borderMeta.setDisplayName(ColorUtil.colorize(settings.borderName()));
            border.setItemMeta(borderMeta);
        }

        Set<Integer> borderSlots = new HashSet<>(settings.borderSlots());
        for (int slot : borderSlots) {
            if (slot >= 0 && slot < inventory.getSize()) {
                inventory.setItem(slot, border);
            }
        }

        List<Suspect> suspects = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerData data = playerDataService.get(player.getUniqueId());
            if (data == null) {
                continue;
            }
            double probability = data.suspicionState().displayProbability();
            if (probability >= settings.minProbability()) {
                suspects.add(new Suspect(player, probability));
            }
        }
        suspects.sort(Comparator.comparingDouble(Suspect::probability).reversed());

        int suspectIndex = 0;
        for (int slot = 0; slot < inventory.getSize() && suspectIndex < suspects.size(); slot++) {
            if (borderSlots.contains(slot)) {
                continue;
            }
            Suspect suspect = suspects.get(suspectIndex++);
            inventory.setItem(slot, createHead(suspect, settings));
            slotToPlayerUuid.put(slot, suspect.player().getUniqueId());
        }
    }

    private ItemStack createHead(Suspect suspect, PluginConfig.Menu settings) {
        Material mat = Material.matchMaterial(settings.headMaterial());
        if (mat == null) {
            mat = Material.PLAYER_HEAD;
        }
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (meta instanceof SkullMeta skullMeta) {
                applyProfile(skullMeta, suspect.player());
            }
            int pct = (int) Math.round(suspect.probability() * 100.0D);
            Map<String, String> placeholders = Map.of(
                    "player", suspect.player().getName(),
                    "probability", String.valueOf(pct),
                    "confidence", String.valueOf(pct)
            );
            meta.setDisplayName(ColorUtil.colorize(settings.headName(), placeholders));
            List<String> coloredLore = new ArrayList<>();
            for (String line : settings.headLore()) {
                coloredLore.add(ColorUtil.colorize(line, placeholders));
            }
            meta.setLore(coloredLore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private void applyProfile(SkullMeta skullMeta, Player player) {
        try {
            skullMeta.setPlayerProfile(player.getPlayerProfile());
        } catch (NoSuchMethodError ignored) {
            skullMeta.setOwningPlayer(player);
        }
    }

    private record Suspect(Player player, double probability) {
    }
}
