package com.null_codes.echoes.service;

import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.util.MessageUtil;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class AmbientService {
    private final JavaPlugin plugin;
    private final EchoesConfig config;
    private final EchoService echoService;
    private final DiscoveryService discoveryService;
    private BukkitTask discoveryTask;
    private BukkitTask ambientTask;

    public AmbientService(JavaPlugin plugin, EchoesConfig config, EchoService echoService, DiscoveryService discoveryService) {
        this.plugin = plugin;
        this.config = config;
        this.echoService = echoService;
        this.discoveryService = discoveryService;
    }

    public void start() {
        stop();
        discoveryTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkDiscoveries, config.discoveryCheckIntervalTicks(), config.discoveryCheckIntervalTicks());
        ambientTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pulseAmbientEffects, config.ambientIntervalTicks(), config.ambientIntervalTicks());
    }

    public void restart() {
        start();
    }

    public void stop() {
        if (discoveryTask != null) {
            discoveryTask.cancel();
            discoveryTask = null;
        }
        if (ambientTask != null) {
            ambientTask.cancel();
            ambientTask = null;
        }
    }

    private void checkDiscoveries() {
        if (!config.discoveryEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.hasPermission("echoes.discover") || !discoveryService.discoveryEnabled(player) || !config.isWorldEnabled(player.getWorld())) {
                continue;
            }
            List<Echo> nearby = echoService.nearby(player.getLocation(), config.discoveryRadius(), 1);
            if (nearby.isEmpty()) {
                continue;
            }
            Echo echo = nearby.getFirst();
            if (!discoveryService.hasDiscovered(echo.id(), player.getUniqueId())) {
                discoveryService.markDiscovered(echo.id(), player);
                MessageUtil.sendConfMsg(player, config, "messages.discovery");
            }
        }
    }

    private void pulseAmbientEffects() {
        if (!config.ambientEnabled()) {
            return;
        }
        Particle particle = parseParticle(config.ambientParticle());
        Sound sound = parseSound(config.ambientSound());
        for (Echo echo : echoService.allEchoes()) {
            if (ThreadLocalRandom.current().nextDouble() > config.ambientChance()) {
                continue;
            }
            Location location = echo.location().toLocation();
            if (location == null || location.getWorld() == null || !config.isWorldEnabled(location.getWorld())) {
                continue;
            }
            if (!hasNearbyViewer(location)) {
                continue;
            }
            Location effectLocation = location.clone().add(0.0D, 0.25D, 0.0D);
            location.getWorld().spawnParticle(
                    particle,
                    effectLocation,
                    config.ambientParticleCount(),
                    0.45D,
                    0.25D,
                    0.45D,
                    0.01D
            );
            if (sound != null && ThreadLocalRandom.current().nextDouble() <= config.ambientSoundChance()) {
                location.getWorld().playSound(effectLocation, sound, config.ambientSoundVolume(), config.ambientSoundPitch());
            }
        }
    }

    private boolean hasNearbyViewer(Location location) {
        double radiusSquared = config.ambientRadius() * config.ambientRadius();
        for (Player player : location.getWorld().getPlayers()) {
            if (!player.hasPermission("echoes.discover") || !discoveryService.discoveryEnabled(player)) {
                continue;
            }
            if (player.getLocation().distanceSquared(location) <= radiusSquared) {
                return true;
            }
        }
        return false;
    }

    private Particle parseParticle(String configured) {
        try {
            return Registry.PARTICLE_TYPE.get(NamespacedKey.minecraft(configured));
        } catch (IllegalArgumentException exception) {
            return Particle.SOUL_FIRE_FLAME;
        }
    }

    private Sound parseSound(String configured) {
        if (configured == null || configured.isBlank()) {
            return null;
        }
        try {
            return Registry.SOUNDS.get(NamespacedKey.minecraft(configured));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}

