package com.null_codes.echoes.command;

import static com.mojang.brigadier.Command.SINGLE_SUCCESS;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.landmark.Landmark;
import com.null_codes.echoes.landmark.LandmarkService;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.replay.ReplayStartResult;
import com.null_codes.echoes.service.DiscoveryService;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.service.ReplayPlaybackService;
import com.null_codes.echoes.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class EchoCommand {
  private final EchoesConfig config;
  private final EchoService echoService;
  private final DiscoveryService discoveryService;
  private final ReplayPlaybackService replayPlaybackService;
  private final LandmarkService landmarkService;

  public EchoCommand(
      EchoesConfig config,
      EchoService echoService,
      DiscoveryService discoveryService,
      ReplayPlaybackService replayPlaybackService,
      LandmarkService landmarkService) {
    this.config = config;
    this.echoService = echoService;
    this.discoveryService = discoveryService;
    this.replayPlaybackService = replayPlaybackService;
    this.landmarkService = landmarkService;
  }

  public LiteralArgumentBuilder<CommandSourceStack> build() {
    return Commands.literal("echo")
        .requires(
            source -> player(source) != null && source.getSender().hasPermission("echoes.use"))
        .executes(this::help)
        .then(
            Commands.literal("nearby")
                .executes(
                    context -> {
                      showNearby(player(context.getSource()));
                      return SINGLE_SUCCESS;
                    }))
        .then(
            Commands.literal("replay")
                .requires(source -> source.getSender().hasPermission("echoes.replay"))
                .then(
                    Commands.literal("stop")
                        .executes(
                            context -> {
                              stopReplay(player(context.getSource()));
                              return SINGLE_SUCCESS;
                            }))
                .then(
                    Commands.literal("pause")
                        .executes(
                            context -> {
                              pauseReplay(player(context.getSource()));
                              return SINGLE_SUCCESS;
                            }))
                .then(
                    Commands.literal("resume")
                        .executes(
                            context -> {
                              resumeReplay(player(context.getSource()));
                              return SINGLE_SUCCESS;
                            }))
                .then(
                    Commands.literal("speed")
                        .then(
                            Commands.argument(
                                    "multiplier", DoubleArgumentType.doubleArg(0.1D, 8.0D))
                                .executes(this::replaySpeed)))
                .then(
                    Commands.argument("id", StringArgumentType.word())
                        .suggests((context, builder) -> suggestEchoIds(builder))
                        .executes(this::replay)))
        .then(
            Commands.literal("toggle")
                .requires(source -> source.getSender().hasPermission("echoes.toggle"))
                .executes(
                    context -> {
                      toggle(player(context.getSource()));
                      return SINGLE_SUCCESS;
                    }))
        .then(
            Commands.literal("memories")
                .requires(source -> source.getSender().hasPermission("echoes.memories.toggle"))
                .then(Commands.literal("on").executes(context -> setMemories(context, true)))
                .then(Commands.literal("off").executes(context -> setMemories(context, false))))
        .then(
            Commands.literal("landmark")
                .requires(source -> source.getSender().hasPermission("echoes.landmark.view"))
                .then(Commands.literal("nearby").executes(this::nearbyLandmarks))
                .then(
                    Commands.literal("history")
                        .then(
                            Commands.argument("id", StringArgumentType.word())
                                .suggests((context, builder) -> suggestLandmarks(builder))
                                .executes(this::landmarkHistory))));
  }

  private int help(CommandContext<CommandSourceStack> context) {
    sendHelp(player(context.getSource()));
    return SINGLE_SUCCESS;
  }

  private void sendHelp(Player player) {
    MessageUtil.send(player, config, "&7/echo nearby &8- &fList nearby echoes.");
    MessageUtil.send(player, config, "&7/echo replay <id> &8- &fReplay an echo.");
    MessageUtil.send(player, config, "&7/echo replay stop &8- &fStop your active replay.");
    MessageUtil.send(player, config, "&7/echo replay pause|resume &8- &fControl playback.");
    MessageUtil.send(player, config, "&7/echo replay speed <0.1-8> &8- &fSet playback speed.");
    MessageUtil.send(player, config, "&7/echo toggle &8- &fToggle discovery effects.");
    MessageUtil.send(player, config, "&7/echo memories on|off &8- &fToggle ambient memories.");
    MessageUtil.send(player, config, "&7/echo landmark nearby &8- &fShow public landmarks nearby.");
  }

  private void showNearby(Player player) {
    Location location = player.getLocation();
    List<Echo> nearby =
        echoService.nearby(location, config.discoveryRadius(), config.maxNearbyResults());
    if (nearby.isEmpty()) {
      MessageUtil.sendConfMsg(player, config, "messages.no-echoes-nearby");
      return;
    }
    MessageUtil.send(player, config, "&7Nearby echoes:");
    for (Echo echo : nearby) {
      double distance = location.distance(echo.location().toLocation());
      MessageUtil.send(
          player,
          config,
          "&8- &b"
              + echo.shortId()
              + " &7"
              + echo.type().name().toLowerCase(Locale.ROOT)
              + " of &f"
              + echo.victimName()
              + " &8("
              + Math.round(distance)
              + "m)");
    }
  }

  private int replay(CommandContext<CommandSourceStack> context) {
    Player player = player(context.getSource());
    Echo echo = echoService.find(StringArgumentType.getString(context, "id")).orElse(null);
    if (echo == null) {
      MessageUtil.sendConfMsg(player, config, "messages.echo-not-found");
      return SINGLE_SUCCESS;
    }
    ReplayStartResult result = replayPlaybackService.startReplay(player, echo, () -> {});
    if (result == ReplayStartResult.STARTED) {
      echoService.recordPlayback(echo);
      MessageUtil.sendConfMsg(player, config, "messages.replay-started");
    }
    return SINGLE_SUCCESS;
  }

  private int setMemories(CommandContext<CommandSourceStack> context, boolean enabled) {
    Player player = player(context.getSource());
    boolean current = discoveryService.discoveryEnabled(player);
    if (current != enabled) {
      discoveryService.toggle(player);
    }
    MessageUtil.send(
        player,
        config,
        enabled
            ? "&7Ambient memories are now &aenabled&7."
            : "&7Ambient memories are now &cdisabled&7.");
    return SINGLE_SUCCESS;
  }

  private int nearbyLandmarks(CommandContext<CommandSourceStack> context) {
    Player player = player(context.getSource());
    List<Landmark> nearby =
        landmarkService.nearby(player.getLocation(), config.landmarkDiscoveryRadius(), false);
    if (nearby.isEmpty()) {
      MessageUtil.send(player, config, "&7No public landmarks are nearby.");
      return SINGLE_SUCCESS;
    }
    MessageUtil.send(player, config, "&7Nearby landmarks:");
    nearby.stream()
        .limit(8)
        .forEach(
            landmark ->
                MessageUtil.send(
                    player,
                    config,
                    "&8- &6"
                        + landmark.displayName()
                        + " &8("
                        + landmark.shortId()
                        + ") &7"
                        + landmark.summary()));
    return SINGLE_SUCCESS;
  }

  private int landmarkHistory(CommandContext<CommandSourceStack> context) {
    Player player = player(context.getSource());
    Landmark landmark =
        landmarkService.find(StringArgumentType.getString(context, "id")).orElse(null);
    if (landmark == null
        || landmark.status() != com.null_codes.echoes.landmark.LandmarkStatus.ACTIVE) {
      MessageUtil.send(player, config, "&cNo public landmark matched that name or id.");
      return SINGLE_SUCCESS;
    }
    MessageUtil.send(player, config, "&6" + landmark.displayName());
    MessageUtil.send(player, config, "&7" + landmark.lore());
    return SINGLE_SUCCESS;
  }

  private void pauseReplay(Player player) {
    MessageUtil.send(
        player,
        config,
        replayPlaybackService.pause(player.getUniqueId())
            ? "&7Replay paused."
            : "&cYou do not have an active playing replay.");
  }

  private void resumeReplay(Player player) {
    MessageUtil.send(
        player,
        config,
        replayPlaybackService.resume(player.getUniqueId())
            ? "&7Replay resumed."
            : "&cYou do not have a paused replay.");
  }

  private int replaySpeed(CommandContext<CommandSourceStack> context) {
    Player player = player(context.getSource());
    double speed = DoubleArgumentType.getDouble(context, "multiplier");
    MessageUtil.send(
        player,
        config,
        replayPlaybackService.setSpeed(player.getUniqueId(), speed)
            ? "&7Replay speed set to &f" + speed + "x&7."
            : "&cYou do not have an active replay.");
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

  private CompletableFuture<Suggestions> suggestLandmarks(SuggestionsBuilder builder) {
    for (Landmark landmark : landmarkService.allVisible(false)) {
      builder.suggest(landmark.shortId());
      builder.suggest(landmark.displayName());
    }
    return builder.buildFuture();
  }

  private static Player player(CommandSourceStack source) {
    CommandSender sender = source.getSender();
    return sender instanceof Player player ? player : null;
  }
}
