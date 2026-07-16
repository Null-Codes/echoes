package com.null_codes.echoes.api;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.replay.ReplayPlaybackState;
import java.util.UUID;
import org.bukkit.entity.Player;

public interface EchoesReplayApi {
  boolean play(Player viewer, Echo echo, double speed, Runnable completionCallback);

  void stop(UUID viewerId);

  boolean pause(UUID viewerId);

  boolean resume(UUID viewerId);

  boolean setSpeed(UUID viewerId, double speed);

  ReplayPlaybackState state(UUID viewerId);
}
