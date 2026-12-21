package com.hybridac.ml;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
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

    public record DatasetUploadResponse(@JsonProperty("accepted") boolean accepted) {
        @JsonCreator
        public DatasetUploadResponse {
        }
    }

    public record InferenceRequest(String playerUuid, int windowSize, List<HitSample> hits, String model) {
    }

    public record InferenceResponse(
            @JsonProperty("probability_cheat") double probabilityCheat,
            @JsonProperty("label") String label,
            @JsonProperty("model_version") String modelVersion,
            @JsonProperty("feature_version") String featureVersion
    ) {
        @JsonCreator
        public InferenceResponse {
        }
    }
}
