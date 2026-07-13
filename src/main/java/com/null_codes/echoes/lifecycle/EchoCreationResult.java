package com.null_codes.echoes.lifecycle;

import com.null_codes.echoes.model.Echo;
import java.time.Duration;

public record EchoCreationResult(
        EchoCreationStatus status,
        Echo echo,
        String diagnostic,
        Duration remainingCooldown
) {
    public static EchoCreationResult created(Echo echo) {
        return new EchoCreationResult(EchoCreationStatus.CREATED, echo, "Echo created.", Duration.ZERO);
    }

    public static EchoCreationResult rejected(EchoCreationStatus status, String diagnostic) {
        return new EchoCreationResult(status, null, diagnostic, Duration.ZERO);
    }

    public static EchoCreationResult cooldown(Duration remaining) {
        return new EchoCreationResult(EchoCreationStatus.COOLDOWN_ACTIVE, null, "Creation cooldown is active.", remaining);
    }
}