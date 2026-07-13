package com.null_codes.echoes.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.EchoesPlugin;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.lifecycle.EchoDeletionReason;
import com.null_codes.echoes.lifecycle.EchoDeletionStatus;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import static com.mojang.brigadier.Command.SINGLE_SUCCESS;

public final class AdminCommand {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");

    private final EchoesPlugin plugin;
    private final EchoesConfig config;
    private final EchoService echoService;

    public AdminCommand(EchoesPlugin plugin, EchoesConfig config, EchoService echoService) {
        this.plugin = plugin;
        this.config = config;
        this.echoService = echoService;
    }

    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("echoadmin")
                .requires(source -> hasAdminPermission(source, "echoes.admin"))
                .executes(context -> {
                    sendHelp(context.getSource().getSender());
                    return SINGLE_SUCCESS;
                })
                .then(Commands.literal("list")
                        .requires(source -> hasAdminPermission(source, "echoes.admin.list"))
                        .executes(context -> list(context.getSource().getSender())))
                .then(Commands.literal("inspect")
                        .requires(source -> hasAdminPermission(source, "echoes.admin.inspect"))
                        .then(echoIdArgument().executes(this::inspect)))
                .then(Commands.literal("tp")
                        .requires(source -> hasAdminPermission(source, "echoes.admin.teleport"))
                        .then(echoIdArgument().executes(this::teleport)))
                .then(Commands.literal("delete")
                        .requires(source -> hasAdminPermission(source, "echoes.admin.delete"))
                        .then(echoIdArgument().executes(this::delete)))
                .then(Commands.literal("reload")
                        .requires(source -> hasAdminPermission(source, "echoes.admin.reload"))
                        .executes(context -> reload(context.getSource().getSender())));
    }

    private void sendHelp(CommandSender sender) {
        MessageUtil.send(sender, config, "&7/echoadmin list");
        MessageUtil.send(sender, config, "&7/echoadmin inspect <id>");
        MessageUtil.send(sender, config, "&7/echoadmin tp <id>");
        MessageUtil.send(sender, config, "&7/echoadmin delete <id>");
        MessageUtil.send(sender, config, "&7/echoadmin reload");
    }

    private int list(CommandSender sender) {
        List<Echo> echoes = echoService.allEchoes();
        MessageUtil.send(sender, config, "&7Stored echoes: &f" + echoes.size());
        echoes.stream().limit(10).forEach(echo -> MessageUtil.send(
                sender,
                config,
                "&8- &b" + echo.shortId() + " &7" + echo.type().name().toLowerCase() + " &fof " + echo.victimName() + " &8in " + echo.location().worldName()
        ));
        return SINGLE_SUCCESS;
    }

    private int inspect(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Echo echo = findOrMessage(sender, echoId(context));
        if (echo == null) {
            return SINGLE_SUCCESS;
        }
        MessageUtil.send(sender, config, "&7Echo &b" + echo.id());
        MessageUtil.send(sender, config, "&7Type: &f" + echo.type().name().toLowerCase() + " &7Theme: &f" + echo.theme());
        MessageUtil.send(sender, config, "&7Victim: &f" + echo.victimName() + " &8(" + echo.victimUuid() + ")");
        MessageUtil.send(sender, config, "&7Killer: &f" + (echo.killerName() == null ? "none" : echo.killerName()));
        MessageUtil.send(sender, config, "&7World: &f" + echo.location().worldName() + " &7XYZ: &f"
                + round(echo.location().x()) + ", " + round(echo.location().y()) + ", " + round(echo.location().z()));
        MessageUtil.send(sender, config, "&7Created: &f" + TIME_FORMAT.format(Instant.ofEpochMilli(echo.createdAtMillis()).atZone(ZoneId.systemDefault())));
        MessageUtil.send(sender, config, "&7Replay frames: &f" + echo.replayFrames().size());
        return SINGLE_SUCCESS;
    }

    private int teleport(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can teleport to echoes.");
            return SINGLE_SUCCESS;
        }
        Echo echo = findOrMessage(sender, echoId(context));
        if (echo == null) {
            return SINGLE_SUCCESS;
        }
        Location location = echo.location().toLocation();
        if (location == null) {
            MessageUtil.sendConfMsg(sender, config, "messages.replay-missing-world");
            return SINGLE_SUCCESS;
        }
        player.teleport(location);
        return SINGLE_SUCCESS;
    }

    private int delete(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        Echo echo = findExactOrMessage(sender, echoId(context));
        if (echo == null) {
            MessageUtil.send(sender, config, "&cDeletion requires the full Echo UUID.");
            return SINGLE_SUCCESS;
        }
        echoService.delete(echo, EchoDeletionReason.ADMIN_REQUEST).whenComplete((result, throwable) -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (throwable != null || result.status() != EchoDeletionStatus.DELETED) {
                MessageUtil.send(sender, config, "&cCould not delete that Echo.");
                return;
            }
            MessageUtil.sendConfMsg(sender, config, "messages.admin-deleted");
        }));
        return SINGLE_SUCCESS;
    }

    private int reload(CommandSender sender) {
        plugin.reloadEchoes();
        MessageUtil.sendConfMsg(sender, config, "messages.admin-reloaded");
        return SINGLE_SUCCESS;
    }

    private Echo findOrMessage(CommandSender sender, String id) {
        Echo echo = echoService.find(id).orElse(null);
        if (echo == null) {
            MessageUtil.sendConfMsg(sender, config, "messages.echo-not-found");
        }
        return echo;
    }

    private Echo findExactOrMessage(CommandSender sender, String id) {
        Echo echo = echoService.findExact(id).orElse(null);
        if (echo == null) {
            MessageUtil.sendConfMsg(sender, config, "messages.echo-not-found");
        }
        return echo;
    }

    private static String round(double value) {
        return String.format("%.1f", value);
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> echoIdArgument() {
        return Commands.argument("id", StringArgumentType.word())
                .suggests((context, builder) -> suggestEchoIds(builder));
    }

    private CompletableFuture<Suggestions> suggestEchoIds(SuggestionsBuilder builder) {
        for (String id : echoService.allEchoes().stream().map(Echo::shortId).toList()) {
            builder.suggest(id);
        }
        return builder.buildFuture();
    }

    private static String echoId(CommandContext<CommandSourceStack> context) {
        return StringArgumentType.getString(context, "id");
    }

    private static boolean hasAdminPermission(CommandSourceStack source, String permission) {
        CommandSender sender = source.getSender();
        return sender.hasPermission("echoes.admin") || sender.hasPermission(permission);
    }
}
