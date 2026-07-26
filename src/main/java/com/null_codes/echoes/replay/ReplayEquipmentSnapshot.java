package com.null_codes.echoes.replay;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.Arrays;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

public record ReplayEquipmentSnapshot(
    ItemStack helmet,
    ItemStack chestplate,
    ItemStack leggings,
    ItemStack boots,
    ItemStack mainHand,
    ItemStack offHand) {
  public static ReplayEquipmentSnapshot from(ReplayFrame frame) {
    ItemStack[] armor = frame.armor();
    return new ReplayEquipmentSnapshot(
        item(armor, 3),
        item(armor, 2),
        item(armor, 1),
        item(armor, 0),
        frame.mainHand(),
        frame.offHand());
  }

  public static ReplayEquipmentSnapshot from(ReplayEntitySnapshot entity) {
    ItemStack[] armor = entity.armor();
    return new ReplayEquipmentSnapshot(
        item(armor, 3),
        item(armor, 2),
        item(armor, 1),
        item(armor, 0),
        entity.mainHand(),
        entity.offHand());
  }

  public boolean differsFrom(ReplayEquipmentSnapshot other) {
    return other == null
        || !same(helmet, other.helmet)
        || !same(chestplate, other.chestplate)
        || !same(leggings, other.leggings)
        || !same(boots, other.boots)
        || !same(mainHand, other.mainHand)
        || !same(offHand, other.offHand);
  }

  public ItemStack[] armorContents() {
    return new ItemStack[] {clone(boots), clone(leggings), clone(chestplate), clone(helmet)};
  }

  @Override
  public @NotNull String toString() {
    return "ReplayEquipmentSnapshot{"
        + Arrays.toString(armorContents())
        + ", mainHand="
        + mainHand
        + ", offHand="
        + offHand
        + '}';
  }

  private static ItemStack item(ItemStack[] armor, int index) {
    return armor == null || index < 0 || index >= armor.length ? null : clone(armor[index]);
  }

  private static boolean same(ItemStack first, ItemStack second) {
    if (first == null || first.getType().isAir()) {
      return second == null || second.getType().isAir();
    }
    return first.isSimilar(second)
        && first.getAmount() == (second == null ? -1 : second.getAmount());
  }

  private static ItemStack clone(ItemStack item) {
    return item == null || item.getType().isAir() ? null : item.clone();
  }
}
