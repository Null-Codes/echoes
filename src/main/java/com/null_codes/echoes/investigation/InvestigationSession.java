package com.null_codes.echoes.investigation;

import com.null_codes.echoes.model.Echo;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class InvestigationSession {
  private final UUID sessionId;
  private final UUID investigatorId;
  private final long createdAtMillis;
  private final AtomicLong generation = new AtomicLong();
  private long lastInteractionMillis;
  private EchoQuery lastQuery;
  private EchoQueryResult lastResult;
  private Echo selectedEcho;
  private List<Echo> replayDataset = List.of();
  private int playbackIndex;
  private double playbackSpeed;
  private InvestigationPlaybackState playbackState = InvestigationPlaybackState.IDLE;

  public InvestigationSession(
      UUID sessionId, UUID investigatorId, long createdAtMillis, double playbackSpeed) {
    this.sessionId = sessionId;
    this.investigatorId = investigatorId;
    this.createdAtMillis = createdAtMillis;
    this.lastInteractionMillis = createdAtMillis;
    this.playbackSpeed = playbackSpeed;
  }

  public long nextGeneration() {
    return generation.incrementAndGet();
  }

  public boolean isCurrent(long expectedGeneration) {
    return generation.get() == expectedGeneration;
  }

  public void touch(long nowMillis) {
    lastInteractionMillis = nowMillis;
  }

  public boolean isExpired(long nowMillis, long timeoutMillis) {
    return timeoutMillis > 0L && nowMillis - lastInteractionMillis >= timeoutMillis;
  }

  public void applyResult(EchoQueryResult result) {
    this.lastQuery = result.query();
    this.lastResult = result;
    this.playbackIndex = 0;
  }

  public boolean selectVisible(int oneBasedIndex) {
    if (lastResult == null || oneBasedIndex < 1 || oneBasedIndex > lastResult.echoes().size()) {
      return false;
    }
    selectedEcho = lastResult.echoes().get(oneBasedIndex - 1);
    return true;
  }

  public void setReplayDataset(List<Echo> replayDataset) {
    this.replayDataset = List.copyOf(replayDataset);
    this.playbackIndex = 0;
  }

  public void cleanup() {
    replayDataset = List.of();
    playbackState = InvestigationPlaybackState.STOPPED;
  }

  public UUID sessionId() {
    return sessionId;
  }

  public UUID investigatorId() {
    return investigatorId;
  }

  public long createdAtMillis() {
    return createdAtMillis;
  }

  public long lastInteractionMillis() {
    return lastInteractionMillis;
  }

  public EchoQuery lastQuery() {
    return lastQuery;
  }

  public EchoQueryResult lastResult() {
    return lastResult;
  }

  public Echo selectedEcho() {
    return selectedEcho;
  }

  public void selectedEcho(Echo selectedEcho) {
    this.selectedEcho = selectedEcho;
  }

  public List<Echo> replayDataset() {
    return replayDataset;
  }

  public int playbackIndex() {
    return playbackIndex;
  }

  public void playbackIndex(int playbackIndex) {
    this.playbackIndex = Math.max(0, playbackIndex);
  }

  public double playbackSpeed() {
    return playbackSpeed;
  }

  public void playbackSpeed(double playbackSpeed) {
    this.playbackSpeed = playbackSpeed;
  }

  public InvestigationPlaybackState playbackState() {
    return playbackState;
  }

  public void playbackState(InvestigationPlaybackState playbackState) {
    this.playbackState = playbackState;
  }
}
