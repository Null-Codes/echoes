package com.null_codes.echoes.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.UUID;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

class ReplayInterpolatorTest {
  @Test
  void interpolatesPositionAndPitchLinearly() {
    UUID world = UUID.randomUUID();
    ReplayFrame from =
        new ReplayFrame(
            world, "world", 0.0D, 64.0D, 10.0D, 0.0F, 10.0F, false, false, 20.0D, null, null, null);
    ReplayFrame to =
        new ReplayFrame(
            world, "world", 10.0D, 74.0D, 20.0D, 90.0F, 30.0F, true, false, 10.0D, null, null,
            null);

    ReplayFrame midpoint = ReplayInterpolator.interpolate(from, to, 0.5D);

    assertEquals(5.0D, midpoint.x());
    assertEquals(69.0D, midpoint.y());
    assertEquals(15.0D, midpoint.z());
    assertEquals(20.0F, midpoint.pitch());
    assertTrue(midpoint.sneaking());
    assertEquals(15.0D, midpoint.health());
  }

  @Test
  void interpolatesSecondaryEntityTracks() {
    UUID id = UUID.randomUUID();
    ReplayEntitySnapshot from = entity(id, 0.0D, 20.0D);
    ReplayEntitySnapshot to = entity(id, 10.0D, 10.0D);

    ReplayEntitySnapshot midpoint = ReplayInterpolator.interpolate(from, to, 0.5D);

    assertEquals(id, midpoint.entityId());
    assertEquals(5.0D, midpoint.x());
    assertEquals(15.0D, midpoint.health());
  }

  @Test
  void yawInterpolationUsesShortestWrappedPath() {
    assertEquals(-180.0F, ReplayInterpolator.lerpAngle(170.0F, -170.0F, 0.5D));
    assertEquals(0.0F, ReplayInterpolator.lerpAngle(-10.0F, 10.0F, 0.5D));
  }

  private static ReplayEntitySnapshot entity(UUID id, double x, double health) {
    return new ReplayEntitySnapshot(
        id,
        EntityType.ZOMBIE,
        null,
        null,
        x,
        64.0D,
        0.0D,
        0.0F,
        0.0F,
        false,
        false,
        false,
        health,
        null,
        null,
        null,
        0.0D,
        0.0D,
        0.0D);
  }

  @Test
  void playbackSettingsConvertSpeedToFramesPerTick() {
    assertEquals(0.5D, new ReplayPlaybackSettings(2, 1.0D).framesPerTick());
    assertEquals(1.0D, new ReplayPlaybackSettings(2, 2.0D).framesPerTick());
    assertEquals(0.2D, new ReplayPlaybackSettings(5, 1.0D).framesPerTick());
  }
}
