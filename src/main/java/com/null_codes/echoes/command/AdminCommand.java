package com.null_codes.echoes.command;

import static com.mojang.brigadier.Command.SINGLE_SUCCESS;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.null_codes.echoes.EchoesPlugin;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.investigation.EchoQuery;
import com.null_codes.echoes.investigation.EchoQueryResult;
import com.null_codes.echoes.investigation.InvestigationService;
import com.null_codes.echoes.investigation.InvestigationSession;
import com.null_codes.echoes.landmark.Landmark;
import com.null_codes.echoes.landmark.LandmarkService;
import com.null_codes.echoes.landmark.LandmarkStatus;
import com.null_codes.echoes.lifecycle.EchoDeletionReason;
import com.null_codes.echoes.lifecycle.EchoDeletionStatus;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class AdminCommand {
  private static final DateTimeFormatter TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z");

  private final EchoesPlugin plugin;
  private final EchoesConfig config;
  private final EchoService echoService;
  private final InvestigationService investigationService;
  private final LandmarkService landmarkService;

  public AdminCommand(
      EchoesPlugin plugin,
      EchoesConfig config,
      EchoService echoService,
      InvestigationService investigationService,
      LandmarkService landmarkService) {
    this.plugin = plugin;
    this.config = config;
    this.echoService = echoService;
    this.investigationService = investigationService;
    this.landmarkService = landmarkService;
  }

  public LiteralArgumentBuilder<CommandSourceStack> build() {
    return Commands.literal("echoadmin")
        .requires(source -> hasAdminPermission(source, "echoes.admin"))
        .executes(
            context -> {
              sendHelp(context.getSource().getSender());
              return SINGLE_SUCCESS;
            })
        .then(
            Commands.literal("list")
                .requires(source -> hasAdminPermission(source, "echoes.admin.list"))
                .executes(context -> list(context.getSource().getSender())))
        .then(
            Commands.literal("inspect")
                .requires(source -> hasAdminPermission(source, "echoes.admin.inspect"))
                .then(echoIdArgument().executes(this::inspect)))
        .then(
            Commands.literal("tp")
                .requires(source -> hasAdminPermission(source, "echoes.admin.teleport"))
                .then(echoIdArgument().executes(this::teleport)))
        .then(
            Commands.literal("delete")
                .requires(source -> hasAdminPermission(source, "echoes.admin.delete"))
                .then(echoIdArgument().executes(this::delete)))
        .then(
            Commands.literal("reload")
                .requires(source -> hasAdminPermission(source, "echoes.admin.reload"))
                .executes(context -> reload(context.getSource().getSender())))
        .then(investigationCommands())
        .then(landmarkCommands());
  }

  private LiteralArgumentBuilder<CommandSourceStack> landmarkCommands() {
    return Commands.literal("landmark")
        .requires(source -> hasAdminPermission(source, "echoes.admin.landmark"))
        .then(Commands.literal("list").executes(this::landmarkList))
        .then(Commands.literal("candidates").executes(this::landmarkCandidates))
        .then(
            Commands.literal("info")
                .then(
                    Commands.argument("id", StringArgumentType.word())
                        .suggests((context, builder) -> suggestAllLandmarks(builder))
                        .executes(this::landmarkInfo)))
        .then(
            Commands.literal("create")
                .requires(source -> hasAdminPermission(source, "echoes.admin.landmark.create"))
                .then(
                    Commands.argument("radius", DoubleArgumentType.doubleArg(4.0D))
                        .then(
                            Commands.argument("name", StringArgumentType.greedyString())
                                .executes(
                                    context -> createLandmark(context, LandmarkStatus.ACTIVE)))))
        .then(
            Commands.literal("candidate")
                .requires(source -> hasAdminPermission(source, "echoes.admin.landmark.create"))
                .then(
                    Commands.argument("radius", DoubleArgumentType.doubleArg(4.0D))
                        .then(
                            Commands.argument("name", StringArgumentType.greedyString())
                                .executes(
                                    context -> createLandmark(context, LandmarkStatus.CANDIDATE)))))
        .then(statusCommand("accept", LandmarkStatus.ACTIVE))
        .then(statusCommand("reject", LandmarkStatus.REJECTED))
        .then(statusCommand("hide", LandmarkStatus.HIDDEN))
        .then(statusCommand("archive", LandmarkStatus.ARCHIVED))
        .then(
            Commands.literal("rename")
                .requires(source -> hasAdminPermission(source, "echoes.admin.landmark.edit"))
                .then(
                    Commands.argument("id", StringArgumentType.word())
                        .suggests((context, builder) -> suggestAllLandmarks(builder))
                        .then(
                            Commands.argument("name", StringArgumentType.greedyString())
                                .executes(this::renameLandmark))));
  }

  private LiteralArgumentBuilder<CommandSourceStack> statusCommand(
      String literal, LandmarkStatus status) {
    return Commands.literal(literal)
        .requires(source -> hasAdminPermission(source, "echoes.admin.landmark.manage"))
        .then(
            Commands.argument("id", StringArgumentType.word())
                .suggests((context, builder) -> suggestAllLandmarks(builder))
                .executes(context -> updateLandmarkStatus(context, status)));
  }

  private LiteralArgumentBuilder<CommandSourceStack> investigationCommands() {
    return Commands.literal("investigate")
        .requires(source -> hasAdminPermission(source, "echoes.admin.investigate"))
        .executes(this::startInvestigation)
        .then(
            Commands.literal("search")
                .executes(
                    context ->
                        search(context, EchoQuery.firstPage(config.investigationSearchPageSize())))
                .then(
                    Commands.argument("page", IntegerArgumentType.integer(1))
                        .executes(this::searchPage))
                .then(
                    Commands.literal("player")
                        .then(
                            Commands.argument("player", StringArgumentType.word())
                                .executes(this::searchPlayer)
                                .then(
                                    Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(this::searchPlayer))))
                .then(
                    Commands.literal("world")
                        .then(
                            Commands.argument("world", StringArgumentType.word())
                                .executes(this::searchWorld)
                                .then(
                                    Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(this::searchWorld))))
                .then(
                    Commands.literal("type")
                        .then(
                            Commands.argument("type", StringArgumentType.word())
                                .suggests((context, builder) -> suggestTypes(builder))
                                .executes(this::searchType)
                                .then(
                                    Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(this::searchType))))
                .then(
                    Commands.literal("nearby")
                        .then(
                            Commands.argument("radius", DoubleArgumentType.doubleArg(1.0D))
                                .executes(this::searchNearby)
                                .then(
                                    Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(this::searchNearby)))))
        .then(
            Commands.literal("select")
                .then(
                    Commands.argument("index", IntegerArgumentType.integer(1))
                        .executes(this::select)))
        .then(Commands.literal("details").executes(this::details))
        .then(
            Commands.literal("replay")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.replay"))
                .executes(this::replaySelected)
                .then(Commands.literal("context").executes(this::replayContext)))
        .then(
            Commands.literal("pause")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.replay"))
                .executes(this::pause))
        .then(
            Commands.literal("resume")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.replay"))
                .executes(this::resume))
        .then(
            Commands.literal("stop")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.replay"))
                .executes(this::stop))
        .then(
            Commands.literal("speed")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.speed"))
                .then(
                    Commands.argument("speed", DoubleArgumentType.doubleArg(0.1D, 8.0D))
                        .suggests((context, builder) -> suggestSpeeds(builder))
                        .executes(this::speed)))
        .then(
            Commands.literal("next")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.replay"))
                .executes(this::next))
        .then(
            Commands.literal("previous")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.replay"))
                .executes(this::previous))
        .then(
            Commands.literal("tp")
                .requires(source -> hasAdminPermission(source, "echoes.admin.investigate.teleport"))
                .executes(this::teleportSelected))
        .then(Commands.literal("exit").executes(this::exit));
  }

  private void sendHelp(CommandSender sender) {
    MessageUtil.send(sender, config, "&7/echoadmin list");
    MessageUtil.send(sender, config, "&7/echoadmin inspect <id>");
    MessageUtil.send(sender, config, "&7/echoadmin tp <id>");
    MessageUtil.send(sender, config, "&7/echoadmin delete <id>");
    MessageUtil.send(sender, config, "&7/echoadmin reload");
    MessageUtil.send(
        sender, config, "&7/echoadmin investigate &8- &fStart an investigation session.");
  }

  private int list(CommandSender sender) {
    List<Echo> echoes = echoService.allEchoes();
    MessageUtil.send(sender, config, "&7Stored active echoes: &f" + echoes.size());
    echoes.stream().limit(10).forEach(echo -> sendEchoLine(sender, echo, 0));
    return SINGLE_SUCCESS;
  }

  private int inspect(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    Echo echo = findOrMessage(sender, echoId(context));
    if (echo != null) {
      sendDetails(sender, echo, canSeeSensitive(sender));
    }
    return SINGLE_SUCCESS;
  }

  private int teleport(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    if (!(sender instanceof Player player)) {
      sender.sendMessage("Only players can teleport to echoes.");
      return SINGLE_SUCCESS;
    }
    Echo echo = findOrMessage(sender, echoId(context));
    if (echo != null) {
      teleportToEcho(player, echo);
    }
    return SINGLE_SUCCESS;
  }

  private int delete(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    Echo echo = findExactOrMessage(sender, echoId(context));
    if (echo == null) {
      MessageUtil.send(sender, config, "&cDeletion requires the full Echo UUID.");
      return SINGLE_SUCCESS;
    }
    echoService
        .delete(echo, EchoDeletionReason.ADMIN_REQUEST)
        .whenComplete(
            (result, throwable) ->
                plugin
                    .getServer()
                    .getScheduler()
                    .runTask(
                        plugin,
                        () -> {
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

  private int startInvestigation(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null || !ensureInvestigationEnabled(player)) {
      return SINGLE_SUCCESS;
    }
    InvestigationSession session = investigationService.start(player);
    if (session == null) {
      MessageUtil.send(
          player,
          config,
          "&cCould not start an investigation session. The session limit may be reached.");
      return SINGLE_SUCCESS;
    }
    MessageUtil.send(
        player, config, "&7Investigation mode started. Use &f/echoadmin investigate search&7.");
    return SINGLE_SUCCESS;
  }

  private int searchPage(CommandContext<CommandSourceStack> context) {
    return search(
        context,
        EchoQuery.firstPage(config.investigationSearchPageSize())
            .withPage(IntegerArgumentType.getInteger(context, "page")));
  }

  private int searchPlayer(CommandContext<CommandSourceStack> context) {
    int page =
        context.getNodes().stream().anyMatch(node -> node.getNode().getName().equals("page"))
            ? IntegerArgumentType.getInteger(context, "page")
            : 1;
    return search(
        context,
        new EchoQuery(
            StringArgumentType.getString(context, "player"),
            null,
            null,
            null,
            0,
            0,
            0,
            0,
            null,
            null,
            page,
            config.investigationSearchPageSize(),
            EchoQuery.SortDirection.DESCENDING));
  }

  private int searchWorld(CommandContext<CommandSourceStack> context) {
    int page =
        context.getNodes().stream().anyMatch(node -> node.getNode().getName().equals("page"))
            ? IntegerArgumentType.getInteger(context, "page")
            : 1;
    return search(
        context,
        new EchoQuery(
            null,
            StringArgumentType.getString(context, "world"),
            null,
            null,
            0,
            0,
            0,
            0,
            null,
            null,
            page,
            config.investigationSearchPageSize(),
            EchoQuery.SortDirection.DESCENDING));
  }

  private int searchType(CommandContext<CommandSourceStack> context) {
    EchoType type = parseType(StringArgumentType.getString(context, "type"));
    if (type == null) {
      MessageUtil.send(context.getSource().getSender(), config, "&cUnknown echo type.");
      return SINGLE_SUCCESS;
    }
    int page =
        context.getNodes().stream().anyMatch(node -> node.getNode().getName().equals("page"))
            ? IntegerArgumentType.getInteger(context, "page")
            : 1;
    return search(
        context,
        new EchoQuery(
            null,
            null,
            type,
            null,
            0,
            0,
            0,
            0,
            null,
            null,
            page,
            config.investigationSearchPageSize(),
            EchoQuery.SortDirection.DESCENDING));
  }

  private int searchNearby(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null) {
      return SINGLE_SUCCESS;
    }
    Location location = player.getLocation();
    double radius = DoubleArgumentType.getDouble(context, "radius");
    int page =
        context.getNodes().stream().anyMatch(node -> node.getNode().getName().equals("page"))
            ? IntegerArgumentType.getInteger(context, "page")
            : 1;
    return search(
        context,
        new EchoQuery(
            null,
            null,
            null,
            location.getWorld().getUID(),
            location.getX(),
            location.getY(),
            location.getZ(),
            radius,
            null,
            null,
            page,
            config.investigationSearchPageSize(),
            EchoQuery.SortDirection.DESCENDING));
  }

  private int search(CommandContext<CommandSourceStack> context, EchoQuery query) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null || !ensureInvestigationEnabled(player)) {
      return SINGLE_SUCCESS;
    }
    if (investigationService.session(player.getUniqueId()).isEmpty()) {
      investigationService.start(player);
    }
    MessageUtil.send(player, config, "&7Searching stored echoes...");
    investigationService
        .search(player.getUniqueId(), query)
        .whenComplete(
            (result, throwable) ->
                plugin
                    .getServer()
                    .getScheduler()
                    .runTask(plugin, () -> handleSearch(player, result, throwable)));
    return SINGLE_SUCCESS;
  }

  private int select(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null) {
      return SINGLE_SUCCESS;
    }
    int index = IntegerArgumentType.getInteger(context, "index");
    if (!investigationService.select(player.getUniqueId(), index)) {
      MessageUtil.send(player, config, "&cNo visible echo exists at that selection index.");
      return SINGLE_SUCCESS;
    }
    Echo selected =
        investigationService
            .session(player.getUniqueId())
            .map(InvestigationSession::selectedEcho)
            .orElse(null);
    if (selected != null) {
      MessageUtil.send(
          player,
          config,
          "&7Selected &b" + selected.shortId() + "&7. Use &fdetails&7 or &freplay&7.");
    }
    return SINGLE_SUCCESS;
  }

  private int details(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    Echo selected = selected(player);
    if (selected != null) {
      sendDetails(player, selected, canSeeSensitive(player));
    }
    return SINGLE_SUCCESS;
  }

  private int replaySelected(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null) {
      return SINGLE_SUCCESS;
    }
    if (!investigationService.playSelected(player)) {
      MessageUtil.send(player, config, "&cSelect an echo with replay frames first.");
    }
    return SINGLE_SUCCESS;
  }

  private int replayContext(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null) {
      return SINGLE_SUCCESS;
    }
    MessageUtil.send(player, config, "&7Building bounded replay context...");
    investigationService
        .buildReplayDataset(player.getUniqueId())
        .whenComplete(
            (result, throwable) ->
                plugin
                    .getServer()
                    .getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          if (throwable != null
                              || result.status() != InvestigationService.SearchStatus.SUCCESS) {
                            MessageUtil.send(player, config, "&cCould not build replay context.");
                            return;
                          }
                          if (!investigationService.playDataset(player)) {
                            MessageUtil.send(
                                player, config, "&cNo replayable echoes were found in context.");
                          }
                        }));
    return SINGLE_SUCCESS;
  }

  private int pause(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player != null) {
      investigationService.pause(player.getUniqueId());
      MessageUtil.send(player, config, "&7Replay paused.");
    }
    return SINGLE_SUCCESS;
  }

  private int resume(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player != null) {
      investigationService.resume(player.getUniqueId());
      MessageUtil.send(player, config, "&7Replay resumed.");
    }
    return SINGLE_SUCCESS;
  }

  private int stop(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player != null) {
      investigationService.stopReplay(player.getUniqueId());
      MessageUtil.send(player, config, "&7Replay stopped and visuals removed.");
    }
    return SINGLE_SUCCESS;
  }

  private int speed(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null) {
      return SINGLE_SUCCESS;
    }
    double speed = DoubleArgumentType.getDouble(context, "speed");
    if (!investigationService.speed(player.getUniqueId(), speed)) {
      MessageUtil.send(player, config, "&cThat playback speed is not allowed by configuration.");
      return SINGLE_SUCCESS;
    }
    MessageUtil.send(player, config, "&7Replay speed set to &f" + speed + "x&7.");
    return SINGLE_SUCCESS;
  }

  private int next(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player != null) {
      investigationService.next(player);
    }
    return SINGLE_SUCCESS;
  }

  private int previous(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player != null) {
      investigationService.previous(player);
    }
    return SINGLE_SUCCESS;
  }

  private int teleportSelected(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    Echo selected = selected(player);
    if (selected != null) {
      teleportToEcho(player, selected);
    }
    return SINGLE_SUCCESS;
  }

  private int exit(CommandContext<CommandSourceStack> context) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player != null) {
      investigationService.exit(player.getUniqueId());
      MessageUtil.send(player, config, "&7Investigation session closed.");
    }
    return SINGLE_SUCCESS;
  }

  private void handleSearch(
      Player player, InvestigationService.SearchResult result, Throwable throwable) {
    if (throwable != null || result.status() == InvestigationService.SearchStatus.FAILED) {
      plugin
          .getLogger()
          .log(
              Level.WARNING,
              "Investigation search failed.",
              throwable == null ? result.throwable() : throwable);
      MessageUtil.send(player, config, "&cSearch failed. Check the server log for details.");
      return;
    }
    if (result.status() == InvestigationService.SearchStatus.STALE) {
      return;
    }
    if (result.status() == InvestigationService.SearchStatus.MISSING_SESSION) {
      MessageUtil.send(player, config, "&cStart an investigation session first.");
      return;
    }
    EchoQueryResult queryResult = result.result();
    if (queryResult.echoes().isEmpty()) {
      MessageUtil.send(player, config, "&7No stored echoes matched that search.");
      return;
    }
    MessageUtil.send(player, config, "&7Echo search page &f" + queryResult.query().page() + "&7:");
    int index = queryResult.firstDisplayIndex();
    for (Echo echo : queryResult.echoes()) {
      sendEchoLine(player, echo, index++);
    }
    if (queryResult.hasNextPage()) {
      MessageUtil.send(player, config, "&8More results are available on the next page.");
    }
  }

  private void sendEchoLine(CommandSender sender, Echo echo, int index) {
    String prefix = index > 0 ? "&8" + index + ". " : "&8- ";
    MessageUtil.send(
        sender,
        config,
        prefix
            + "&b"
            + echo.shortId()
            + " &7"
            + echo.type().name().toLowerCase(Locale.ROOT)
            + " &fof "
            + echo.victimName()
            + " &8"
            + formatTime(echo.createdAtMillis())
            + " &7"
            + echo.location().worldName()
            + " "
            + coords(echo.location()));
  }

  private void sendDetails(CommandSender sender, Echo echo, boolean sensitive) {
    MessageUtil.send(sender, config, "&7Echo &b" + echo.id());
    MessageUtil.send(
        sender,
        config,
        "&7Type: &f" + echo.type().name().toLowerCase(Locale.ROOT) + " &7Theme: &f" + echo.theme());
    MessageUtil.send(
        sender,
        config,
        "&7Victim: &f" + echo.victimName() + (sensitive ? " &8(" + echo.victimUuid() + ")" : ""));
    MessageUtil.send(
        sender,
        config,
        "&7Killer: &f"
            + (echo.killerName() == null ? "none" : echo.killerName())
            + (sensitive && echo.killerUuid() != null ? " &8(" + echo.killerUuid() + ")" : ""));
    MessageUtil.send(
        sender,
        config,
        "&7World: &f" + echo.location().worldName() + " &7XYZ: &f" + coords(echo.location()));
    MessageUtil.send(
        sender,
        config,
        "&7Created: &f"
            + formatTime(echo.createdAtMillis())
            + " &8("
            + echo.createdAtMillis()
            + ")");
    MessageUtil.send(sender, config, "&7Replay frames: &f" + echo.replayFrames().size());
    if (sensitive && !echo.metadata().isEmpty()) {
      MessageUtil.send(sender, config, "&7Metadata: &f" + echo.metadata());
    } else if (!echo.metadata().isEmpty()) {
      MessageUtil.send(
          sender, config, "&8Metadata hidden; requires echoes.admin.investigate.sensitive.");
    }
  }

  private Echo selected(Player player) {
    if (player == null) {
      return null;
    }
    Echo selected =
        investigationService
            .session(player.getUniqueId())
            .map(InvestigationSession::selectedEcho)
            .orElse(null);
    if (selected == null) {
      MessageUtil.send(player, config, "&cSelect an echo first.");
    }
    return selected;
  }

  private void teleportToEcho(Player player, Echo echo) {
    Location location = echo.location().toLocation();
    if (location == null || location.getWorld() == null) {
      MessageUtil.sendConfMsg(player, config, "messages.replay-missing-world");
      return;
    }
    Location safe = safeDestination(location);
    if (safe == null) {
      MessageUtil.send(player, config, "&cNo safe nearby teleport destination was found.");
      return;
    }
    player.teleport(safe);
    MessageUtil.send(player, config, "&7Teleported near echo &b" + echo.shortId() + "&7.");
  }

  private Location safeDestination(Location location) {
    World world = location.getWorld();
    if (world == null) {
      return null;
    }
    int search = config.investigationSafeTeleportSearchDistance();
    int baseX = location.getBlockX();
    int baseY = location.getBlockY();
    int baseZ = location.getBlockZ();
    for (int dy = 0; dy <= search; dy++) {
      Location candidate =
          new Location(
              world,
              baseX + 0.5D,
              baseY + dy,
              baseZ + 0.5D,
              location.getYaw(),
              location.getPitch());
      Block feet = world.getBlockAt(candidate);
      Block head = world.getBlockAt(baseX, baseY + dy + 1, baseZ);
      Block floor = world.getBlockAt(baseX, baseY + dy - 1, baseZ);
      if (feet.isPassable() && head.isPassable() && floor.getType().isSolid()) {
        return candidate;
      }
    }
    return null;
  }

  private Player requirePlayer(CommandSender sender) {
    if (sender instanceof Player player) {
      return player;
    }
    sender.sendMessage("Only players can use investigation sessions.");
    return null;
  }

  private boolean ensureInvestigationEnabled(CommandSender sender) {
    if (config.investigationEnabled()) {
      return true;
    }
    MessageUtil.send(sender, config, "&cInvestigation mode is disabled.");
    return false;
  }

  private boolean canSeeSensitive(CommandSender sender) {
    return sender.hasPermission("echoes.admin")
        || sender.hasPermission("echoes.admin.investigate.sensitive");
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

  private static String coords(EchoLocation location) {
    return round(location.x()) + ", " + round(location.y()) + ", " + round(location.z());
  }

  private static String round(double value) {
    return String.format(Locale.ROOT, "%.1f", value);
  }

  private static String formatTime(long millis) {
    return TIME_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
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

  private CompletableFuture<Suggestions> suggestTypes(SuggestionsBuilder builder) {
    for (EchoType type : EchoType.values()) {
      builder.suggest(type.name().toLowerCase(Locale.ROOT));
    }
    return builder.buildFuture();
  }

  private CompletableFuture<Suggestions> suggestSpeeds(SuggestionsBuilder builder) {
    for (Double speed : config.investigationAllowedPlaybackSpeeds()) {
      builder.suggest(String.valueOf(speed));
    }
    return builder.buildFuture();
  }

  private int landmarkList(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    List<Landmark> landmarks =
        landmarkService.allVisible(sender.hasPermission("echoes.admin.landmark.hidden"));
    if (landmarks.isEmpty()) {
      MessageUtil.send(sender, config, "&7No landmarks are recorded.");
      return SINGLE_SUCCESS;
    }
    MessageUtil.send(sender, config, "&7Landmarks:");
    landmarks.stream().limit(12).forEach(landmark -> sendLandmarkLine(sender, landmark));
    return SINGLE_SUCCESS;
  }

  private int landmarkCandidates(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    List<Landmark> candidates =
        landmarkService.allVisible(true).stream()
            .filter(landmark -> landmark.status() == LandmarkStatus.CANDIDATE)
            .toList();
    if (candidates.isEmpty()) {
      MessageUtil.send(sender, config, "&7No landmark candidates are waiting for review.");
      return SINGLE_SUCCESS;
    }
    candidates.forEach(landmark -> sendLandmarkLine(sender, landmark));
    return SINGLE_SUCCESS;
  }

  private int landmarkInfo(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    Landmark landmark = findLandmark(sender, StringArgumentType.getString(context, "id"));
    if (landmark == null) {
      return SINGLE_SUCCESS;
    }
    MessageUtil.send(
        sender, config, "&6" + landmark.displayName() + " &8(" + landmark.shortId() + ")");
    MessageUtil.send(
        sender, config, "&7Status: &f" + landmark.status().name().toLowerCase(Locale.ROOT));
    MessageUtil.send(sender, config, "&7Score: &f" + Math.round(landmark.significanceScore()));
    MessageUtil.send(sender, config, "&7Radius: &f" + round(landmark.radius()));
    MessageUtil.send(sender, config, "&7Summary: &f" + landmark.summary());
    MessageUtil.send(sender, config, "&7Lore: &f" + landmark.lore());
    return SINGLE_SUCCESS;
  }

  private int createLandmark(CommandContext<CommandSourceStack> context, LandmarkStatus status) {
    Player player = requirePlayer(context.getSource().getSender());
    if (player == null) {
      return SINGLE_SUCCESS;
    }
    double radius = DoubleArgumentType.getDouble(context, "radius");
    String name = StringArgumentType.getString(context, "name");
    landmarkService
        .createFromNearby(player, name, radius, status)
        .whenComplete(
            (landmark, throwable) ->
                plugin
                    .getServer()
                    .getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          if (throwable != null) {
                            plugin
                                .getLogger()
                                .log(Level.WARNING, "Could not create landmark.", throwable);
                            MessageUtil.send(player, config, "&cCould not create that landmark.");
                            return;
                          }
                          MessageUtil.send(
                              player,
                              config,
                              "&7Created "
                                  + landmark.status().name().toLowerCase(Locale.ROOT)
                                  + " landmark &6"
                                  + landmark.displayName()
                                  + "&7.");
                        }));
    return SINGLE_SUCCESS;
  }

  private int updateLandmarkStatus(
      CommandContext<CommandSourceStack> context, LandmarkStatus status) {
    CommandSender sender = context.getSource().getSender();
    Landmark landmark = findLandmark(sender, StringArgumentType.getString(context, "id"));
    if (landmark == null) {
      return SINGLE_SUCCESS;
    }
    landmarkService
        .updateStatus(landmark.id(), status)
        .whenComplete(
            (updated, throwable) ->
                plugin
                    .getServer()
                    .getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          if (throwable != null) {
                            MessageUtil.send(sender, config, "&cCould not update that landmark.");
                            return;
                          }
                          MessageUtil.send(
                              sender,
                              config,
                              "&7Landmark status is now &f"
                                  + updated.status().name().toLowerCase(Locale.ROOT)
                                  + "&7.");
                        }));
    return SINGLE_SUCCESS;
  }

  private int renameLandmark(CommandContext<CommandSourceStack> context) {
    CommandSender sender = context.getSource().getSender();
    Landmark landmark = findLandmark(sender, StringArgumentType.getString(context, "id"));
    if (landmark == null) {
      return SINGLE_SUCCESS;
    }
    String name = StringArgumentType.getString(context, "name");
    landmarkService
        .rename(landmark.id(), name)
        .whenComplete(
            (updated, throwable) ->
                plugin
                    .getServer()
                    .getScheduler()
                    .runTask(
                        plugin,
                        () -> {
                          if (throwable != null) {
                            MessageUtil.send(sender, config, "&cCould not rename that landmark.");
                            return;
                          }
                          MessageUtil.send(
                              sender,
                              config,
                              "&7Renamed landmark to &6" + updated.displayName() + "&7.");
                        }));
    return SINGLE_SUCCESS;
  }

  private Landmark findLandmark(CommandSender sender, String token) {
    Landmark landmark = landmarkService.find(token).orElse(null);
    if (landmark == null) {
      MessageUtil.send(sender, config, "&cNo landmark matched that id or name.");
    }
    return landmark;
  }

  private void sendLandmarkLine(CommandSender sender, Landmark landmark) {
    MessageUtil.send(
        sender,
        config,
        "&8- &6"
            + landmark.displayName()
            + " &8("
            + landmark.shortId()
            + ") &7"
            + landmark.status().name().toLowerCase(Locale.ROOT)
            + " &fscore "
            + Math.round(landmark.significanceScore()));
  }

  private CompletableFuture<Suggestions> suggestAllLandmarks(SuggestionsBuilder builder) {
    for (Landmark landmark : landmarkService.allVisible(true)) {
      builder.suggest(landmark.shortId());
      builder.suggest(landmark.displayName());
    }
    return builder.buildFuture();
  }

  private static EchoType parseType(String token) {
    try {
      return EchoType.valueOf(token.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }

  private static String echoId(CommandContext<CommandSourceStack> context) {
    return StringArgumentType.getString(context, "id");
  }

  private static boolean hasAdminPermission(CommandSourceStack source, String permission) {
    CommandSender sender = source.getSender();
    return sender.hasPermission("echoes.admin") || sender.hasPermission(permission);
  }
}
