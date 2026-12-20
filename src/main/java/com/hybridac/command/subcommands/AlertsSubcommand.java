package com.hybridac.command.subcommands;

import com.hybridac.command.HybridACCommand.CommandContext;
import com.hybridac.command.HybridACCommand.Subcommand;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

public final class AlertsSubcommand implements Subcommand {

    @Override
    public String name() {
        return "alerts";
    }

    @Override
    public String permission() {
        return "hybridac.alerts";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args, CommandContext context) {
        if (!(sender instanceof Player player)) {
            context.messageService().send(sender, "commands.common.player-only");
            return true;
        }
        boolean enabled = context.alertService().toggle(player);
        int threshold = (int) Math.round(context.config().detection().alertThreshold() * 100.0D);
        Map<String, String> placeholders = Map.of("threshold", threshold + "%");
        context.messageService().send(sender, enabled ? "commands.alerts.enabled" : "commands.alerts.disabled", placeholders);
        return true;
    }
}
