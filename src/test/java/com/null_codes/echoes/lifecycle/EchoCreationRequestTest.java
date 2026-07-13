package com.null_codes.echoes.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EchoCreationRequestTest {
    @Test
    void copiesMutableCollections() {
        List<com.null_codes.echoes.model.ReplayFrame> frames = new ArrayList<>();
        Map<String, String> metadata = new HashMap<>();
        metadata.put("damage_cause", "FALL");

        EchoCreationRequest request = new EchoCreationRequest(
                EchoType.ENVIRONMENTAL_DEATH,
                new EchoLocation(UUID.randomUUID(), "world", 1.0D, 64.0D, 2.0D, 0.0F, 0.0F),
                UUID.randomUUID(),
                "victim",
                null,
                null,
                "FALL",
                "death",
                frames,
                metadata,
                "death",
                null,
                false,
                EchoCreationSource.DEATH_EVENT
        );

        metadata.put("damage_cause", "LAVA");

        assertEquals("FALL", request.metadata().get("damage_cause"));
        assertThrows(UnsupportedOperationException.class, () -> request.metadata().put("x", "y"));
    }
}