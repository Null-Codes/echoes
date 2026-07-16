package com.null_codes.echoes.command;

import static com.mojang.brigadier.Command.SINGLE_SUCCESS;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.history.HistoryEvent;
import com.null_codes.echoes.history.HistoryEventType;
import com.null_codes.echoes.history.HistoryPage;
import com.null_codes.echoes.history.HistoryQuery;
import com.null_codes.echoes.history.HistoryService;
import com.null_codes.echoes.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class HistoryCommand {
  private static final int PAGE_SIZE = 8;
  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("MMM d HH:mm").withZone(ZoneId.systemDefault());

  private final JavaPlugin plugin;
  private final EchoesConfig config;
  private final HistoryService history;

  public HistoryCommand(JavaPlugin plugin, EchoesConfig config, HistoryService history) {
    this.plugin = plugin;
    this.config = config;
    this.history = history;
  }

  public LiteralArgumentBuilder<CommandSourceStack> build() {
    return Commands.literal("history")
        .requires(source -> source.getSender().hasPermission("echoes.history"))
        .executes(context -> recent(context, 1))
        .then(
            Commands.literal("recent")
                .executes(context -> recent(context, 1))
                .then(
                    Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(
                            context ->
                                recent(context, IntegerArgumentType.getInteger(context, "page")))))
        .then(
            Commands.literal("here")
                .requires(source -> source.getSender() instanceof Player)
                .executes(context -> here(context, 25.0D))
                .then(
                    Commands.argument("radius", DoubleArgumentType.doubleArg(1.0D, 256.0D))
                        .executes(
                            context ->
                                here(context, DoubleArgumentType.getDouble(context, "radius")))))
        .then(
            Commands.literal("player")
                .then(
                    Commands.argument("name", StringArgumentType.word()).executes(this::byPlayer)))
        .then(
            Commands.literal("type")
                .then(
                    Commands.argument("type", StringArgumentType.word())
                        .suggests(
                            (context, builder) -> {
                              for (HistoryEventType type : HistoryEventType.values()) {
                                builder.suggest(type.name().toLowerCase(Locale.ROOT));
                              }
                              return builder.buildFuture();
                            })
                        .executes(this::byType)))
        .then(
            Commands.literal("since")
                .then(
                    Commands.argument("minutes", IntegerArgumentType.integer(1, 525600))
                        .executes(this::since)))
        .then(
            Commands.literal("search")
                .then(
                    Commands.argument("text", StringArgumentType.greedyString())
                        .executes(this::search)));
  }

  private int recent(CommandContext<CommandSourceStack> context, int page) {
    execute(context.getSource().getSender(), HistoryQuery.recent(page - 1, PAGE_SIZE));
    return SINGLE_SUCCESS;
  }

  private int here(CommandContext<CommandSourceStack> context, double radius) {
    Player player = (Player) context.getSource().getSender();
    execute(
        player,
        new HistoryQuery(
            Set.of(),
            null,
            null,
            player.getWorld().getUID(),
            player.getX(),
            player.getY(),
            player.getZ(),
            radius,
            null,
            null,
            null,
            0,
            PAGE_SIZE,
            HistoryQuery.Sort.NEWEST));
    return SINGLE_SUCCESS;
  }

  private int byPlayer(CommandContext<CommandSourceStack> context) {
    execute(
        context.getSource().getSender(),
        new HistoryQuery(
            Set.of(),
            null,
            StringArgumentType.getString(context, "name"),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            PAGE_SIZE,
            HistoryQuery.Sort.NEWEST));
    return SINGLE_SUCCESS;
  }

  private int byType(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    try {
      HistoryEventType type =
          HistoryEventType.valueOf(
              StringArgumentType.getString(context, "type").toUpperCase(Locale.ROOT));
      execute(
          sender,
          new HistoryQuery(
              Set.of(type),
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              null,
              0,
              PAGE_SIZE,
              HistoryQuery.Sort.NEWEST));
    } catch (IllegalArgumentException exception) {
      MessageUtil.send(sender, config, "&cUnknown history event type.");
    }
    return SINGLE_SUCCESS;
  }

  private int since(CommandContext<CommandSourceStack> context) {
    long from =
        System.currentTimeMillis()
            - Duration.ofMinutes(IntegerArgumentType.getInteger(context, "minutes")).toMillis();
    execute(
        context.getSource().getSender(),
        new HistoryQuery(
            Set.of(),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            from,
            null,
            null,
            0,
            PAGE_SIZE,
            HistoryQuery.Sort.NEWEST));
    return SINGLE_SUCCESS;
  }

  private int search(CommandContext<CommandSourceStack> context) {
    execute(
        context.getSource().getSender(),
        new HistoryQuery(
            Set.of(),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            StringArgumentType.getString(context, "text"),
            0,
            PAGE_SIZE,
            HistoryQuery.Sort.NEWEST));
    return SINGLE_SUCCESS;
  }

  private void execute(CommandSender sender, HistoryQuery query) {
    MessageUtil.send(sender, config, "&7Searching the world's memory...");
    history
        .query(query)
        .whenComplete(
            (result, throwable) ->
                Bukkit.getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          if (throwable != null) {
                            plugin
                                .getLogger()
                                .log(Level.WARNING, "History query failed.", throwable);
                            MessageUtil.send(sender, config, "&cThe history search failed.");
                            return;
                          }
                          show(sender, result);
                        }));
  }

  private void show(CommandSender sender, HistoryPage page) {
    if (page.events().isEmpty()) {
      MessageUtil.send(sender, config, "&7The world remembers nothing matching that search.");
      return;
    }
    MessageUtil.send(
        sender,
        config,
        "&7World history &8(&f"
            + (page.page() + 1)
            + "&7/&f"
            + Math.max(1, page.totalPages())
            + "&8, &f"
            + page.total()
            + " &7events&8)");
    for (HistoryEvent event : page.events()) {
      String actor = event.actorName() == null ? "the world" : event.actorName();
      MessageUtil.send(
          sender,
          config,
          "&8- &b"
              + event.type().name().toLowerCase(Locale.ROOT)
              + " &7"
              + event.summary()
              + " &8— "
              + actor
              + ", "
              + TIME_FORMAT.format(Instant.ofEpochMilli(event.occurredAtMillis())));
    }
  }
}
