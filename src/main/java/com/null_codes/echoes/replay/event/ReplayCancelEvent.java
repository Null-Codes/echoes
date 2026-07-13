package com.null_codes.echoes.replay.event;

import com.null_codes.echoes.replay.ReplayCancellationReason;
import java.util.UUID;
import org.bukkit.entity.Player;

public final class ReplayCancelEvent extends ReplayEvent {
    private final ReplayCancellationReason reason;

    public ReplayCancelEvent(UUID sessionId, Player viewer, UUID echoId, ReplayCancellationReason reason) {
        super(sessionId, viewer, echoId);
        this.reason = reason;
    }

    public ReplayCancellationReason reason() {
        return reason;
    }
}
