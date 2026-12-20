package com.hybridac.player;

import com.hybridac.model.Models.HitSample;
import com.hybridac.violation.PlayerSuspicionState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PlayerData {

    private static final long PENDING_IDLE_EXPIRY_MILLIS = 60_000L;

    private final UUID playerUuid;
    private final CombatSession combatSession = new CombatSession();
    private final PlayerSuspicionState suspicionState;
    private final List<HitSample> pendingHits = new ArrayList<>();
    private long lastHitQueuedAt;
    private boolean flushScheduled;
    private long flushGeneration;

    public PlayerData(UUID playerUuid, PlayerSuspicionState suspicionState) {
        this.playerUuid = playerUuid;
        this.suspicionState = suspicionState;
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public CombatSession combatSession() {
        return combatSession;
    }

    public PlayerSuspicionState suspicionState() {
        return suspicionState;
    }

    public synchronized long enqueueHit(HitSample sample, int maxWindowSize) {
        long now = sample.timestamp();
        if (!pendingHits.isEmpty() && now - lastHitQueuedAt > PENDING_IDLE_EXPIRY_MILLIS) {
            pendingHits.clear();
        }
        lastHitQueuedAt = now;
        pendingHits.add(sample);

        if (pendingHits.size() >= Math.max(1, maxWindowSize)) {
            flushGeneration++;
            flushScheduled = false;
            return -flushGeneration;
        }
        if (!flushScheduled) {
            flushScheduled = true;
            flushGeneration++;
            return flushGeneration;
        }
        return 0L;
    }

    public synchronized List<HitSample> drainIfReady(long expectedGeneration, int minHits, boolean force) {
        if (!force && expectedGeneration != flushGeneration) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        if (!pendingHits.isEmpty() && now - lastHitQueuedAt > PENDING_IDLE_EXPIRY_MILLIS) {
            pendingHits.clear();
            flushScheduled = false;
            return List.of();
        }
        if (!force && pendingHits.size() < minHits) {
            flushScheduled = false;
            return List.of();
        }
        flushScheduled = false;
        if (pendingHits.isEmpty()) {
            return List.of();
        }
        List<HitSample> batch = new ArrayList<>(pendingHits);
        pendingHits.clear();
        return batch;
    }

    public synchronized void clearPendingHits() {
        flushGeneration++;
        flushScheduled = false;
        pendingHits.clear();
        lastHitQueuedAt = 0L;
    }
}
