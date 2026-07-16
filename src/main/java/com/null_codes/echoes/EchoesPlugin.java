package com.null_codes.echoes;

import com.null_codes.echoes.command.AdminCommand;
import com.null_codes.echoes.command.EchoCommand;
import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.db.DatabaseService;
import com.null_codes.echoes.investigation.InvestigationService;
import com.null_codes.echoes.landmark.LandmarkService;
import com.null_codes.echoes.listener.DeathEchoListener;
import com.null_codes.echoes.service.AmbientService;
import com.null_codes.echoes.service.DiscoveryService;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.service.ReplayPlaybackService;
import com.null_codes.echoes.service.ReplayRecorderService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.java.JavaPlugin;

public final class EchoesPlugin extends JavaPlugin {

  private EchoesConfig echoesConfig;
  private DatabaseService databaseService;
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
    getServer().getPluginManager().registerEvents(investigationService, this);

    discoveryService.loadFromStorage();
    echoService.loadFromStorage();
    landmarkService.loadFromStorage();
    echoService.startCleanupTask();
    replayRecorderService.start();
    ambientService.start();
    investigationService.startCleanupTask();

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
  }

  private void registerCommands() {
    EchoCommand echoCommand =
        new EchoCommand(
            echoesConfig, echoService, discoveryService, replayPlaybackService, landmarkService);
    AdminCommand adminCommand =
        new AdminCommand(this, echoesConfig, echoService, investigationService, landmarkService);
    getLifecycleManager()
        .registerEventHandler(
            LifecycleEvents.COMMANDS,
            event -> {
              event
                  .registrar()
                  .register(echoCommand.build().build(), "Discover and replay nearby echoes.");
              event.registrar().register(adminCommand.build().build(), "Admin tools for Echoes.");
            });
  }
}
