package com.null_codes.echoes.replay.event;

import java.util.UUID;
import org.bukkit.entity.Player;

public final class ReplayStartEvent extends ReplayEvent {
    public ReplayStartEvent(UUID sessionId, Player viewer, UUID echoId) {
        super(sessionId, viewer, echoId);
    }
}
