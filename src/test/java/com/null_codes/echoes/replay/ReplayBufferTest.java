package com.null_codes.echoes.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReplayBufferTest {
  @Test
  void preservesOrderAndEnforcesCapacity() {
    ReplayBuffer buffer = new ReplayBuffer(3);
    buffer.add(frame(1));
    buffer.add(frame(2));
    buffer.add(frame(3));
    buffer.add(frame(4));

    List<ReplayFrame> snapshot = buffer.snapshot();

    assertEquals(3, snapshot.size());
    assertEquals(2.0D, snapshot.get(0).x());
    assertEquals(3.0D, snapshot.get(1).x());
    assertEquals(4.0D, snapshot.get(2).x());
  }

  @Test
  void handlesCapacityOne() {
    ReplayBuffer buffer = new ReplayBuffer(1);
    buffer.add(frame(1));
    buffer.add(frame(2));

    assertEquals(1, buffer.snapshot().size());
    assertEquals(2.0D, buffer.snapshot().getFirst().x());
  }

  @Test
  void snapshotIsDetached() {
    ReplayBuffer buffer = new ReplayBuffer(2);
    ReplayFrame original = frame(1);
    buffer.add(original);

    ReplayFrame copied = buffer.snapshot().getFirst();

    assertNotSame(original, copied);
    assertNotSame(copied, buffer.snapshot().getFirst());
  }

  @Test
  void clears() {
    ReplayBuffer buffer = new ReplayBuffer(2);
    buffer.add(frame(1));
    buffer.clear();

    assertEquals(0, buffer.size());
    assertEquals(List.of(), buffer.snapshot());
  }

  @Test
  void rejectsInvalidCapacity() {
    assertThrows(IllegalArgumentException.class, () -> new ReplayBuffer(0));
  }

  private static ReplayFrame timedFrame(long tick, double x, List<ReplayAction> actions) {
    return new ReplayFrame(
        UUID.randomUUID(),
        "world",
        x,
        64.0D,
        0.0D,
        0.0F,
        0.0F,
        false,
        false,
        20.0D,
        null,
        null,
        null,
        List.of(),
        tick,
        List.of(),
        actions);
  }

  private static ReplayFrame frame(double x) {
    return new ReplayFrame(
        UUID.randomUUID(),
        "world",
        x,
        64.0D,
        0.0D,
        0.0F,
        0.0F,
        false,
        false,
        20.0D,
        null,
        null,
        null);
  }
}
