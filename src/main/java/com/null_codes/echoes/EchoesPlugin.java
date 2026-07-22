package com.null_codes.echoes;

import com.null_codes.echoes.api.EchoesEchoApi;
import com.null_codes.echoes.api.EchoesHistoryApi;
import com.null_codes.echoes.api.EchoesLandmarkApi;
import com.null_codes.echoes.api.EchoesReplayApi;
import com.null_codes.echoes.command.AdminCommand;
import com.null_codes.echoes.command.EchoCommand;
import com.null_codes.echoes.command.HistoryAdminCommand;
import com.null_codes.echoes.command.HistoryCommand;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.db.DatabaseService;
import com.null_codes.echoes.history.CombatHistoryListener;
import com.null_codes.echoes.history.HistoryAmbientService;
import com.null_codes.echoes.history.HistoryCaptureListener;
import com.null_codes.echoes.history.HistoryRepository;
import com.null_codes.echoes.history.HistoryService;
import com.null_codes.echoes.investigation.InvestigationService;
import com.null_codes.echoes.landmark.HistoryLandmarkPromoter;
import com.null_codes.echoes.landmark.LandmarkService;
import com.null_codes.echoes.listener.DeathEchoListener;
import com.null_codes.echoes.listener.MilestoneEchoListener;
import com.null_codes.echoes.service.AmbientService;
import com.null_codes.echoes.service.DiscoveryService;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.service.ReplayPlaybackService;
import com.null_codes.echoes.service.ReplayRecorderService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class EchoesPlugin extends JavaPlugin {

  private EchoesConfig echoesConfig;
  private DatabaseService databaseService;
  private HistoryRepository historyRepository;
  private HistoryService historyService;
  private CombatHistoryListener combatHistoryListener;
  private HistoryAmbientService historyAmbientService;
  private HistoryLandmarkPromoter historyLandmarkPromoter;
  private ReplayRecorderService replayRecorderService;
  private EchoService echoService;
  private DiscoveryService discoveryService;
  private AmbientService ambientService;
  private ReplayPlaybackService replayPlaybackService;
  private InvestigationService investigationService;
  private LandmarkService landmarkService;

  @Override
  public void onEnable() {
    saveDefaultConfig();

    echoesConfig = new EchoesConfig(this);
    echoesConfig.reload();

    databaseService = new DatabaseService(this);
    databaseService.start(echoesConfig);
    historyRepository = new HistoryRepository(this);
    historyRepository.start(echoesConfig);

    replayRecorderService = new ReplayRecorderService(this, echoesConfig);
    discoveryService = new DiscoveryService(this, databaseService);
    replayPlaybackService = new ReplayPlaybackService(this, echoesConfig);
    echoService =
        new EchoService(
            this,
            echoesConfig,
            databaseService,
            replayRecorderService,
            discoveryService,
            replayPlaybackService);
    landmarkService = new LandmarkService(this, echoesConfig, databaseService, echoService);
    historyService = new HistoryService(this, historyRepository);
    combatHistoryListener = new CombatHistoryListener(this, historyService);
    historyAmbientService = new HistoryAmbientService(this, historyService);
    historyLandmarkPromoter = new HistoryLandmarkPromoter(this, historyService, landmarkService);
    investigationService =
        new InvestigationService(this, echoesConfig, databaseService, replayPlaybackService);
    ambientService =
        new AmbientService(this, echoesConfig, echoService, discoveryService, landmarkService);

    getServer().getPluginManager().registerEvents(replayRecorderService, this);
    getServer()
        .getPluginManager()
        .registerEvents(
            new DeathEchoListener(echoService, replayRecorderService, echoesConfig, getLogger()),
            this);
    getServer().getPluginManager().registerEvents(replayPlaybackService, this);
    getServer()
        .getPluginManager()
        .registerEvents(new MilestoneEchoListener(this, echoService, replayRecorderService), this);
    getServer().getPluginManager().registerEvents(investigationService, this);
    getServer().getPluginManager().registerEvents(new HistoryCaptureListener(historyService), this);
    getServer().getPluginManager().registerEvents(combatHistoryListener, this);
    getServer()
        .getServicesManager()
        .register(EchoesHistoryApi.class, historyService, this, ServicePriority.Normal);
    getServer()
        .getServicesManager()
        .register(EchoesEchoApi.class, echoService, this, ServicePriority.Normal);
    getServer()
        .getServicesManager()
        .register(EchoesReplayApi.class, replayPlaybackService, this, ServicePriority.Normal);
    getServer()
        .getServicesManager()
        .register(EchoesLandmarkApi.class, landmarkService, this, ServicePriority.Normal);

    discoveryService.loadFromStorage();
    echoService.loadFromStorage();
    landmarkService.loadFromStorage();
    echoService.startCleanupTask();
    replayRecorderService.start();
    ambientService.start();
    investigationService.startCleanupTask();
    historyService.start();
    combatHistoryListener.start();
    historyAmbientService.start();
    historyLandmarkPromoter.start();

    registerCommands();
  }

  @Override
  public void onDisable() {
    if (ambientService != null) {
      ambientService.stop();
    }
    if (investigationService != null) {
      investigationService.stopAll();
    }
    if (replayPlaybackService != null) {
      replayPlaybackService.stopAll();
    }
    if (replayRecorderService != null) {
      replayRecorderService.stop();
    }
    if (echoService != null) {
      echoService.clear();
    }
    if (historyLandmarkPromoter != null) {
      historyLandmarkPromoter.stop();
    }
    if (historyAmbientService != null) {
      historyAmbientService.stop();
    }
    if (combatHistoryListener != null) {
      combatHistoryListener.stop();
    }
    if (historyService != null) {
      historyService.shutdown();
    }
    if (historyRepository != null) {
      historyRepository.shutdown();
    }
    if (databaseService != null) {
      databaseService.shutdown();
    }
    getLogger()
        .info(
            "Echoes disabled: tasks stopped, replay sessions cleaned up, caches cleared, database closed.");
  }

  public void reloadEchoes() {
    reloadConfig();
    echoesConfig.reload();
    replayRecorderService.restart();
    ambientService.restart();
    echoService.startCleanupTask();
    echoService.purgeExpiredInMemory();
    historyService.restart();
    historyAmbientService.start();
    historyLandmarkPromoter.start();
  }

  public EchoesEchoApi echoApi() {
    return echoService;
  }

  public EchoesHistoryApi historyApi() {
    return historyService;
  }

  private void registerCommands() {
    EchoCommand echoCommand =
        new EchoCommand(
            echoesConfig, echoService, discoveryService, replayPlaybackService, landmarkService);
    HistoryCommand historyCommand = new HistoryCommand(this, echoesConfig, historyService);
    HistoryAdminCommand historyAdminCommand =
        new HistoryAdminCommand(this, echoesConfig, historyService);
    AdminCommand adminCommand =
        new AdminCommand(
            this,
            echoesConfig,
            echoService,
            investigationService,
            landmarkService,
            historyAdminCommand);
    getLifecycleManager()
        .registerEventHandler(
            LifecycleEvents.COMMANDS,
            event -> {
              event
                  .registrar()
                  .register(echoCommand.build().build(), "Discover and replay nearby echoes.");
              event
                  .registrar()
                  .register(
                      historyCommand.build().build(), "Search the world's persistent history.");
              event.registrar().register(adminCommand.build().build(), "Admin tools for Echoes.");
            });
  }
}
