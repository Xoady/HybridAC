package com.hybridac.command.subcommands;

import com.hybridac.command.HybridACCommand.CommandContext;
import com.hybridac.command.HybridACCommand.Subcommand;
import com.hybridac.player.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SuspiciousSubcommand implements Subcommand {

    @Override
    public String name() {
        return "suspicious";
    }

    @Override
    public String permission() {
        return "hybridac.suspicious";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args, CommandContext context) {
        if (args.length < 2) {
            context.messageService().send(sender, "commands.suspicious.usage");
            return true;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "list" -> handleList(sender, context);
            case "top" -> handleTop(sender, context);
            case "flagged" -> handleFlagged(sender, context);
            default -> context.messageService().send(sender, "commands.suspicious.usage");
        }
        return true;
    }

    private void handleList(CommandSender sender, CommandContext context) {
        if (!sender.hasPermission("hybridac.suspicious.list") && !sender.hasPermission("hybridac.admin")) {
            context.messageService().send(sender, "commands.common.no-permission");
            return;
        }
        List<SuspectEntry> list = collectOnline(context).stream()
                .filter(entry -> entry.confidence >= 5 || entry.hits > 0)
                .toList();
        if (list.isEmpty()) {
            context.messageService().send(sender, "commands.suspicious.list-empty");
            return;
        }
        context.messageService().send(sender, "commands.suspicious.list-header");
        for (SuspectEntry entry : list) {
            context.messageService().send(sender, "commands.suspicious.list-item", Map.of(
                    "player", entry.name,
                    "confidence", String.valueOf(entry.confidence),
                    "hits", String.valueOf(entry.hits),
                    "cps", String.valueOf(entry.cps)
            ));
        }
    }

    private void handleTop(CommandSender sender, CommandContext context) {
        if (!sender.hasPermission("hybridac.suspicious.top") && !sender.hasPermission("hybridac.admin")) {
            context.messageService().send(sender, "commands.common.no-permission");
            return;
        }
        List<SuspectEntry> list = new ArrayList<>(collectOnline(context).stream()
                .filter(entry -> entry.confidence > 1 || entry.flags > 0)
                .toList());
        list.sort((a, b) -> {
            int cmp = Integer.compare(b.confidence, a.confidence);
            return cmp != 0 ? cmp : Integer.compare(b.flags, a.flags);
        });
        if (list.isEmpty()) {
            context.messageService().send(sender, "commands.suspicious.top-empty");
            return;
        }
        context.messageService().send(sender, "commands.suspicious.top-header");
        int rank = 1;
        for (SuspectEntry entry : list) {
            if (rank > 10) {
                break;
            }
            context.messageService().send(sender, "commands.suspicious.top-item", Map.of(
                    "rank", String.valueOf(rank++),
                    "player", entry.name,
                    "confidence", String.valueOf(entry.confidence),
                    "flags", String.valueOf(entry.flags),
                    "cps", String.valueOf(entry.cps)
            ));
        }
    }

    private void handleFlagged(CommandSender sender, CommandContext context) {
        if (!sender.hasPermission("hybridac.suspicious.flagged") && !sender.hasPermission("hybridac.admin")) {
            context.messageService().send(sender, "commands.common.no-permission");
            return;
        }
        List<SuspectEntry> list = collectOnline(context).stream()
                .filter(entry -> entry.flags > 0 || entry.confidence >= 20)
                .toList();
        if (list.isEmpty()) {
            context.messageService().send(sender, "commands.suspicious.flagged-empty");
            return;
        }
        context.messageService().send(sender, "commands.suspicious.flagged-header");
        for (SuspectEntry entry : list) {
            context.messageService().send(sender, "commands.suspicious.flagged-item", Map.of(
                    "player", entry.name,
                    "signals", String.valueOf(entry.flags),
                    "last_check", entry.modelVersion,
                    "confidence", String.valueOf(entry.confidence)
            ));
        }
    }

    private List<SuspectEntry> collectOnline(CommandContext context) {
        List<SuspectEntry> result = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerData data = context.playerDataService().get(player.getUniqueId());
            if (data == null) {
                continue;
            }
            double conf = data.suspicionState().displayProbability();
            result.add(new SuspectEntry(
                    player.getName(),
                    (int) Math.round(conf * 100.0D),
                    data.combatSession().hitCount(),
                    data.suspicionState().evidenceCount(),
                    (int) Math.round(data.combatSession().cpsContext()),
                    data.suspicionState().lastModelVersion()
            ));
        }
        return result;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args, CommandContext context) {
        if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("list", "top", "flagged").stream()
                    .filter(option -> option.startsWith(prefix))
                    .toList();
        }
        return List.of();
    }

    private record SuspectEntry(String name, int confidence, int hits, int flags, int cps, String modelVersion) {
    }
}
