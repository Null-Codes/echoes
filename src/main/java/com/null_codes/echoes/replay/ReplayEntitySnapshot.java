package com.null_codes.echoes.replay;

import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

public record ReplayEntitySnapshot(
    UUID entityId,
    EntityType entityType,
    UUID playerId,
    String playerName,
    double x,
    double y,
    double z,
    float yaw,
    float pitch,
    boolean sneaking,
    boolean sprinting,
    boolean swimming,
    double health,
    ItemStack mainHand,
    ItemStack offHand,
    ItemStack[] armor,
    double velocityX,
    double velocityY,
    double velocityZ) {

  public ReplayEntitySnapshot {
    if (entityId == null || entityType == null) {
      throw new IllegalArgumentException("Replay entity snapshots require an id and type");
    }
    playerName = playerName == null || playerName.isBlank() ? null : playerName;
    mainHand = cloneItem(mainHand);
    offHand = cloneItem(offHand);
    armor = cloneArmor(armor);
  }

  public static ReplayEntitySnapshot capture(Entity entity) {
    Location location = entity.getLocation();
    LivingEntity living = entity instanceof LivingEntity value ? value : null;
    Player player = entity instanceof Player value ? value : null;
    EntityEquipment equipment = living == null ? null : living.getEquipment();
    org.bukkit.util.Vector velocity = entity.getVelocity();
    return new ReplayEntitySnapshot(
        entity.getUniqueId(),
        entity.getType(),
        player == null ? null : player.getUniqueId(),
        player == null ? null : player.getName(),
        location.getX(),
        location.getY(),
        location.getZ(),
        location.getYaw(),
        location.getPitch(),
        entity.isSneaking(),
        player != null && player.isSprinting(),
        living != null && living.isSwimming(),
        living == null ? -1.0D : living.getHealth(),
        equipment == null ? null : equipment.getItemInMainHand(),
        equipment == null ? null : equipment.getItemInOffHand(),
        equipment == null ? null : equipment.getArmorContents(),
        velocity.getX(),
        velocity.getY(),
        velocity.getZ());
  }

  public boolean isPlayer() {
    return playerId != null;
  }

  public boolean isArrow() {
    return entityType == EntityType.ARROW || entityType == EntityType.SPECTRAL_ARROW;
  }

  public boolean isLiving() {
    return health >= 0.0D && entityType != EntityType.ARMOR_STAND;
  }

  @Override
  public ItemStack mainHand() {
    return cloneItem(mainHand);
  }

  @Override
  public ItemStack offHand() {
    return cloneItem(offHand);
  }

  @Override
  public ItemStack[] armor() {
    return cloneArmor(armor);
  }

  public ReplayEntitySnapshot copy() {
    return new ReplayEntitySnapshot(
        entityId,
        entityType,
        playerId,
        playerName,
        x,
        y,
        z,
        yaw,
        pitch,
        sneaking,
        sprinting,
        swimming,
        health,
        mainHand,
        offHand,
        armor,
        velocityX,
        velocityY,
        velocityZ);
  }

  private static ItemStack cloneItem(ItemStack item) {
    if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) {
      return null;
    }
    return item.clone();
  }

  private static ItemStack[] cloneArmor(ItemStack[] source) {
    ItemStack[] result = new ItemStack[4];
    if (source == null) {
      return result;
    }
    for (int index = 0; index < Math.min(source.length, result.length); index++) {
      result[index] = cloneItem(source[index]);
    }
    return result;
  }
}
