package com.null_codes.echoes.replay.event;

import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public abstract class ReplayEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID sessionId;
    private final Player viewer;
    private final UUID echoId;

    protected ReplayEvent(UUID sessionId, Player viewer, UUID echoId) {
        this.sessionId = sessionId;
        this.viewer = viewer;
        this.echoId = echoId;
    }

    public UUID sessionId() {
        return sessionId;
    }

    public Player viewer() {
        return viewer;
    }

    public UUID echoId() {
        return echoId;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
