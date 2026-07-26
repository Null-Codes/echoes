package com.null_codes.echoes.replay;

public final class ReplayFinalHold {
  private final int durationTicks;
  private int elapsedTicks;

  public ReplayFinalHold(int durationTicks) {
    if (durationTicks < 1) {
      throw new IllegalArgumentException("durationTicks must be positive");
    }
    this.durationTicks = durationTicks;
  }

  public boolean advance() {
    elapsedTicks++;
    return elapsedTicks >= durationTicks;
  }

  public int elapsedTicks() {
    return elapsedTicks;
  }
}
