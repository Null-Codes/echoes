package com.null_codes.echoes.replay;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ReplayFinalHoldTest {
  @Test
  void completesAfterExactlyConfiguredTicks() {
    ReplayFinalHold hold = new ReplayFinalHold(10);
    for (int tick = 0; tick < 9; tick++) {
      assertFalse(hold.advance());
    }
    assertTrue(hold.advance());
  }
}
