package com.null_codes.echoes.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.replay.ReplayStartResult;
import com.null_codes.echoes.service.DiscoveryService;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.service.ReplayPlaybackService;
import com.null_codes.echoes.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import static com.mojang.brigadier.Command.SINGLE_SUCCESS;

public final class EchoCommand {
    private final EchoesConfig config;
    private final EchoService echoService;
    private final DiscoveryService discoveryService;
    private final ReplayPlaybackService replayPlaybackService;

    public EchoCommand(
            EchoesConfig config,
            EchoService echoService,
            DiscoveryService discoveryService,
            ReplayPlaybackService replayPlaybackService
    ) {
        this.config = config;
        this.echoService = echoService;
        this.discoveryService = discoveryService;
        this.replayPlaybackService = replayPlaybackService;
    }

    public LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("echo")
                .requires(source -> player(source) != null && source.getSender().hasPermission("echoes.use"))
                .executes(this::help)
                .then(Commands.literal("nearby")
                        .executes(context -> {
                            showNearby(player(context.getSource()));
                            return SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("replay")
                        .requires(source -> source.getSender().hasPermission("echoes.replay"))
                        .then(Commands.literal("stop")
                                .executes(context -> {
                                    stopReplay(player(context.getSource()));
                                    return SINGLE_SUCCESS;
                                }))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests((context, builder) -> suggestEchoIds(builder))
                                .executes(this::replay)))
                .then(Commands.literal("toggle")
                        .requires(source -> source.getSender().hasPermission("echoes.toggle"))
                        .executes(context -> {
                            toggle(player(context.getSource()));
                            return SINGLE_SUCCESS;
                        }));
    }

    private int help(CommandContext<CommandSourceStack> context) {
        sendHelp(player(context.getSource()));
        return SINGLE_SUCCESS;
    }

    private void sendHelp(Player player) {
        MessageUtil.send(player, config, "&7/echo nearby &8- &fList nearby echoes.");
        MessageUtil.send(player, config, "&7/echo replay <id> &8- &fReplay an echo.");
        MessageUtil.send(player, config, "&7/echo replay stop &8- &fStop your active replay.");
        MessageUtil.send(player, config, "&7/echo toggle &8- &fToggle discovery effects.");
    }

    private void showNearby(Player player) {
        Location location = player.getLocation();
        java.util.List<Echo> nearby = echoService.nearby(location, config.discoveryRadius(), config.maxNearbyResults());
        if (nearby.isEmpty()) {
            MessageUtil.sendConfMsg(player, config, "messages.no-echoes-nearby");
            return;
        }
        MessageUtil.send(player, config, "&7Nearby echoes:");
        for (Echo echo : nearby) {
            double distance = location.distance(echo.location().toLocation());
            MessageUtil.send(player, config, "&8- &b" + echo.shortId() + " &7" + echo.type().name().toLowerCase() + " of &f" + echo.victimName() + " &8(" + Math.round(distance) + "m)");
        }
    }

    private int replay(CommandContext<CommandSourceStack> context) {
        Player player = player(context.getSource());
        Echo echo = echoService.find(StringArgumentType.getString(context, "id")).orElse(null);
        if (echo == null) {
            MessageUtil.sendConfMsg(player, config, "messages.echo-not-found");
            return SINGLE_SUCCESS;
        }
        ReplayStartResult result = replayPlaybackService.startReplay(player, echo, () -> { });
        if (result == ReplayStartResult.STARTED) {
            echoService.recordPlayback(echo);
            MessageUtil.sendConfMsg(player, config, "messages.replay-started");
        }
        return SINGLE_SUCCESS;
    }

    private void stopReplay(Player player) {
        replayPlaybackService.stop(player.getUniqueId());
        MessageUtil.sendConfMsg(player, config, "messages.replay-stopped");
    }

    private void toggle(Player player) {
        boolean enabled = discoveryService.toggle(player);
        MessageUtil.sendConfMsg(player, config, enabled ? "messages.toggle-on" : "messages.toggle-off");
    }

    private CompletableFuture<Suggestions> suggestEchoIds(SuggestionsBuilder builder) {
        for (String id : echoService.allEchoes().stream().map(Echo::shortId).toList()) {
            builder.suggest(id);
        }
        return builder.buildFuture();
    }

    private static Player player(CommandSourceStack source) {
        CommandSender sender = source.getSender();
        return sender instanceof Player player ? player : null;
    }
}