package com.hybridac.util;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class TaskUtil {

    private static final boolean IS_FOLIA;

    static {
        boolean folia = false;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            folia = true;
        } catch (Throwable ignored) {
        }
        IS_FOLIA = folia;
    }

    private TaskUtil() {
    }

    public static boolean isFolia() {
        return IS_FOLIA;
    }

    public static void runAsync(Plugin plugin, Runnable runnable) {
        if (IS_FOLIA) {
            Bukkit.getAsyncScheduler().runNow(plugin, task -> runnable.run());
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, runnable);
        }
    }

    public static void runGlobal(Plugin plugin, Runnable runnable) {
        if (IS_FOLIA) {
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> runnable.run());
        } else {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    public static void runEntity(Plugin plugin, Entity entity, Runnable runnable) {
        if (IS_FOLIA && entity != null) {
            entity.getScheduler().run(plugin, task -> runnable.run(), null);
        } else {
            Bukkit.getScheduler().runTask(plugin, runnable);
        }
    }

    public static void runEntityDelayed(Plugin plugin, Entity entity, Runnable runnable, long delayTicks) {
        if (IS_FOLIA && entity != null) {
            entity.getScheduler().runDelayed(plugin, task -> runnable.run(), null, Math.max(1L, delayTicks));
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, runnable, Math.max(1L, delayTicks));
        }
    }

    public static void runForSender(Plugin plugin, CommandSender sender, Runnable runnable) {
        if (sender instanceof Player player) {
            runEntity(plugin, player, () -> {
                if (player.isOnline()) {
                    runnable.run();
                }
            });
        } else {
            runGlobal(plugin, runnable);
        }
    }

    public static CancellableTask runTimer(Plugin plugin, Runnable runnable, long initialDelayTicks, long periodTicks) {
        if (IS_FOLIA) {
            var task = Bukkit.getGlobalRegionScheduler().runAtFixedRate(
                    plugin,
                    t -> runnable.run(),
                    Math.max(1L, initialDelayTicks),
                    Math.max(1L, periodTicks)
            );
            return task::cancel;
        }
        var task = Bukkit.getScheduler().runTaskTimer(plugin, runnable, Math.max(1L, initialDelayTicks), Math.max(1L, periodTicks));
        return task::cancel;
    }

    @FunctionalInterface
    public interface CancellableTask {
        void cancel();
    }
}
