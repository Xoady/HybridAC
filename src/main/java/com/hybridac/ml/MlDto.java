package com.hybridac.ml;

import com.hybridac.model.Models.HitSample;

import java.util.List;

public final class MlDto {

    private MlDto() {
    }

    public record DatasetUploadRequest(
            String sessionId,
            String playerUuid,
            String playerName,
            String label,
            String world,
            long createdAt,
            List<HitSample> hits,
            String model,
            String comment,
            String serverName
    ) {
    }

    public record DatasetUploadResponse(boolean accepted) {
    }

    public record InferenceRequest(String playerUuid, int windowSize, List<HitSample> hits, String model) {
    }

    public record InferenceResponse(
            double probabilityCheat,
            String label,
            String modelVersion,
            String featureVersion
    ) {
    }
}
