package com.null_codes.echoes.replay;

import com.null_codes.echoes.model.ReplayFrame;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

public final class ReplayFrameCodec {
  private static final int VERSION = 2;

  private ReplayFrameCodec() {}

  public static byte[] serialize(List<ReplayFrame> frames) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(bytes)) {
      out.writeInt(VERSION);
      out.writeInt(frames.size());
      for (ReplayFrame frame : frames) {
        writeUuid(out, frame.worldId());
        out.writeUTF(frame.worldName());
        out.writeDouble(frame.x());
        out.writeDouble(frame.y());
        out.writeDouble(frame.z());
        out.writeFloat(frame.yaw());
        out.writeFloat(frame.pitch());
        out.writeBoolean(frame.sneaking());
        out.writeBoolean(frame.sprinting());
        out.writeDouble(frame.health());
        out.writeObject(frame.mainHand());
        out.writeObject(frame.offHand());
        ItemStack[] armor = frame.armor();
        out.writeInt(armor.length);
        for (ItemStack item : armor) {
          out.writeObject(item);
        }
        List<ReplayItemDrop> droppedItems = frame.droppedItems();
        out.writeInt(droppedItems.size());
        for (ReplayItemDrop drop : droppedItems) {
          out.writeObject(drop.item());
          out.writeDouble(drop.velocityX());
          out.writeDouble(drop.velocityY());
          out.writeDouble(drop.velocityZ());
        }
      }
    }
    return bytes.toByteArray();
  }

  public static List<ReplayFrame> deserialize(byte[] bytes)
      throws IOException, ClassNotFoundException {
    if (bytes == null || bytes.length == 0) {
      return List.of();
    }
    try (BukkitObjectInputStream in =
        new BukkitObjectInputStream(new ByteArrayInputStream(bytes))) {
      int version = in.readInt();
      if (version < 1 || version > VERSION) {
        throw new IOException("Unsupported replay frame version " + version);
      }
      int size = in.readInt();
      List<ReplayFrame> frames = new ArrayList<>(size);
      for (int index = 0; index < size; index++) {
        UUID worldId = readUuid(in);
        String worldName = in.readUTF();
        double x = in.readDouble();
        double y = in.readDouble();
        double z = in.readDouble();
        float yaw = in.readFloat();
        float pitch = in.readFloat();
        boolean sneaking = in.readBoolean();
        boolean sprinting = in.readBoolean();
        double health = in.readDouble();
        ItemStack mainHand = (ItemStack) in.readObject();
        ItemStack offHand = (ItemStack) in.readObject();
        int armorLength = in.readInt();
        ItemStack[] armor = new ItemStack[armorLength];
        for (int armorIndex = 0; armorIndex < armorLength; armorIndex++) {
          armor[armorIndex] = (ItemStack) in.readObject();
        }
        List<ReplayItemDrop> droppedItems = new ArrayList<>();
        if (version >= 2) {
          int dropCount = in.readInt();
          for (int dropIndex = 0; dropIndex < dropCount; dropIndex++) {
            droppedItems.add(
                new ReplayItemDrop(
                    (ItemStack) in.readObject(),
                    in.readDouble(),
                    in.readDouble(),
                    in.readDouble()));
          }
        }
        frames.add(
            new ReplayFrame(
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
                droppedItems));
      }
      return frames;
    }
  }

  private static void writeUuid(BukkitObjectOutputStream out, UUID uuid) throws IOException {
    out.writeLong(uuid.getMostSignificantBits());
    out.writeLong(uuid.getLeastSignificantBits());
  }

  private static UUID readUuid(BukkitObjectInputStream in) throws IOException {
    return new UUID(in.readLong(), in.readLong());
  }
}
