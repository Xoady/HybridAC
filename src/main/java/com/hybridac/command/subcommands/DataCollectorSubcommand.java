package com.hybridac.command.subcommands;

import com.hybridac.command.HybridACCommand.CommandContext;
import com.hybridac.command.HybridACCommand.Subcommand;
import com.hybridac.model.Models.RecordingLabel;
import com.hybridac.player.PlayerData;
import com.hybridac.recording.RecordingSession;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class DataCollectorSubcommand implements Subcommand {

    @Override
    public String name() {
        return "datacollector";
    }

    @Override
    public String permission() {
        return "hybridac.datacollector";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args, CommandContext context) {
        if (args.length < 2) {
            context.messageService().send(sender, "commands.datacollector.usage");
            return true;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "record" -> handleRecord(sender, args, context);
            case "stop" -> handleStop(sender, args, context);
            case "status" -> handleStatus(sender, args, context);
            default -> context.messageService().send(sender, "commands.datacollector.usage");
        }
        return true;
    }

    private void handleRecord(CommandSender sender, String[] args, CommandContext context) {
        if (args.length < 4) {
            context.messageService().send(sender, "commands.datacollector.record-usage");
            return;
        }
        Player player = Bukkit.getPlayerExact(args[2]);
        if (player == null) {
            context.messageService().send(sender, "commands.common.player-not-found");
            return;
        }
        String labelArg = args[3].toLowerCase(Locale.ROOT);
        if (!labelArg.equals("legit") && !labelArg.equals("cheater") && !labelArg.equals("cheat")) {
            context.messageService().send(sender, "commands.datacollector.invalid-label");
            return;
        }
        if (args.length < 5) {
            context.messageService().send(sender, "commands.datacollector.comment-required");
            return;
        }

        String comment = String.join(" ", Arrays.copyOfRange(args, 4, args.length)).trim();
        RecordingLabel label = RecordingLabel.fromArgument(labelArg);
        if (!context.recordingService().start(player, label, sender, comment)) {
            context.messageService().send(sender, "commands.datacollector.already-recording", Map.of("player", player.getName()));
            return;
        }

        PlayerData playerData = context.playerDataService().getOrCreate(player);
        playerData.combatSession().reset();
        playerData.suspicionState().reset();
        playerData.clearPendingHits();

        context.messageService().sendList(sender, "commands.datacollector.started-lines", Map.of(
                "player", player.getName(),
                "label", label == RecordingLabel.LEGIT ? "LEGIT" : "CHEATER",
                "comment", comment
        ));
    }

    private void handleStop(CommandSender sender, String[] args, CommandContext context) {
        if (args.length < 3) {
            context.messageService().send(sender, "commands.datacollector.stop-usage");
            return;
        }
        Player player = Bukkit.getPlayerExact(args[2]);
        if (player == null) {
            context.messageService().send(sender, "commands.common.player-not-found");
            return;
        }
        Optional<RecordingSession> stopped = context.recordingService().stop(player.getUniqueId());
        if (stopped.isEmpty()) {
            context.messageService().send(sender, "commands.datacollector.not-recording", Map.of("player", player.getName()));
            return;
        }
        RecordingSession session = stopped.get();
        context.messageService().sendList(sender, "commands.datacollector.stopped-lines", Map.of(
                "player", session.playerName(),
                "hits", String.valueOf(session.hitCount()),
                "label", session.label() == RecordingLabel.LEGIT ? "LEGIT" : "CHEATER",
                "comment", session.comment()
        ));
    }

    private void handleStatus(CommandSender sender, String[] args, CommandContext context) {
        if (args.length >= 3) {
            Player player = Bukkit.getPlayerExact(args[2]);
            if (player != null) {
                Optional<RecordingSession> sessionOpt = context.recordingService().getSession(player.getUniqueId());
                if (sessionOpt.isPresent()) {
                    RecordingSession session = sessionOpt.get();
                    context.messageService().sendList(sender, "commands.datacollector.status-lines", Map.of(
                            "player", session.playerName(),
                            "hits", String.valueOf(session.hitCount()),
                            "label", session.label().apiValue(),
                            "comment", session.comment()
                    ));
                    return;
                }
            }
        }
        context.messageService().send(sender, "commands.datacollector.status-usage");
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args, CommandContext context) {
        if (args.length == 2) {
            return List.of("record", "stop", "status");
        }
        if (args.length == 3) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        }
        if (args.length == 4 && args[1].equalsIgnoreCase("record")) {
            return List.of("legit", "cheater");
        }
        return List.of();
    }
}
