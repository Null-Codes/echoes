package com.null_codes.echoes.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.null_codes.echoes.model.ReplayFrame;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

class ReplayFrameCodecTest {
  @Test
  void roundTripsReplayFrames() throws Exception {
    ReplayFrame frame =
        new ReplayFrame(
            UUID.randomUUID(),
            "world",
            1.25D,
            64.0D,
            -2.5D,
            45.0F,
            12.0F,
            true,
            false,
            17.5D,
            null,
            null,
            null);

    List<ReplayFrame> decoded =
        ReplayFrameCodec.deserialize(ReplayFrameCodec.serialize(List.of(frame)));

    assertEquals(1, decoded.size());
    assertEquals(frame.worldId(), decoded.getFirst().worldId());
    assertEquals(frame.worldName(), decoded.getFirst().worldName());
    assertEquals(frame.x(), decoded.getFirst().x());
    assertEquals(frame.z(), decoded.getFirst().z());
    assertEquals(frame.sneaking(), decoded.getFirst().sneaking());
    assertEquals(frame.health(), decoded.getFirst().health());
    assertEquals(List.of(), decoded.getFirst().droppedItems());
  }

  @Test
  void roundTripsTimedEntitiesAndActions() throws Exception {
    UUID entityId = UUID.randomUUID();
    ReplayEntitySnapshot entity =
        new ReplayEntitySnapshot(
            entityId,
            EntityType.ZOMBIE,
            null,
            null,
            3.0D,
            65.0D,
            4.0D,
            90.0F,
            5.0F,
            false,
            false,
            false,
            12.0D,
            null,
            null,
            null,
            0.1D,
            0.0D,
            -0.2D);
    ReplayAction action =
        new ReplayAction(25L, ReplayActionType.DAMAGE, entityId, UUID.randomUUID());
    ReplayFrame frame =
        new ReplayFrame(
            UUID.randomUUID(),
            "world",
            1.0D,
            64.0D,
            2.0D,
            0.0F,
            0.0F,
            false,
            false,
            20.0D,
            null,
            null,
            null,
            List.of(),
            25L,
            List.of(entity),
            List.of(action));

    ReplayFrame decoded =
        ReplayFrameCodec.deserialize(ReplayFrameCodec.serialize(List.of(frame))).getFirst();

    assertEquals(25L, decoded.recordedTick());
    assertEquals(EntityType.ZOMBIE, decoded.entities().getFirst().entityType());
    assertEquals(entityId, decoded.entities().getFirst().entityId());
    assertEquals(action, decoded.actions().getFirst());
  }

  @Test
  void roundTripsEmptyFrameList() throws Exception {
    assertEquals(List.of(), ReplayFrameCodec.deserialize(ReplayFrameCodec.serialize(List.of())));
  }

  @Test
  void rejectsCorruptAndPreReleaseHeaders() throws Exception {
    assertThrows(IOException.class, () -> ReplayFrameCodec.deserialize(new byte[] {1, 2, 3}));
    assertThrows(IOException.class, () -> ReplayFrameCodec.deserialize(header(2, 0)));
  }

  @Test
  void rejectsExcessiveFrameCountBeforeAllocation() throws Exception {
    assertThrows(IOException.class, () -> ReplayFrameCodec.deserialize(header(1, 12_001)));
  }

  @Test
  void rejectsTrailingData() throws Exception {
    byte[] valid = ReplayFrameCodec.serialize(List.of());
    byte[] trailing = java.util.Arrays.copyOf(valid, valid.length + 1);
    assertThrows(IOException.class, () -> ReplayFrameCodec.deserialize(trailing));
  }

  @Test
  void rejectsOversizedItemAndDropPayloads() throws Exception {
    assertThrows(
        IOException.class, () -> ReplayFrameCodec.deserialize(frameWithItemLength(1_048_577)));
    assertThrows(IOException.class, () -> ReplayFrameCodec.deserialize(frameWithDropCount(129)));
  }

  private static byte[] header(int version, int frameCount) throws IOException {
    try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeInt(version);
      out.writeInt(frameCount);
      return bytes.toByteArray();
    }
  }

  private static byte[] frameWithItemLength(int itemLength) throws IOException {
    try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes)) {
      writeFramePrefix(out);
      out.writeBoolean(true);
      out.writeInt(itemLength);
      return bytes.toByteArray();
    }
  }

  private static byte[] frameWithDropCount(int dropCount) throws IOException {
    try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes)) {
      writeFramePrefix(out);
      for (int index = 0; index < 6; index++) {
        out.writeBoolean(false);
      }
      out.writeInt(dropCount);
      return bytes.toByteArray();
    }
  }

  private static void writeFramePrefix(DataOutputStream out) throws IOException {
    out.writeInt(1);
    out.writeInt(1);
    out.writeLong(0L);
    out.writeLong(0L);
    out.writeLong(0L);
    out.writeUTF("world");
    out.writeDouble(0D);
    out.writeDouble(0D);
    out.writeDouble(0D);
    out.writeFloat(0F);
    out.writeFloat(0F);
    out.writeBoolean(false);
    out.writeBoolean(false);
    out.writeDouble(20D);
  }
}
