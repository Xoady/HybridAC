package com.hybridac.violation;

import com.hybridac.model.Models.MlVerdict;
import com.hybridac.model.Models.SuspicionSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public final class PlayerSuspicionState {

    private static final long SIGNAL_RETENTION_MILLIS = 30_000L;
    private static final long ML_FADE_MILLIS = 8_000L;
    private static final double FLAG_THRESHOLD = 0.60D;
    private static final int MAX_HISTORY_SIZE = 6;

    private final Deque<Instant> recentFlagTimestamps = new ArrayDeque<>();
    private final Deque<Double> mlHistory = new ArrayDeque<>();

    private double lastMlProbability;
    private String lastModelVersion = "unavailable";
    private double smoothedConfidence;
    private long lastActionMillis;
    private Instant lastMlVerdictAt = Instant.EPOCH;
    private boolean pendingSmoothingUpdate;

    public synchronized void recordMlVerdict(MlVerdict verdict) {
        this.lastMlProbability = verdict.probabilityCheat();
        this.lastModelVersion = verdict.modelVersion();
        this.lastMlVerdictAt = verdict.inferredAt();
        this.pendingSmoothingUpdate = true;
        if (verdict.probabilityCheat() >= FLAG_THRESHOLD) {
            recentFlagTimestamps.addLast(verdict.inferredAt());
            trimFlags();
        }
    }

    public synchronized double lastMlProbability() {
        if (lastMlProbability <= 0.0D || lastMlVerdictAt.equals(Instant.EPOCH)) {
            return 0.0D;
        }
        long ageMillis = Math.max(0L, Duration.between(lastMlVerdictAt, Instant.now()).toMillis());
        if (ageMillis >= ML_FADE_MILLIS) {
            return 0.0D;
        }
        return lastMlProbability * (1.0D - (ageMillis / (double) ML_FADE_MILLIS));
    }

    public synchronized double displayProbability() {
        return Math.max(smoothedConfidence, lastMlProbability());
    }

    public synchronized String lastModelVersion() {
        return lastModelVersion;
    }

    public synchronized double updateSmoothedConfidence(double candidate, double smoothingFactor) {
        if (pendingSmoothingUpdate) {
            double alpha = Math.max(0.0D, Math.min(1.0D, smoothingFactor));
            smoothedConfidence = (smoothedConfidence * (1.0D - alpha)) + (candidate * alpha);
            mlHistory.addLast(Math.max(candidate, smoothedConfidence));
            if (mlHistory.size() > MAX_HISTORY_SIZE) {
                mlHistory.removeFirst();
            }
            pendingSmoothingUpdate = false;
        }
        return smoothedConfidence;
    }

    public synchronized double smoothedConfidence() {
        return smoothedConfidence;
    }

    public synchronized int evidenceCount() {
        trimFlags();
        return recentFlagTimestamps.size();
    }

    public synchronized SuspicionSnapshot snapshot() {
        double active = lastMlProbability();
        List<String> reasons = active >= FLAG_THRESHOLD ? List.of("ml") : List.of();
        return new SuspicionSnapshot(active, smoothedConfidence, evidenceCount(), reasons);
    }

    public synchronized long lastActionMillis() {
        return lastActionMillis;
    }

    public synchronized void markAction(long now) {
        this.lastActionMillis = now;
    }

    public synchronized void reset() {
        recentFlagTimestamps.clear();
        mlHistory.clear();
        lastMlProbability = 0.0D;
        lastModelVersion = "unavailable";
        smoothedConfidence = 0.0D;
        lastActionMillis = 0L;
        lastMlVerdictAt = Instant.EPOCH;
        pendingSmoothingUpdate = false;
    }

    public synchronized List<Double> mlHistory() {
        return new ArrayList<>(mlHistory);
    }

    private void trimFlags() {
        Instant threshold = Instant.now().minusMillis(SIGNAL_RETENTION_MILLIS);
        while (!recentFlagTimestamps.isEmpty() && recentFlagTimestamps.peekFirst().isBefore(threshold)) {
            recentFlagTimestamps.removeFirst();
        }
    }
}
