package com.null_codes.echoes.model;

import com.null_codes.echoes.replay.ReplayAction;
import com.null_codes.echoes.replay.ReplayEntitySnapshot;
import com.null_codes.echoes.replay.ReplayItemDrop;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.NotNull;

public record ReplayFrame(
    UUID worldId,
    String worldName,
    double x,
    double y,
    double z,
    float yaw,
    float pitch,
    boolean sneaking,
    boolean sprinting,
    double health,
    ItemStack mainHand,
    ItemStack offHand,
    ItemStack[] armor,
    List<ReplayItemDrop> droppedItems,
    long recordedTick,
    List<ReplayEntitySnapshot> entities,
    List<ReplayAction> actions) {

  public ReplayFrame {
    mainHand = cloneItem(mainHand);
    offHand = cloneItem(offHand);
    armor = cloneArmor(armor);
    droppedItems =
        droppedItems == null ? List.of() : droppedItems.stream().map(ReplayItemDrop::copy).toList();
    if (recordedTick < 0L) {
      throw new IllegalArgumentException("recordedTick must not be negative");
    }
    entities =
        entities == null ? List.of() : entities.stream().map(ReplayEntitySnapshot::copy).toList();
    actions = actions == null ? List.of() : List.copyOf(actions);
  }

  public ReplayFrame(
      UUID worldId,
      String worldName,
      double x,
      double y,
      double z,
      float yaw,
      float pitch,
      boolean sneaking,
      boolean sprinting,
      double health,
      ItemStack mainHand,
      ItemStack offHand,
      ItemStack[] armor) {
    this(
        worldId, worldName, x, y, z, yaw, pitch, sneaking, sprinting, health, mainHand, offHand,
        armor, List.of(), 0L, List.of(), List.of());
  }

  public ReplayFrame(
      UUID worldId,
      String worldName,
      double x,
      double y,
      double z,
      float yaw,
      float pitch,
      boolean sneaking,
      boolean sprinting,
      double health,
      ItemStack mainHand,
      ItemStack offHand,
      ItemStack[] armor,
      List<ReplayItemDrop> droppedItems) {
    this(
        worldId,
        worldName,
        x,
        y,
        z,
        yaw,
        pitch,
        sneaking,
        sprinting,
        health,
        mainHand,
        offHand,
        armor,
        droppedItems,
        0L,
        List.of(),
        List.of());
  }

  public static ReplayFrame capture(Player player) {
    return capture(player, 0L, List.of(), List.of(), List.of());
  }

  public static ReplayFrame capture(Player player, List<ReplayItemDrop> droppedItems) {
    return capture(player, 0L, List.of(), List.of(), droppedItems);
  }

  public static ReplayFrame capture(
      Player player,
      long recordedTick,
      List<ReplayEntitySnapshot> entities,
      List<ReplayAction> actions,
      List<ReplayItemDrop> droppedItems) {
    Location location = player.getLocation();
    World world = location.getWorld();
    PlayerInventory inventory = player.getInventory();
    return new ReplayFrame(
        world.getUID(),
        world.getName(),
        location.getX(),
        location.getY(),
        location.getZ(),
        location.getYaw(),
        location.getPitch(),
        player.isSneaking(),
        player.isSprinting(),
        player.getHealth(),
        inventory.getItemInMainHand(),
        inventory.getItemInOffHand(),
        inventory.getArmorContents(),
        droppedItems,
        recordedTick,
        entities,
        actions);
  }

  public Location toLocation() {
    World world = Bukkit.getWorld(worldId);
    if (world == null) {
      world = Bukkit.getWorld(worldName);
    }
    if (world == null) {
      return null;
    }
    return new Location(world, x, y, z, yaw, pitch);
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

  @Override
  public List<ReplayItemDrop> droppedItems() {
    return droppedItems.stream().map(ReplayItemDrop::copy).toList();
  }

  @Override
  public List<ReplayEntitySnapshot> entities() {
    return entities.stream().map(ReplayEntitySnapshot::copy).toList();
  }

  public ReplayFrame copy() {
    return new ReplayFrame(
        worldId,
        worldName,
        x,
        y,
        z,
        yaw,
        pitch,
        sneaking,
        sprinting,
        health,
        mainHand,
        offHand,
        armor,
        droppedItems,
        recordedTick,
        entities,
        actions);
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

  @Override
  public @NotNull String toString() {
    return "ReplayFrame{"
        + "worldName='"
        + worldName
        + "'"
        + ", x="
        + x
        + ", y="
        + y
        + ", z="
        + z
        + ", yaw="
        + yaw
        + ", pitch="
        + pitch
        + ", sneaking="
        + sneaking
        + ", sprinting="
        + sprinting
        + ", health="
        + health
        + ", armor="
        + Arrays.toString(armor)
        + ", droppedItems="
        + droppedItems
        + ", recordedTick="
        + recordedTick
        + ", entities="
        + entities.size()
        + ", actions="
        + actions
        + '}';
  }
}
