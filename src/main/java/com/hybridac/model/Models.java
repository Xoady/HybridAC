package com.hybridac.model;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class Models {

    private Models() {
    }

    public enum HitboxPart {
        HEAD,
        CHEST,
        STOMACH,
        LEGS,
        UNKNOWN
    }

    public enum RecordingLabel {
        LEGIT("legit"),
        CHEAT("cheat");

        private final String apiValue;

        RecordingLabel(String apiValue) {
            this.apiValue = apiValue;
        }

        public String apiValue() {
            return apiValue;
        }

        public static RecordingLabel fromArgument(String argument) {
            if (argument == null) {
                throw new IllegalArgumentException("Label cannot be null");
            }
            return switch (argument.toLowerCase(Locale.ROOT).trim()) {
                case "legit" -> LEGIT;
                case "cheat", "cheats", "cheater" -> CHEAT;
                default -> throw new IllegalArgumentException("Unknown label: " + argument);
            };
        }
    }

    public record VectorSnapshot(double x, double y, double z) {
    }

    public record RotationFrame(
            long timestamp,
            double yaw,
            double pitch,
            double yawDelta,
            double pitchDelta,
            double angularAcceleration,
            double angularJerk
    ) {
    }

    public record HitSample(
            UUID attackerUuid,
            UUID targetUuid,
            String targetType,
            String world,
            long timestamp,
            int ping,
            double cpsContext,
            double yaw,
            double pitch,
            double yawDelta,
            double pitchDelta,
            double previousYawDelta,
            double previousPitchDelta,
            double angularAcceleration,
            double angularJerk,
            double distanceToTarget,
            VectorSnapshot lookVector,
            VectorSnapshot targetVector,
            double aimError,
            HitboxPart hitboxPart,
            boolean sprinting,
            boolean onGround,
            VectorSnapshot velocity,
            double strafeInput,
            double forwardInput,
            boolean jumping,
            boolean falling,
            int targetHurtTime,
            double attackCooldown,
            boolean lineOfSight,
            double raytraceAlignment
    ) {
    }

    public record MlVerdict(
            double probabilityCheat,
            String label,
            String modelVersion,
            String featureVersion,
            Instant inferredAt
    ) {
    }

    public record SuspicionSnapshot(
            double mlScore,
            double smoothedConfidence,
            int evidenceCount,
            List<String> reasons
    ) {
    }

    public record StatsSnapshot(
            long totalLegitHits,
            long totalCheatHits,
            long totalRecordings,
            long totalPunishments,
            long totalMlInferences,
            String lastModelVersion,
            String lastTrainingTime
    ) {
    }
}
