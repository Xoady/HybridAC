package com.hybridac.command;

import com.hybridac.ACPlugin;
import com.hybridac.alert.AlertService;
import com.hybridac.command.subcommands.AlertsSubcommand;
import com.hybridac.command.subcommands.AuthSubcommand;
import com.hybridac.command.subcommands.DataCollectorSubcommand;
import com.hybridac.command.subcommands.HelpSubcommand;
import com.hybridac.command.subcommands.MenuSubcommand;
import com.hybridac.command.subcommands.MonitorSubcommand;
import com.hybridac.command.subcommands.ReloadSubcommand;
import com.hybridac.command.subcommands.SuspiciousSubcommand;
import com.hybridac.config.PluginConfig;
import com.hybridac.message.MessageService;
import com.hybridac.ml.MlClient;
import com.hybridac.monitor.ActionbarMonitorService;
import com.hybridac.player.PlayerDataService;
import com.hybridac.recording.RecordingService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class HybridACCommand implements CommandExecutor, TabCompleter {

    public interface Subcommand {
        String name();

        String permission();

        boolean execute(CommandSender sender, String[] args, CommandContext context);

        default List<String> tabComplete(CommandSender sender, String[] args, CommandContext context) {
            return List.of();
        }
    }

    public record CommandContext(
            ACPlugin plugin,
            PlayerDataService playerDataService,
            RecordingService recordingService,
            ActionbarMonitorService monitorService,
            AlertService alertService,
            MessageService messageService,
            MlClient mlClient
    ) {
        public PluginConfig config() {
            return plugin.runtimeConfig();
        }
    }

    private final Map<String, Subcommand> subcommands = new LinkedHashMap<>();
    private final CommandContext context;

    public HybridACCommand(CommandContext context) {
        this.context = context;
        register(new HelpSubcommand());
        register(new AuthSubcommand());
        register(new MonitorSubcommand());
        register(new DataCollectorSubcommand());
        register(new ReloadSubcommand());
        register(new SuspiciousSubcommand());
        register(new AlertsSubcommand());
        register(new MenuSubcommand());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            return subcommands.get("help").execute(sender, args, context);
        }
        Subcommand subcommand = subcommands.get(args[0].toLowerCase(Locale.ROOT));
        if (subcommand == null) {
            context.messageService().send(sender, "commands.common.unknown-subcommand");
            return true;
        }
        if (!hasPermission(sender, subcommand)) {
            context.messageService().send(sender, "commands.common.no-permission");
            return true;
        }
        return subcommand.execute(sender, args, context);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return subcommands.values().stream()
                    .filter(sub -> hasPermission(sender, sub))
                    .map(Subcommand::name)
                    .filter(name -> name.startsWith(prefix))
                    .toList();
        }
        Subcommand subcommand = subcommands.get(args[0].toLowerCase(Locale.ROOT));
        if (subcommand == null || !hasPermission(sender, subcommand)) {
            return List.of();
        }
        return subcommand.tabComplete(sender, args, context);
    }

    private boolean hasPermission(CommandSender sender, Subcommand subcommand) {
        return subcommand.permission().isBlank() || sender.hasPermission(subcommand.permission());
    }

    private void register(Subcommand subcommand) {
        subcommands.put(subcommand.name(), subcommand);
    }
}
