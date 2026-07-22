package com.null_codes.echoes.replay;

import com.null_codes.echoes.model.ReplayFrame;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;

public final class ReplayFrameCodec {
  private static final int VERSION = 1;
  private static final int MAX_FRAME_COUNT = 12_000;
  private static final int ARMOR_SLOTS = 4;
  private static final int MAX_DROPPED_ITEMS_PER_FRAME = 128;
  private static final int MAX_ITEM_BYTES = 1_048_576;

  private ReplayFrameCodec() {}

  public static byte[] serialize(List<ReplayFrame> frames) throws IOException {
    if (frames == null || frames.size() > MAX_FRAME_COUNT) {
      throw new IOException("Replay frame count exceeds " + MAX_FRAME_COUNT + ".");
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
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
        writeItem(out, frame.mainHand());
        writeItem(out, frame.offHand());
        ItemStack[] armor = frame.armor();
        for (int index = 0; index < ARMOR_SLOTS; index++) {
          writeItem(out, armor[index]);
        }
        List<ReplayItemDrop> droppedItems = frame.droppedItems();
        if (droppedItems.size() > MAX_DROPPED_ITEMS_PER_FRAME) {
          throw new IOException("Replay drop count exceeds " + MAX_DROPPED_ITEMS_PER_FRAME + ".");
        }
        out.writeInt(droppedItems.size());
        for (ReplayItemDrop drop : droppedItems) {
          writeItem(out, drop.item());
          out.writeDouble(drop.velocityX());
          out.writeDouble(drop.velocityY());
          out.writeDouble(drop.velocityZ());
        }
      }
    }
    return bytes.toByteArray();
  }

  public static List<ReplayFrame> deserialize(byte[] bytes) throws IOException {
    if (bytes == null || bytes.length == 0) {
      return List.of();
    }
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
      int version = in.readInt();
      if (version != VERSION) {
        throw new IOException(
            "Unsupported replay frame version "
                + version
                + "; unsupported pre-release replay data is not loaded.");
      }
      int size = boundedCount(in.readInt(), MAX_FRAME_COUNT, "Replay frame");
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
        ItemStack mainHand = readItem(in);
        ItemStack offHand = readItem(in);
        ItemStack[] armor = new ItemStack[ARMOR_SLOTS];
        for (int armorIndex = 0; armorIndex < ARMOR_SLOTS; armorIndex++) {
          armor[armorIndex] = readItem(in);
        }
        int dropCount = boundedCount(in.readInt(), MAX_DROPPED_ITEMS_PER_FRAME, "Replay drop");
        List<ReplayItemDrop> droppedItems = new ArrayList<>(dropCount);
        for (int dropIndex = 0; dropIndex < dropCount; dropIndex++) {
          droppedItems.add(
              new ReplayItemDrop(
                  readRequiredItem(in), in.readDouble(), in.readDouble(), in.readDouble()));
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
      if (in.available() != 0) {
        throw new IOException("Replay frame payload has trailing data.");
      }
      return frames;
    }
  }

  private static void writeItem(DataOutputStream out, ItemStack item) throws IOException {
    if (item == null || item.isEmpty()) {
      out.writeBoolean(false);
      return;
    }
    byte[] itemBytes = item.serializeAsBytes();
    if (itemBytes.length > MAX_ITEM_BYTES) {
      throw new IOException("Serialized item exceeds " + MAX_ITEM_BYTES + " bytes.");
    }
    out.writeBoolean(true);
    out.writeInt(itemBytes.length);
    out.write(itemBytes);
  }

  private static ItemStack readItem(DataInputStream in) throws IOException {
    if (!in.readBoolean()) {
      return null;
    }
    int length = boundedCount(in.readInt(), MAX_ITEM_BYTES, "Serialized item byte");
    byte[] itemBytes = in.readNBytes(length);
    if (itemBytes.length != length) {
      throw new IOException("Unexpected end of serialized item data.");
    }
    try {
      return ItemStack.deserializeBytes(itemBytes);
    } catch (RuntimeException exception) {
      throw new IOException("Invalid serialized item data.", exception);
    }
  }

  private static ItemStack readRequiredItem(DataInputStream in) throws IOException {
    ItemStack item = readItem(in);
    if (item == null || item.isEmpty()) {
      throw new IOException("Replay drop item must not be empty.");
    }
    return item;
  }

  private static int boundedCount(int value, int maximum, String label) throws IOException {
    if (value < 0 || value > maximum) {
      throw new IOException(label + " count is outside 0.." + maximum + ".");
    }
    return value;
  }

  private static void writeUuid(DataOutputStream out, UUID uuid) throws IOException {
    out.writeLong(uuid.getMostSignificantBits());
    out.writeLong(uuid.getLeastSignificantBits());
  }

  private static UUID readUuid(DataInputStream in) throws IOException {
    return new UUID(in.readLong(), in.readLong());
  }
}
