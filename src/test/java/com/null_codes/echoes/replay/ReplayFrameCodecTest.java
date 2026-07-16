package com.null_codes.echoes.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.null_codes.echoes.model.ReplayFrame;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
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
  void roundTripsEmptyFrameList() throws Exception {
    assertEquals(List.of(), ReplayFrameCodec.deserialize(ReplayFrameCodec.serialize(List.of())));
  }

  @Test
  void corruptDataFailsClearly() {
    assertThrows(IOException.class, () -> ReplayFrameCodec.deserialize(new byte[] {1, 2, 3}));
  }
}
