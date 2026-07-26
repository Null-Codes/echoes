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
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;

public final class ReplayFrameCodec {
  private static final int VERSION = 1;
  private static final int MAX_FRAME_COUNT = 12_000;
  private static final int ARMOR_SLOTS = 4;
  private static final int MAX_DROPPED_ITEMS_PER_FRAME = 128;
  private static final int MAX_ENTITIES_PER_FRAME = 64;
  private static final int MAX_ACTIONS_PER_FRAME = 128;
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
        out.writeLong(frame.recordedTick());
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
        for (ItemStack armor : frame.armor()) {
          writeItem(out, armor);
        }
        writeDrops(out, frame.droppedItems());
        writeEntities(out, frame.entities());
        writeActions(out, frame.actions());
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
        throw new IOException("Unsupported replay frame version " + version + ".");
      }
      int size = boundedCount(in.readInt(), MAX_FRAME_COUNT, "Replay frame");
      List<ReplayFrame> frames = new ArrayList<>(size);
      for (int index = 0; index < size; index++) {
        long recordedTick = in.readLong();
        if (recordedTick < 0L) {
          throw new IOException("Recorded tick must not be negative.");
        }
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
        List<ReplayItemDrop> droppedItems = readDrops(in);
        List<ReplayEntitySnapshot> entities = readEntities(in);
        List<ReplayAction> actions = readActions(in);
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
                droppedItems,
                recordedTick,
                entities,
                actions));
      }
      if (in.available() != 0) {
        throw new IOException("Replay frame payload has trailing data.");
      }
      return frames;
    }
  }

  private static void writeDrops(DataOutputStream out, List<ReplayItemDrop> drops)
      throws IOException {
    boundedWriteCount(drops.size(), MAX_DROPPED_ITEMS_PER_FRAME, "Replay drop");
    out.writeInt(drops.size());
    for (ReplayItemDrop drop : drops) {
      writeItem(out, drop.item());
      out.writeDouble(drop.velocityX());
      out.writeDouble(drop.velocityY());
      out.writeDouble(drop.velocityZ());
    }
  }

  private static List<ReplayItemDrop> readDrops(DataInputStream in) throws IOException {
    int size = boundedCount(in.readInt(), MAX_DROPPED_ITEMS_PER_FRAME, "Replay drop");
    List<ReplayItemDrop> drops = new ArrayList<>(size);
    for (int index = 0; index < size; index++) {
      drops.add(
          new ReplayItemDrop(
              readRequiredItem(in), in.readDouble(), in.readDouble(), in.readDouble()));
    }
    return drops;
  }

  private static void writeEntities(DataOutputStream out, List<ReplayEntitySnapshot> entities)
      throws IOException {
    boundedWriteCount(entities.size(), MAX_ENTITIES_PER_FRAME, "Replay entity");
    out.writeInt(entities.size());
    for (ReplayEntitySnapshot entity : entities) {
      writeUuid(out, entity.entityId());
      out.writeUTF(entity.entityType().name());
      writeNullableUuid(out, entity.playerId());
      writeNullableString(out, entity.playerName());
      out.writeDouble(entity.x());
      out.writeDouble(entity.y());
      out.writeDouble(entity.z());
      out.writeFloat(entity.yaw());
      out.writeFloat(entity.pitch());
      out.writeBoolean(entity.sneaking());
      out.writeBoolean(entity.sprinting());
      out.writeBoolean(entity.swimming());
      out.writeDouble(entity.health());
      writeItem(out, entity.mainHand());
      writeItem(out, entity.offHand());
      for (ItemStack armor : entity.armor()) {
        writeItem(out, armor);
      }
      out.writeDouble(entity.velocityX());
      out.writeDouble(entity.velocityY());
      out.writeDouble(entity.velocityZ());
    }
  }

  private static List<ReplayEntitySnapshot> readEntities(DataInputStream in) throws IOException {
    int size = boundedCount(in.readInt(), MAX_ENTITIES_PER_FRAME, "Replay entity");
    List<ReplayEntitySnapshot> entities = new ArrayList<>(size);
    for (int index = 0; index < size; index++) {
      UUID entityId = readUuid(in);
      EntityType entityType;
      try {
        entityType = EntityType.valueOf(in.readUTF());
      } catch (IllegalArgumentException exception) {
        throw new IOException("Unknown replay entity type.", exception);
      }
      UUID playerId = readNullableUuid(in);
      String playerName = readNullableString(in);
      double x = in.readDouble();
      double y = in.readDouble();
      double z = in.readDouble();
      float yaw = in.readFloat();
      float pitch = in.readFloat();
      boolean sneaking = in.readBoolean();
      boolean sprinting = in.readBoolean();
      boolean swimming = in.readBoolean();
      double health = in.readDouble();
      ItemStack mainHand = readItem(in);
      ItemStack offHand = readItem(in);
      ItemStack[] armor = new ItemStack[ARMOR_SLOTS];
      for (int armorIndex = 0; armorIndex < ARMOR_SLOTS; armorIndex++) {
        armor[armorIndex] = readItem(in);
      }
      entities.add(
          new ReplayEntitySnapshot(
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
              in.readDouble(),
              in.readDouble(),
              in.readDouble()));
    }
    return entities;
  }

  private static void writeActions(DataOutputStream out, List<ReplayAction> actions)
      throws IOException {
    boundedWriteCount(actions.size(), MAX_ACTIONS_PER_FRAME, "Replay action");
    out.writeInt(actions.size());
    for (ReplayAction action : actions) {
      out.writeLong(action.recordedTick());
      out.writeUTF(action.type().name());
      writeUuid(out, action.actorEntityId());
      writeNullableUuid(out, action.targetEntityId());
    }
  }

  private static List<ReplayAction> readActions(DataInputStream in) throws IOException {
    int size = boundedCount(in.readInt(), MAX_ACTIONS_PER_FRAME, "Replay action");
    List<ReplayAction> actions = new ArrayList<>(size);
    for (int index = 0; index < size; index++) {
      long tick = in.readLong();
      ReplayActionType type;
      try {
        type = ReplayActionType.valueOf(in.readUTF());
      } catch (IllegalArgumentException exception) {
        throw new IOException("Unknown replay action type.", exception);
      }
      try {
        actions.add(new ReplayAction(tick, type, readUuid(in), readNullableUuid(in)));
      } catch (IllegalArgumentException exception) {
        throw new IOException("Invalid replay action.", exception);
      }
    }
    return actions;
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

  private static void boundedWriteCount(int value, int maximum, String label) throws IOException {
    if (value > maximum) {
      throw new IOException(label + " count exceeds " + maximum + ".");
    }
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

  private static void writeNullableUuid(DataOutputStream out, UUID uuid) throws IOException {
    out.writeBoolean(uuid != null);
    if (uuid != null) {
      writeUuid(out, uuid);
    }
  }

  private static UUID readNullableUuid(DataInputStream in) throws IOException {
    return in.readBoolean() ? readUuid(in) : null;
  }

  private static void writeNullableString(DataOutputStream out, String value) throws IOException {
    out.writeBoolean(value != null);
    if (value != null) {
      out.writeUTF(value);
    }
  }

  private static String readNullableString(DataInputStream in) throws IOException {
    return in.readBoolean() ? in.readUTF() : null;
  }
}
