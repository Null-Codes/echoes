package com.null_codes.echoes.util;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Mannequin;
import org.bukkit.plugin.java.JavaPlugin;

public final class MannequinProfileUtil {
  private static final ConcurrentMap<UUID, CompletableFuture<ResolvableProfile>> RESOLUTIONS =
      new ConcurrentHashMap<>();

  private MannequinProfileUtil() {}

  public static void apply(
      JavaPlugin plugin, Mannequin mannequin, UUID playerId, String playerName) {
    ResolvableProfile unresolved =
        ResolvableProfile.resolvableProfile().uuid(playerId).name(profileName(playerName)).build();
    mannequin.setProfile(unresolved);

    CompletableFuture<ResolvableProfile> resolution =
        RESOLUTIONS.computeIfAbsent(
            playerId,
            ignored ->
                unresolved
                    .resolve()
                    .thenApply(ResolvableProfile::resolvableProfile)
                    .whenComplete(
                        (profile, error) -> {
                          if (error != null) {
                            RESOLUTIONS.remove(playerId);
                          }
                        }));
    resolution
        .thenAccept(profile -> applyResolved(plugin, mannequin, profile))
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .log(
                      Level.FINE,
                      "Could not resolve mannequin skin for " + playerName + ".",
                      error);
              return null;
            });
  }

  private static void applyResolved(
      JavaPlugin plugin, Mannequin mannequin, ResolvableProfile profile) {
    if (!plugin.isEnabled()) {
      return;
    }
    Bukkit.getScheduler()
        .runTask(
            plugin,
            () -> {
              if (mannequin.isValid()) {
                mannequin.setProfile(profile);
              }
            });
  }

  private static String profileName(String name) {
    if (name == null || name.isBlank()) {
      return "Echo";
    }
    return name.length() <= 16 ? name : name.substring(0, 16);
  }
}
