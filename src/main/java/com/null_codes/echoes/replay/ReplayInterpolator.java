package com.null_codes.echoes.replay;

import com.null_codes.echoes.model.ReplayFrame;

public final class ReplayInterpolator {
  private ReplayInterpolator() {}

  public static ReplayFrame interpolate(ReplayFrame from, ReplayFrame to, double progress) {
    double clamped = Math.max(0.0D, Math.min(1.0D, progress));
    return new ReplayFrame(
        from.worldId(),
        from.worldName(),
        lerp(from.x(), to.x(), clamped),
        lerp(from.y(), to.y(), clamped),
        lerp(from.z(), to.z(), clamped),
        lerpAngle(from.yaw(), to.yaw(), clamped),
        (float) lerp(from.pitch(), to.pitch(), clamped),
        clamped < 0.5D ? from.sneaking() : to.sneaking(),
        clamped < 0.5D ? from.sprinting() : to.sprinting(),
        lerp(from.health(), to.health(), clamped),
        clamped < 0.5D ? from.mainHand() : to.mainHand(),
        clamped < 0.5D ? from.offHand() : to.offHand(),
        clamped < 0.5D ? from.armor() : to.armor());
  }

  public static ReplayEntitySnapshot interpolate(
      ReplayEntitySnapshot from, ReplayEntitySnapshot to, double progress) {
    double clamped = Math.max(0.0D, Math.min(1.0D, progress));
    return new ReplayEntitySnapshot(
        from.entityId(),
        from.entityType(),
        from.playerId(),
        from.playerName(),
        lerp(from.x(), to.x(), clamped),
        lerp(from.y(), to.y(), clamped),
        lerp(from.z(), to.z(), clamped),
        lerpAngle(from.yaw(), to.yaw(), clamped),
        (float) lerp(from.pitch(), to.pitch(), clamped),
        clamped < 0.5D ? from.sneaking() : to.sneaking(),
        clamped < 0.5D ? from.sprinting() : to.sprinting(),
        clamped < 0.5D ? from.swimming() : to.swimming(),
        lerp(from.health(), to.health(), clamped),
        clamped < 0.5D ? from.mainHand() : to.mainHand(),
        clamped < 0.5D ? from.offHand() : to.offHand(),
        clamped < 0.5D ? from.armor() : to.armor(),
        lerp(from.velocityX(), to.velocityX(), clamped),
        lerp(from.velocityY(), to.velocityY(), clamped),
        lerp(from.velocityZ(), to.velocityZ(), clamped));
  }

  public static float lerpAngle(float from, float to, double progress) {
    float delta = wrapDegrees(to - from);
    return wrapDegrees((float) (from + delta * progress));
  }

  private static double lerp(double from, double to, double progress) {
    return from + (to - from) * progress;
  }

  private static float wrapDegrees(float degrees) {
    float wrapped = degrees % 360.0F;
    if (wrapped >= 180.0F) {
      wrapped -= 360.0F;
    }
    if (wrapped < -180.0F) {
      wrapped += 360.0F;
    }
    return wrapped;
  }
}
