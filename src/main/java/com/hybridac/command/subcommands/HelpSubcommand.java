package com.hybridac.command.subcommands;

import com.hybridac.command.HybridACCommand.CommandContext;
import com.hybridac.command.HybridACCommand.Subcommand;
import org.bukkit.command.CommandSender;

import java.util.Map;

public final class HelpSubcommand implements Subcommand {

    @Override
    public String name() {
        return "help";
    }

    @Override
    public String permission() {
        return "";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args, CommandContext context) {
        context.messageService().sendList(sender, "commands.help.lines", Map.of());
        return true;
    }
}
