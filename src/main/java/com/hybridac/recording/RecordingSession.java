package com.hybridac.recording;

import com.hybridac.model.Models.HitSample;
import com.hybridac.model.Models.RecordingLabel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class RecordingSession {

    private final UUID sessionId = UUID.randomUUID();
    private final UUID playerUuid;
    private final String playerName;
    private final RecordingLabel label;
    private final String world;
    private final String serverName;
    private final UUID initiatedByUuid;
    private final String initiatedByName;
    private final String comment;
    private final long startedAt = System.currentTimeMillis();
    private final List<HitSample> hits = new ArrayList<>();
    private volatile long endedAt;

    public RecordingSession(
            UUID playerUuid,
            String playerName,
            RecordingLabel label,
            String world,
            String serverName,
            UUID initiatedByUuid,
            String initiatedByName,
            String comment
    ) {
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.label = label;
        this.world = world;
        this.serverName = serverName != null && !serverName.isBlank() ? serverName : "Minecraft Server";
        this.initiatedByUuid = initiatedByUuid;
        this.initiatedByName = initiatedByName;
        this.comment = comment != null && !comment.isBlank() ? comment : "Manual recording";
    }

    public synchronized void append(HitSample hitSample) {
        hits.add(hitSample);
    }

    public synchronized List<HitSample> hits() {
        return List.copyOf(hits);
    }

    public UUID sessionId() {
        return sessionId;
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public String playerName() {
        return playerName;
    }

    public RecordingLabel label() {
        return label;
    }

    public String world() {
        return world;
    }

    public String serverName() {
        return serverName;
    }

    public long startedAt() {
        return startedAt;
    }

    public UUID initiatedByUuid() {
        return initiatedByUuid;
    }

    public String initiatedByName() {
        return initiatedByName;
    }

    public long endedAt() {
        return endedAt;
    }

    public void close() {
        this.endedAt = System.currentTimeMillis();
    }

    public synchronized int hitCount() {
        return hits.size();
    }

    public String comment() {
        return comment;
    }
}
