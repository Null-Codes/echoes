package com.null_codes.echoes.lifecycle;

import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import com.null_codes.echoes.model.ReplayFrame;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record EchoCreationRequest(
        EchoType requestedType,
        EchoLocation location,
        UUID subjectUuid,
        String subjectName,
        UUID killerUuid,
        String killerName,
        String damageCause,
        String creationReason,
        List<ReplayFrame> replayFrames,
        Map<String, String> metadata,
        String requestedTheme,
        Long requestedExpirationMillis,
        boolean bypassLimits,
        EchoCreationSource source
) {
    public EchoCreationRequest {
        if (requestedType == null) {
            requestedType = EchoType.DEATH;
        }
        if (subjectName == null || subjectName.isBlank()) {
            subjectName = "unknown";
        }
        replayFrames = replayFrames == null ? List.of() : List.copyOf(replayFrames);
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        requestedTheme = requestedTheme == null || requestedTheme.isBlank() ? "death" : requestedTheme;
        source = source == null ? EchoCreationSource.DEATH_EVENT : source;
    }
}