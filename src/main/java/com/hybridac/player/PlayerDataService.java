package com.hybridac.player;

import com.hybridac.violation.PlayerSuspicionState;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class PlayerDataService {

    private final ConcurrentMap<UUID, PlayerData> dataMap = new ConcurrentHashMap<>();

    public PlayerData getOrCreate(Player player) {
        return dataMap.computeIfAbsent(player.getUniqueId(), uuid -> new PlayerData(uuid, new PlayerSuspicionState()));
    }

    public PlayerData get(UUID playerUuid) {
        return dataMap.get(playerUuid);
    }

    public void remove(UUID playerUuid) {
        dataMap.remove(playerUuid);
    }
}
