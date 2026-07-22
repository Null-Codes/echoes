package com.null_codes.echoes.util;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

@SuppressWarnings("UnstableApiUsage")
public final class MannequinProfileUtil {
  private static final ConcurrentMap<UUID, CompletableFuture<ResolvableProfile>> RESOLUTIONS =
      new ConcurrentHashMap<>();

  private MannequinProfileUtil() {}

  public static void apply(
      JavaPlugin plugin, Mannequin mannequin, UUID playerId, String playerName, Player viewer) {
    String resolvedName = profileName(playerName);
    Player onlinePlayer = Bukkit.getPlayer(playerId);
    PlayerProfile knownProfile =
        onlinePlayer == null
            ? Bukkit.getOfflinePlayer(playerId).getPlayerProfile()
            : onlinePlayer.getPlayerProfile();
    if (knownProfile.hasTextures()) {
      ResolvableProfile profile = ResolvableProfile.resolvableProfile(knownProfile);
      RESOLUTIONS.putIfAbsent(playerId, CompletableFuture.completedFuture(profile));
      mannequin.setProfile(profile);
      return;
    }

    ResolvableProfile unresolved =
        ResolvableProfile.resolvableProfile().uuid(playerId).name(resolvedName).build();
    mannequin.setProfile(unresolved);
    CompletableFuture<ResolvableProfile> resolution =
        RESOLUTIONS.computeIfAbsent(
            playerId,
            ignored ->
                resolveProfile(knownProfile, resolvedName)
                    .whenComplete(
                        (profile, error) -> {
                          if (error != null) {
                            RESOLUTIONS.remove(playerId);
                          }
                        }));
    if (resolution.isDone() && !resolution.isCompletedExceptionally()) {
      ResolvableProfile cached = resolution.getNow(null);
      if (cached != null) {
        mannequin.setProfile(cached);
        return;
      }
    }
    resolution
        .thenAccept(profile -> applyResolved(plugin, mannequin, profile, viewer))
        .exceptionally(
            error -> {
              plugin
                  .getLogger()
                  .log(
                      Level.WARNING,
                      "Could not resolve mannequin skin for " + playerName + ".",
                      error);
              return null;
            });
  }

  private static CompletableFuture<ResolvableProfile> resolveProfile(
      PlayerProfile idProfile, String playerName) {
    PlayerProfile nameProfile = Bukkit.createProfile(playerName);
    return idProfile
        .update()
        .thenCompose(
            updated ->
                updated.hasTextures()
                    ? CompletableFuture.completedFuture(updated)
                    : nameProfile.update())
        .thenApply(
            updated -> {
              if (!updated.hasTextures()) {
                throw new CompletionException(
                    new IllegalStateException("Resolved profile did not contain skin textures"));
              }
              return ResolvableProfile.resolvableProfile(updated);
            });
  }

  private static void applyResolved(
      JavaPlugin plugin, Mannequin mannequin, ResolvableProfile profile, Player viewer) {
    if (!plugin.isEnabled()) {
      return;
    }
    Bukkit.getScheduler()
        .runTask(
            plugin,
            () -> {
              if (!mannequin.isValid()) {
                return;
              }
              mannequin.setProfile(profile);
              if (viewer == null || !viewer.isOnline()) {
                return;
              }
              viewer.hideEntity(plugin, mannequin);
              Bukkit.getScheduler()
                  .runTask(
                      plugin,
                      () -> {
                        if (viewer.isOnline() && mannequin.isValid()) {
                          viewer.showEntity(plugin, mannequin);
                        }
                      });
            });
  }

  private static String profileName(String name) {
    if (name == null || name.isBlank()) {
      return "Echo";
    }
    return name.length() <= 16 ? name : name.substring(0, 16);
  }
}
