package com.hybridac.ml;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hybridac.config.PluginConfig;
import com.hybridac.ml.MlDto.DatasetUploadRequest;
import com.hybridac.ml.MlDto.DatasetUploadResponse;
import com.hybridac.ml.MlDto.InferenceRequest;
import com.hybridac.ml.MlDto.InferenceResponse;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class MlClient {

    private static final int CONNECT_TIMEOUT_MILLIS = 2_000;
    private static final int READ_TIMEOUT_MILLIS = 3_000;
    private static final int MAX_ATTEMPTS = 3;
    private static final long BASE_BACKOFF_MILLIS = 250L;

    public record HttpResult<R>(int statusCode, R body) {
    }

    private final ObjectMapper objectMapper;
    private final ExecutorService httpExecutor;
    private final ScheduledExecutorService retryScheduler;
    private final HttpClient httpClient;
    private volatile PluginConfig.Ml settings;

    public MlClient(PluginConfig.Ml settings, ExecutorService httpExecutor) {
        this.objectMapper = createObjectMapper();
        this.httpExecutor = httpExecutor;
        this.retryScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "HybridAC-Retry");
            thread.setDaemon(true);
            return thread;
        });
        this.settings = settings;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(CONNECT_TIMEOUT_MILLIS))
                .executor(httpExecutor)
                .build();
    }

    public void reconfigure(PluginConfig.Ml settings) {
        this.settings = settings;
    }

    public HttpClient httpClient() {
        return httpClient;
    }

    public ObjectMapper objectMapper() {
        return objectMapper;
    }

    public CompletableFuture<HttpResult<DatasetUploadResponse>> uploadDataset(DatasetUploadRequest request) {
        return postJson("/dataset/upload", request, MlClient::parseDatasetUploadResponse, false);
    }

    public CompletableFuture<HttpResult<InferenceResponse>> infer(InferenceRequest request) {
        return postJson("/infer", request, MlClient::parseInferenceResponse, true);
    }

    public void shutdown() {
        retryScheduler.shutdownNow();
    }

    public static ObjectMapper createObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    static InferenceResponse parseInferenceResponse(JsonNode node) {
        double probability = node.hasNonNull("probability_cheat")
                ? node.path("probability_cheat").asDouble(0.0D)
                : node.path("probabilityCheat").asDouble(0.0D);
        String label = readText(node, "label", "");
        String modelVersion = readText(node, "model_version", readText(node, "modelVersion", ""));
        String featureVersion = readText(node, "feature_version", readText(node, "featureVersion", ""));
        return new InferenceResponse(probability, label, modelVersion, featureVersion);
    }

    static DatasetUploadResponse parseDatasetUploadResponse(JsonNode node) {
        return new DatasetUploadResponse(node.path("accepted").asBoolean(false));
    }

    private static String readText(JsonNode node, String field, String fallback) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? fallback : value.asText(fallback);
    }

    private <T, R> CompletableFuture<HttpResult<R>> postJson(
            String path,
            T payload,
            Function<JsonNode, R> parser,
            boolean retryOnIoError
    ) {
        PluginConfig.Ml current = this.settings;
        String baseUrl = stripTrailingSlash(current.baseUrl());
        String normalizedPath = path.startsWith("/") ? path : "/" + path;
        URI uri = URI.create(baseUrl + normalizedPath);

        String jsonBody;
        try {
            jsonBody = objectMapper.writeValueAsString(payload);
        } catch (IOException exception) {
            return CompletableFuture.failedFuture(new IllegalStateException("Failed to serialize payload for " + normalizedPath, exception));
        }

        CompletableFuture<HttpResult<R>> promise = new CompletableFuture<>();
        attemptPost(uri, normalizedPath, jsonBody, current.apiKey(), parser, retryOnIoError, 1, promise);
        return promise;
    }

    private <R> void attemptPost(
            URI uri,
            String normalizedPath,
            String jsonBody,
            String bearer,
            Function<JsonNode, R> parser,
            boolean retryOnIoError,
            int attempt,
            CompletableFuture<HttpResult<R>> promise
    ) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofMillis(READ_TIMEOUT_MILLIS))
                .header("Content-Type", "application/json");
        if (bearer != null && !bearer.isBlank()) {
            builder.header("Authorization", "Bearer " + bearer);
        }

        httpClient.sendAsync(builder.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).build(), HttpResponse.BodyHandlers.ofString())
                .whenComplete((response, throwable) -> {
                    if (throwable != null) {
                        Throwable cause = unwrap(throwable);
                        boolean canRetry = attempt < MAX_ATTEMPTS && (cause instanceof ConnectException || (retryOnIoError && cause instanceof IOException));
                        if (canRetry && !retryScheduler.isShutdown()) {
                            scheduleRetry(uri, normalizedPath, jsonBody, bearer, parser, retryOnIoError, attempt, promise);
                        } else {
                            promise.completeExceptionally(new IllegalStateException("ML request failed for " + normalizedPath, cause));
                        }
                        return;
                    }

                    int status = response.statusCode();
                    if (status >= 200 && status < 300) {
                        try {
                            String body = response.body();
                            R mapped = body == null || body.isBlank() ? null : parser.apply(objectMapper.readTree(body));
                            promise.complete(new HttpResult<>(status, mapped));
                        } catch (IOException exception) {
                            promise.completeExceptionally(new IllegalStateException("ML invalid JSON for " + normalizedPath, exception));
                        }
                        return;
                    }

                    if (isRetryableStatus(status) && attempt < MAX_ATTEMPTS && !retryScheduler.isShutdown()) {
                        scheduleRetry(uri, normalizedPath, jsonBody, bearer, parser, retryOnIoError, attempt, promise);
                    } else {
                        promise.completeExceptionally(new IllegalStateException("ML HTTP " + status + " for " + normalizedPath + ": " + summarizeBody(response.body())));
                    }
                });
    }

    private <R> void scheduleRetry(
            URI uri,
            String normalizedPath,
            String jsonBody,
            String bearer,
            Function<JsonNode, R> parser,
            boolean retryOnIoError,
            int attempt,
            CompletableFuture<HttpResult<R>> promise
    ) {
        long delayMillis = BASE_BACKOFF_MILLIS * attempt;
        retryScheduler.schedule(
                () -> {
                    if (httpExecutor.isShutdown()) {
                        promise.completeExceptionally(new IllegalStateException("ML executor shut down for " + normalizedPath));
                        return;
                    }
                    try {
                        httpExecutor.submit(() -> attemptPost(uri, normalizedPath, jsonBody, bearer, parser, retryOnIoError, attempt + 1, promise));
                    } catch (RuntimeException exception) {
                        promise.completeExceptionally(exception);
                    }
                },
                delayMillis,
                TimeUnit.MILLISECONDS
        );
    }

    private boolean isRetryableStatus(int status) {
        return status == 429 || status == 502 || status == 503 || status == 504;
    }

    private Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private String stripTrailingSlash(String url) {
        String result = url == null ? "" : url.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private String summarizeBody(String body) {
        if (body == null || body.isBlank()) {
            return "<empty>";
        }
        String normalized = body.replace('\n', ' ').replace('\r', ' ').trim();
        return normalized.length() <= 320 ? normalized : normalized.substring(0, 320) + "...";
    }
}
