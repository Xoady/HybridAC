package com.hybridac.command.subcommands;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hybridac.ACPlugin;
import com.hybridac.command.HybridACCommand.CommandContext;
import com.hybridac.command.HybridACCommand.Subcommand;
import com.hybridac.config.PluginConfig;
import com.hybridac.storage.CredentialsStorage;
import com.hybridac.storage.CredentialsStorage.CredentialsRecord;
import com.hybridac.util.TaskUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public final class AuthSubcommand implements Subcommand {

    @Override
    public String name() {
        return "auth";
    }

    @Override
    public String permission() {
        return "hybridac.admin";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args, CommandContext context) {
        if (args.length < 2) {
            context.messageService().send(sender, "commands.auth.usage");
            return true;
        }

        String authCode = args[1].trim();
        context.messageService().send(sender, "commands.auth.connecting");

        TaskUtil.runAsync(context.plugin(), () -> {
            try {
                ObjectMapper mapper = context.mlClient().objectMapper();
                HttpClient httpClient = context.mlClient().httpClient();
                String baseUrl = ACPlugin.extractGatewayBase(context.config().ml().baseUrl());

                String hostname = Bukkit.getIp();
                if (hostname == null || hostname.isBlank()) {
                    hostname = "127.0.0.1";
                }

                String jsonBody = mapper.writeValueAsString(Map.of(
                        "code", authCode,
                        "port", Bukkit.getPort(),
                        "hostname", hostname
                ));

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/server/auth"))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    JsonNode root = mapper.readTree(response.body());
                    if (root.path("success").asBoolean(false)) {
                        String apiKey = root.path("api_key").asText("");
                        String mlBearer = root.path("ml_bearer").asText("");
                        String serverName = root.path("server_name").asText("Minecraft Server");
                        String plan = root.path("plan_name").asText("Free");
                        String model = root.path("model").asText(PluginConfig.DEFAULT_MODEL);
                        String rawEndpoint = root.path("ml_endpoint").asText("");
                        String mlEndpoint = rawEndpoint.isBlank()
                                ? baseUrl + "/api/v1/ml"
                                : ACPlugin.normalizeMlEndpoint(rawEndpoint);

                        CredentialsStorage storage = context.plugin().credentialsStorage();
                        if (storage != null) {
                            storage.save(new CredentialsRecord(
                                    apiKey,
                                    mlBearer,
                                    serverName,
                                    plan,
                                    model,
                                    mlEndpoint,
                                    System.currentTimeMillis()
                            ));
                        }

                        TaskUtil.runGlobal(context.plugin(), () -> {
                            context.plugin().applyPairedCredentials();
                            TaskUtil.runForSender(context.plugin(), sender, () ->
                                    context.messageService().sendList(sender, "commands.auth.success-lines", Map.of(
                                            "server", serverName,
                                            "plan", plan,
                                            "model", model
                                    ))
                            );
                        });
                        return;
                    }
                }

                String errorMsg = "HTTP " + response.statusCode();
                if (response.body() != null && !response.body().isBlank()) {
                    try {
                        JsonNode errNode = mapper.readTree(response.body());
                        if (errNode.hasNonNull("message")) {
                            errorMsg = errNode.get("message").asText();
                        }
                    } catch (Exception ignored) {
                    }
                }

                String finalErr = errorMsg;
                TaskUtil.runForSender(context.plugin(), sender, () ->
                        context.messageService().send(sender, "commands.auth.failed", Map.of("error", finalErr))
                );
            } catch (Exception exception) {
                String message = exception.getMessage() != null ? exception.getMessage() : exception.getClass().getSimpleName();
                TaskUtil.runForSender(context.plugin(), sender, () ->
                        context.messageService().send(sender, "commands.auth.connection-error", Map.of("error", message))
                );
            }
        });

        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args, CommandContext context) {
        return args.length == 2 ? List.of("<auth_code>") : List.of();
    }
}
