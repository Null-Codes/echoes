package com.null_codes.echoes.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record Echo(
    UUID id,
    UUID victimUuid,
    String victimName,
    UUID killerUuid,
    String killerName,
    EchoType type,
    String theme,
    long createdAtMillis,
    Long expiresAtMillis,
    EchoLocation location,
    List<ReplayFrame> replayFrames,
    Map<String, String> metadata,
    int discoveryCount,
    int playbackCount) {
  public Echo(
      UUID id,
      UUID victimUuid,
      String victimName,
      UUID killerUuid,
      String killerName,
      EchoType type,
      String theme,
      long createdAtMillis,
      EchoLocation location,
      List<ReplayFrame> replayFrames) {
    this(
        id,
        victimUuid,
        victimName,
        killerUuid,
        killerName,
        type,
        theme,
        createdAtMillis,
        null,
        location,
        replayFrames,
        Map.of(),
        0,
        0);
  }

  public Echo(
      UUID id,
      UUID victimUuid,
      String victimName,
      UUID killerUuid,
      String killerName,
      EchoType type,
      String theme,
      long createdAtMillis,
      Long expiresAtMillis,
      EchoLocation location,
      List<ReplayFrame> replayFrames,
      Map<String, String> metadata,
      int discoveryCount,
      int playbackCount) {
    this.id = id;
    this.victimUuid = victimUuid;
    this.victimName = victimName;
    this.killerUuid = killerUuid;
    this.killerName = killerName;
    this.type = type;
    this.theme = theme;
    this.createdAtMillis = createdAtMillis;
    this.expiresAtMillis = expiresAtMillis;
    this.location = location;
    this.replayFrames = List.copyOf(replayFrames);
    this.metadata = Map.copyOf(metadata);
    this.discoveryCount = Math.max(0, discoveryCount);
    this.playbackCount = Math.max(0, playbackCount);
  }

  public boolean isExpired() {
    long now = System.currentTimeMillis();
    return expiresAtMillis != null && expiresAtMillis > 0L && expiresAtMillis <= now;
  }

  public Echo withDiscoveryCount(int count) {
    return new Echo(
        id,
        victimUuid,
        victimName,
        killerUuid,
        killerName,
        type,
        theme,
        createdAtMillis,
        expiresAtMillis,
        location,
        replayFrames,
        metadata,
        count,
        playbackCount);
  }

  public Echo withPlaybackCount(int count) {
    return new Echo(
        id,
        victimUuid,
        victimName,
        killerUuid,
        killerName,
        type,
        theme,
        createdAtMillis,
        expiresAtMillis,
        location,
        replayFrames,
        metadata,
        discoveryCount,
        count);
  }

  public String shortId() {
    return id.toString().substring(0, 8);
  }
}
