package com.null_codes.echoes.replay;

import java.util.UUID;

public record ReplayAction(
    long recordedTick, ReplayActionType type, UUID actorEntityId, UUID targetEntityId) {
  public ReplayAction {
    if (recordedTick < 0L) {
      throw new IllegalArgumentException("recordedTick must not be negative");
    }
    if (type == null || actorEntityId == null) {
      throw new IllegalArgumentException("Replay actions require a type and actor");
    }
  }

  public ReplayAction withRecordedTick(long tick) {
    return new ReplayAction(tick, type, actorEntityId, targetEntityId);
  }
}
