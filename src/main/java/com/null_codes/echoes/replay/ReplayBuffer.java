package com.null_codes.echoes.replay;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ReplayBuffer {
  private final long durationTicks;
  private final int maxFrames;
  private final boolean timeAware;
  private final Deque<ReplayFrame> frames;

  public ReplayBuffer(int capacity) {
    this(Long.MAX_VALUE, capacity, false);
  }

  public ReplayBuffer(long durationTicks, int maxFrames) {
    this(durationTicks, maxFrames, true);
  }

  private ReplayBuffer(long durationTicks, int maxFrames, boolean timeAware) {
    if (durationTicks < 1L) {
      throw new IllegalArgumentException("durationTicks must be positive");
    }
    if (maxFrames < 1) {
      throw new IllegalArgumentException("maxFrames must be positive");
    }
    this.durationTicks = durationTicks;
    this.maxFrames = maxFrames;
    this.timeAware = timeAware;
    this.frames = new ArrayDeque<>(Math.min(maxFrames, 1024));
  }

  public void add(ReplayFrame frame) {
    ReplayFrame copy = frame.copy();
    ReplayFrame latest = frames.peekLast();
    if (timeAware && latest != null && copy.recordedTick() < latest.recordedTick()) {
      throw new IllegalArgumentException("Replay frames must be added in tick order");
    }
    if (timeAware && latest != null && copy.recordedTick() == latest.recordedTick()) {
      frames.removeLast();
      frames.addLast(merge(latest, copy));
    } else {
      frames.addLast(copy);
    }
    prune(copy.recordedTick());
  }

  public List<ReplayFrame> snapshot() {
    if (frames.isEmpty()) {
      return List.of();
    }
    long firstTick = timeAware ? frames.getFirst().recordedTick() : 0L;
    List<ReplayFrame> copy = new ArrayList<>(frames.size());
    for (ReplayFrame frame : frames) {
      copy.add(timeAware ? normalize(frame, firstTick) : frame.copy());
    }
    return copy;
  }

  public void clear() {
    frames.clear();
  }

  public int size() {
    return frames.size();
  }

  public int capacity() {
    return maxFrames;
  }

  public long durationTicks() {
    return durationTicks;
  }

  private void prune(long newestTick) {
    while (frames.size() > maxFrames) {
      frames.removeFirst();
    }
    if (!timeAware) {
      return;
    }
    long oldestAllowed = Math.max(0L, newestTick - durationTicks);
    while (frames.size() > 1 && frames.getFirst().recordedTick() < oldestAllowed) {
      frames.removeFirst();
    }
  }

  private ReplayFrame merge(ReplayFrame previous, ReplayFrame current) {
    Map<java.util.UUID, ReplayEntitySnapshot> entities = new LinkedHashMap<>();
    previous.entities().forEach(entity -> entities.put(entity.entityId(), entity));
    current.entities().forEach(entity -> entities.put(entity.entityId(), entity));
    List<ReplayAction> actions = new ArrayList<>(previous.actions());
    actions.addAll(current.actions());
    List<ReplayItemDrop> drops = new ArrayList<>(previous.droppedItems());
    drops.addAll(current.droppedItems());
    return copyWithTimeline(
        current, current.recordedTick(), entities.values().stream().toList(), actions, drops);
  }

  private ReplayFrame normalize(ReplayFrame frame, long firstTick) {
    long tick = frame.recordedTick() - firstTick;
    List<ReplayAction> actions =
        frame.actions().stream()
            .map(action -> action.withRecordedTick(action.recordedTick() - firstTick))
            .toList();
    return copyWithTimeline(frame, tick, frame.entities(), actions, frame.droppedItems());
  }

  private ReplayFrame copyWithTimeline(
      ReplayFrame frame,
      long tick,
      List<ReplayEntitySnapshot> entities,
      List<ReplayAction> actions,
      List<ReplayItemDrop> drops) {
    return new ReplayFrame(
        frame.worldId(),
        frame.worldName(),
        frame.x(),
        frame.y(),
        frame.z(),
        frame.yaw(),
        frame.pitch(),
        frame.sneaking(),
        frame.sprinting(),
        frame.health(),
        frame.mainHand(),
        frame.offHand(),
        frame.armor(),
        drops,
        tick,
        entities,
        actions);
  }
}
