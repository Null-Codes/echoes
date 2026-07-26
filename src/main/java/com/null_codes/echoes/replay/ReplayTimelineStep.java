package com.null_codes.echoes.replay;

import java.util.List;

public record ReplayTimelineStep(
    int fromIndex, int toIndex, double progress, List<ReplayAction> actions, boolean atEnd) {
  public ReplayTimelineStep {
    actions = List.copyOf(actions);
  }
}
