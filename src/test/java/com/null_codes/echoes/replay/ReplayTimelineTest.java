package com.null_codes.echoes.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReplayTimelineTest {
  @Test
  void crossesActionsExactlyOnceAtFractionalSpeed() {
    UUID actor = UUID.randomUUID();
    ReplayTimeline timeline =
        new ReplayTimeline(
            List.of(
                frame(0L, new ReplayAction(0L, ReplayActionType.SWING_MAIN_HAND, actor, null)),
                frame(1L, new ReplayAction(1L, ReplayActionType.DAMAGE, actor, null)),
                frame(2L, new ReplayAction(2L, ReplayActionType.SHOOT_ARROW, actor, null))));

    assertEquals(1, timeline.advance(0.25D).actions().size());
    assertEquals(0, timeline.advance(0.25D).actions().size());
    assertEquals(0, timeline.advance(0.25D).actions().size());
    assertEquals(
        List.of(ReplayActionType.DAMAGE),
        timeline.advance(0.25D).actions().stream().map(ReplayAction::type).toList());
    assertEquals(0, timeline.advance(0.25D).actions().size());
  }

  @Test
  void emitsEveryActionCrossedAtFastSpeed() {
    UUID actor = UUID.randomUUID();
    ReplayTimeline timeline =
        new ReplayTimeline(
            List.of(
                frame(0L, new ReplayAction(0L, ReplayActionType.SWING_MAIN_HAND, actor, null)),
                frame(2L, new ReplayAction(2L, ReplayActionType.DAMAGE, actor, null)),
                frame(4L, new ReplayAction(4L, ReplayActionType.SHOOT_ARROW, actor, null))));

    ReplayTimelineStep step = timeline.advance(8.0D);

    assertEquals(3, step.actions().size());
    assertTrue(step.atEnd());
    assertEquals(2, step.fromIndex());
  }

  private static ReplayFrame frame(long tick, ReplayAction action) {
    return new ReplayFrame(
        UUID.randomUUID(),
        "world",
        tick,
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
        List.of(action));
  }
}
