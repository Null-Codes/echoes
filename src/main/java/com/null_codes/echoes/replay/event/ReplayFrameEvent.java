package com.null_codes.echoes.replay.event;

import java.util.UUID;
import org.bukkit.entity.Player;

public final class ReplayFrameEvent extends ReplayEvent {
    private final int frameIndex;

    public ReplayFrameEvent(UUID sessionId, Player viewer, UUID echoId, int frameIndex) {
        super(sessionId, viewer, echoId);
        this.frameIndex = frameIndex;
    }

    public int frameIndex() {
        return frameIndex;
    }
}
