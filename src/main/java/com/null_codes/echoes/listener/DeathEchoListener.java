package com.null_codes.echoes.listener;

import com.null_codes.echoes.config.EchoesConfig;
import com.null_codes.echoes.lifecycle.EchoCreationRequest;
import com.null_codes.echoes.lifecycle.EchoCreationSource;
import com.null_codes.echoes.lifecycle.EchoCreationStatus;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import com.null_codes.echoes.model.ReplayFrame;
import com.null_codes.echoes.service.EchoService;
import com.null_codes.echoes.service.ReplayRecorderService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.projectiles.ProjectileSource;

public final class DeathEchoListener implements Listener {
    private final EchoService echoService;
    private final ReplayRecorderService recorderService;
    private final EchoesConfig config;
    private final Logger logger;
    private final Map<UUID, RecentPlayerDamage> recentPlayerDamage = new ConcurrentHashMap<>();

    public DeathEchoListener(EchoService echoService, ReplayRecorderService recorderService, EchoesConfig config, Logger logger) {
        this.echoService = echoService;
        this.recorderService = recorderService;
        this.config = config;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        ResponsiblePlayer responsible = responsiblePlayer(event.getDamager());
        if (responsible == null) {
            return;
        }
        recentPlayerDamage.put(victim.getUniqueId(), new RecentPlayerDamage(
                responsible.playerUuid(),
                responsible.playerName(),
                System.currentTimeMillis(),
                event.getCause().name(),
                event.getDamager().getType().name(),
                responsible.weaponMaterial()
        ));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Location location = victim.getLocation();
        EntityDamageEvent lastDamage = victim.getLastDamageCause();
        Map<String, String> metadata = new HashMap<>();
        metadata.put("world_name", location.getWorld() == null ? "unknown" : location.getWorld().getName());
        metadata.put("victim_health_before_final_damage", String.valueOf(Math.max(0.0D, victim.getHealth())));
        if (lastDamage != null) {
            metadata.put("damage_cause", lastDamage.getCause().name());
        }

        metadata.put("biome", location.getBlock().getBiome().key().value());

        if (victim.hasPermission("echoes.exempt.creation")) {
            metadata.put("player_exempt", "true");
        }

        Classification classification = classify(victim, lastDamage, metadata);
        List<ReplayFrame> frames = new ArrayList<>(recorderService.copyBuffer(victim.getUniqueId()));
        if (frames.isEmpty()) {
            frames.add(ReplayFrame.capture(victim));
        }

        EchoCreationRequest request = new EchoCreationRequest(
                classification.type(),
                EchoLocation.from(location),
                victim.getUniqueId(),
                victim.getName(),
                classification.killerUuid(),
                classification.killerName(),
                lastDamage == null ? null : lastDamage.getCause().name(),
                "death",
                frames,
                metadata,
                "death",
                null,
                false,
                EchoCreationSource.DEATH_EVENT
        );
        echoService.create(request).whenComplete((result, throwable) -> {
            if (throwable != null) {
                logger.log(Level.SEVERE, "Death Echo creation failed for " + victim.getUniqueId() + ".", throwable);
                return;
            }
            if (result.status() == EchoCreationStatus.PERSISTENCE_FAILED || result.status() == EchoCreationStatus.INTERNAL_ERROR) {
                logger.warning("Death Echo creation failed for " + victim.getUniqueId() + ": " + result.diagnostic());
            }
        });
    }

    private Classification classify(Player victim, EntityDamageEvent lastDamage, Map<String, String> metadata) {
        Player bukkitKiller = victim.getKiller();
        if (bukkitKiller != null) {
            metadata.put("killer_entity_type", "PLAYER");
            metadata.put("weapon_material", bukkitKiller.getInventory().getItemInMainHand().getType().name());
            return new Classification(EchoType.PVP_DEATH, bukkitKiller.getUniqueId(), bukkitKiller.getName());
        }
        if (lastDamage instanceof EntityDamageByEntityEvent entityDamage) {
            ResponsiblePlayer responsible = responsiblePlayer(entityDamage.getDamager());
            if (responsible != null) {
                metadata.put("killer_entity_type", entityDamage.getDamager().getType().name());
                metadata.put("weapon_material", responsible.weaponMaterial());
                if (entityDamage.getDamager() instanceof Projectile projectile) {
                    metadata.put("projectile_type", projectile.getType().name());
                }
                return new Classification(EchoType.PVP_DEATH, responsible.playerUuid(), responsible.playerName());
            }
            metadata.put("killer_entity_type", entityDamage.getDamager().getType().name());
            return new Classification(EchoType.PVE_DEATH, null, entityDamage.getDamager().getName());
        }
        RecentPlayerDamage recent = recentPlayerDamage.get(victim.getUniqueId());
        if (recent != null && System.currentTimeMillis() - recent.timestampMillis() <= config.pvpAttributionSeconds() * 1000L) {
            metadata.put("killer_entity_type", recent.killerEntityType());
            metadata.put("weapon_material", recent.weaponMaterial());
            metadata.put("pvp_attribution", "recent_damage");
            metadata.put("pvp_attribution_cause", recent.damageCause());
            return new Classification(EchoType.PVP_DEATH, recent.playerUuid(), recent.playerName());
        }
        recentPlayerDamage.remove(victim.getUniqueId());
        return new Classification(EchoType.ENVIRONMENTAL_DEATH, null, null);
    }

    private ResponsiblePlayer responsiblePlayer(Entity damager) {
        if (damager instanceof Player player) {
            return new ResponsiblePlayer(player.getUniqueId(), player.getName(), player.getInventory().getItemInMainHand().getType().name());
        }
        if (damager instanceof Projectile projectile) {
            ProjectileSource source = projectile.getShooter();
            if (source instanceof Player player) {
                return new ResponsiblePlayer(player.getUniqueId(), player.getName(), player.getInventory().getItemInMainHand().getType().name());
            }
        }
        if (damager instanceof Tameable tameable) {
            AnimalTamer owner = tameable.getOwner();
            if (owner != null) {
                return new ResponsiblePlayer(owner.getUniqueId(), owner.getName(), "TAMEABLE");
            }
        }
        return null;
    }

    private record Classification(EchoType type, UUID killerUuid, String killerName) {
    }

    private record ResponsiblePlayer(UUID playerUuid, String playerName, String weaponMaterial) {
    }

    private record RecentPlayerDamage(UUID playerUuid, String playerName, long timestampMillis,
                                      String damageCause, String killerEntityType, String weaponMaterial) {
    }
}