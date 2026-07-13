package com.null_codes.echoes.replay;

public record ReplayPlaybackSettings(int ticksPerFrame, double speed) {
    public ReplayPlaybackSettings {
        if (ticksPerFrame < 1) {
            ticksPerFrame = 1;
        }
        if (Double.isNaN(speed) || speed <= 0.0D) {
            speed = 1.0D;
        }
    }

    public double framesPerTick() {
        return speed / ticksPerFrame;
    }
}
