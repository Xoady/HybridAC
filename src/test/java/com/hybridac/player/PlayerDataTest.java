package com.hybridac.player;

import com.hybridac.model.Models.HitSample;
import com.hybridac.model.Models.HitboxPart;
import com.hybridac.model.Models.VectorSnapshot;
import com.hybridac.violation.PlayerSuspicionState;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerDataTest {

    @Test
    void flushesImmediatelyWhenWindowSizeReached() {
        PlayerData data = new PlayerData(UUID.randomUUID(), new PlayerSuspicionState());
        long now = System.currentTimeMillis();
        assertTrue(data.enqueueHit(sampleHit(now), 2) > 0L);
        assertTrue(data.enqueueHit(sampleHit(now + 100L), 2) < 0L);
        assertEquals(2, data.drainIfReady(0L, 1, true).size());
    }

    @Test
    void retainsPendingHitsUntilMinWindowReached() {
        PlayerData data = new PlayerData(UUID.randomUUID(), new PlayerSuspicionState());
        long now = System.currentTimeMillis();
        long token = data.enqueueHit(sampleHit(now), 10);
        assertTrue(data.drainIfReady(token, 3, false).isEmpty());
        long secondToken = data.enqueueHit(sampleHit(now + 100L), 10);
        data.enqueueHit(sampleHit(now + 200L), 10);
        assertEquals(3, data.drainIfReady(secondToken, 3, false).size());
    }

    @Test
    void ignoresStaleGenerationDrainAfterClear() {
        PlayerData data = new PlayerData(UUID.randomUUID(), new PlayerSuspicionState());
        long now = System.currentTimeMillis();
        long token = data.enqueueHit(sampleHit(now), 10);
        data.clearPendingHits();
        data.enqueueHit(sampleHit(now + 50L), 10);
        assertTrue(data.drainIfReady(token, 1, false).isEmpty());
    }

    @Test
    void dropsIdleHitsAfterExpiryWindow() {
        PlayerData data = new PlayerData(UUID.randomUUID(), new PlayerSuspicionState());
        long old = System.currentTimeMillis() - 61_000L;
        long token = data.enqueueHit(sampleHit(old), 10);
        assertTrue(data.drainIfReady(token, 1, false).isEmpty());
    }

    private HitSample sampleHit(long timestamp) {
        return new HitSample(
                UUID.randomUUID(), UUID.randomUUID(), "PLAYER", "world",
                timestamp, 40, 6.0D, 0.0D, 0.0D,
                1.0D, 0.5D, 0.5D, 0.2D, 0.1D, 0.05D, 2.5D,
                new VectorSnapshot(0.0D, 0.0D, 1.0D),
                new VectorSnapshot(0.0D, 0.0D, 1.0D),
                0.02D, HitboxPart.CHEST, true, true,
                new VectorSnapshot(0.0D, 0.0D, 0.0D),
                0.0D, 0.2D, false, false, 0, 0.9D, true, 0.99D
        );
    }
}
