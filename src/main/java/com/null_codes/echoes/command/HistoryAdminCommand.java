package com.null_codes.echoes.command;

import static com.mojang.brigadier.Command.SINGLE_SUCCESS;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.history.HistoryService;
import com.null_codes.echoes.history.HistoryStorageStats;
import com.null_codes.echoes.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class HistoryAdminCommand {
  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z").withZone(ZoneId.systemDefault());

  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final HistoryService history;

  public HistoryAdminCommand(JavaPlugin plugin, EchoesConfig config, HistoryService history) {
    this.plugin = plugin;
    this.config = config;
    this.history = history;
  }

  public LiteralArgumentBuilder<CommandSourceStack> build() {
    return Commands.literal("historyadmin")
        .requires(source -> source.getSender().hasPermission("echoes.admin.history"))
        .executes(this::stats)
        .then(Commands.literal("stats").executes(this::stats))
        .then(Commands.literal("debug").executes(this::debug))
        .then(
            Commands.literal("cleanup")
                .requires(
                    source -> source.getSender().hasPermission("echoes.admin.history.cleanup"))
                .then(
                    Commands.argument("older-than-days", IntegerArgumentType.integer(1, 36500))
                        .then(Commands.literal("confirm").executes(this::cleanup))));
  }

  private int stats(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    history
        .storageStats()
        .whenComplete(
            (stats, throwable) ->
                sync(
                    () -> {
                      if (throwable != null) {
                        failure(sender, "read history statistics", throwable);
                        return;
                      }
                      showStats(sender, stats);
                    }));
    return SINGLE_SUCCESS;
  }

  private int debug(CommandContext<CommandSourceStack> context) {
    MessageUtil.send(
        context.getSource().getSender(), config, "&7History pipeline: &f" + history.debugSummary());
    return SINGLE_SUCCESS;
  }

  private int cleanup(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    int days = IntegerArgumentType.getInteger(context, "older-than-days");
    long cutoff = System.currentTimeMillis() - Duration.ofDays(days).toMillis();
    history
        .purgeBefore(cutoff)
        .whenComplete(
            (count, throwable) ->
                sync(
                    () -> {
                      if (throwable != null) {
                        failure(sender, "clean up history", throwable);
                        return;
                      }
                      MessageUtil.send(
                          sender,
                          config,
                          "&aRemoved &f"
                              + count
                              + " &ahistory event(s) older than "
                              + days
                              + " days.");
                    }));
    return SINGLE_SUCCESS;
  }

  private void showStats(CommandSender sender, HistoryStorageStats stats) {
    MessageUtil.send(sender, config, "&7Stored history events: &f" + stats.eventCount());
    MessageUtil.send(
        sender,
        config,
        "&7Oldest event: &f"
            + (stats.oldestEventMillis() == null
                ? "none"
                : TIME_FORMAT.format(Instant.ofEpochMilli(stats.oldestEventMillis()))));
    MessageUtil.send(
        sender,
        config,
        "&7Newest event: &f"
            + (stats.newestEventMillis() == null
                ? "none"
                : TIME_FORMAT.format(Instant.ofEpochMilli(stats.newestEventMillis()))));
    MessageUtil.send(sender, config, "&7Pipeline: &f" + history.debugSummary());
  }

  private void failure(CommandSender sender, String action, Throwable throwable) {
    plugin.getLogger().log(Level.WARNING, "Could not " + action + ".", throwable);
    MessageUtil.send(sender, config, "&cCould not " + action + ".");
  }

  private void sync(Runnable action) {
    Bukkit.getScheduler().runTask(plugin, action);
  }
}
