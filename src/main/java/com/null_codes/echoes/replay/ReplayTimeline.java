package com.null_codes.echoes.replay;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ReplayTimeline {
  private final List<ReplayFrame> frames;
  private final List<ReplayAction> actions;
  private final double durationTicks;
  private double positionTicks;
  private double previousPositionTicks = -1.0D;
  private int fromIndex;
  private int nextActionIndex;

  public ReplayTimeline(List<ReplayFrame> frames) {
    if (frames == null || frames.isEmpty()) {
      throw new IllegalArgumentException("Replay timelines require at least one frame");
    }
    long previousTick = -1L;
    List<ReplayAction> timelineActions = new ArrayList<>();
    for (ReplayFrame frame : frames) {
      if (frame.recordedTick() < previousTick) {
        throw new IllegalArgumentException("Replay frames must be ordered by recorded tick");
      }
      previousTick = frame.recordedTick();
      timelineActions.addAll(frame.actions());
    }
    this.frames = List.copyOf(frames);
    this.actions =
        timelineActions.stream()
            .sorted(Comparator.comparingLong(ReplayAction::recordedTick))
            .toList();
    this.durationTicks = frames.getLast().recordedTick();
  }

  public ReplayTimelineStep advance(double recordedTicks) {
    if (!Double.isFinite(recordedTicks) || recordedTicks <= 0.0D) {
      throw new IllegalArgumentException("recordedTicks must be positive and finite");
    }
    double actionLowerBound = previousPositionTicks;
    previousPositionTicks = positionTicks;
    positionTicks = Math.min(durationTicks, positionTicks + recordedTicks);
    while (fromIndex + 1 < frames.size()
        && frames.get(fromIndex + 1).recordedTick() <= positionTicks) {
      fromIndex++;
    }
    int toIndex = Math.min(fromIndex + 1, frames.size() - 1);
    long fromTick = frames.get(fromIndex).recordedTick();
    long toTick = frames.get(toIndex).recordedTick();
    double progress = toTick == fromTick ? 0.0D : (positionTicks - fromTick) / (toTick - fromTick);
    List<ReplayAction> crossed = new ArrayList<>();
    while (nextActionIndex < actions.size()
        && actions.get(nextActionIndex).recordedTick() <= positionTicks) {
      ReplayAction action = actions.get(nextActionIndex++);
      if (action.recordedTick() > actionLowerBound) {
        crossed.add(action);
      }
    }
    return new ReplayTimelineStep(
        fromIndex,
        toIndex,
        Math.max(0.0D, Math.min(1.0D, progress)),
        crossed,
        positionTicks >= durationTicks);
  }

  public double positionTicks() {
    return positionTicks;
  }

  public double durationTicks() {
    return durationTicks;
  }
}
