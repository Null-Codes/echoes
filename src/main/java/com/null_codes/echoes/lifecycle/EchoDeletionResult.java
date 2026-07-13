package com.null_codes.echoes.lifecycle;

import java.util.UUID;

public record EchoDeletionResult(EchoDeletionStatus status, UUID echoId, String diagnostic) {
    public static EchoDeletionResult deleted(UUID echoId) {
        return new EchoDeletionResult(EchoDeletionStatus.DELETED, echoId, "Echo deleted.");
    }

    public static EchoDeletionResult failed(EchoDeletionStatus status, UUID echoId, String diagnostic) {
        return new EchoDeletionResult(status, echoId, diagnostic);
    }
}