package com.null_codes.echoes.replay.event;

import java.util.UUID;
import org.bukkit.entity.Player;

public final class ReplayFinishEvent extends ReplayEvent {
    public ReplayFinishEvent(UUID sessionId, Player viewer, UUID echoId) {
        super(sessionId, viewer, echoId);
    }
}
