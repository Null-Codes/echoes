package com.null_codes.echoes.replay;

import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

public record ReplayItemDrop(ItemStack item, double velocityX, double velocityY, double velocityZ) {
  public ReplayItemDrop {
    if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) {
      throw new IllegalArgumentException("Dropped replay item must not be empty");
    }
    item = item.clone();
  }

  public static ReplayItemDrop capture(Item item) {
    Vector velocity = item.getVelocity();
    return new ReplayItemDrop(
        item.getItemStack(), velocity.getX(), velocity.getY(), velocity.getZ());
  }

  @Override
  public ItemStack item() {
    return item.clone();
  }

  public Vector velocity() {
    return new Vector(velocityX, velocityY, velocityZ);
  }

  public ReplayItemDrop copy() {
    return new ReplayItemDrop(item, velocityX, velocityY, velocityZ);
  }
}
