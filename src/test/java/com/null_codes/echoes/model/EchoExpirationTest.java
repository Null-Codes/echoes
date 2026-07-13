package com.null_codes.echoes.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EchoExpirationTest {
    @Test
    void nullableExpirationNeverExpiresByExplicitTimestamp() {
        Echo echo = echo(null);

        assertFalse(echo.isExpired(0L));
    }

    @Test
    void expiredTimestampExpiresEcho() {
        Echo echo = echo(System.currentTimeMillis() - 1L);

        assertTrue(echo.isExpired(0L));
    }

    @Test
    void retentionCutoffStillSupportsLegacyRecords() {
        Echo echo = new Echo(UUID.randomUUID(), UUID.randomUUID(), "victim", null, null, EchoType.DEATH, "death",
                100L, null, new EchoLocation(UUID.randomUUID(), "world", 0.0D, 64.0D, 0.0D, 0.0F, 0.0F), List.of(), Map.of(), 0, 0);

        assertTrue(echo.isExpired(101L));
    }

    private static Echo echo(Long expiresAt) {
        return new Echo(UUID.randomUUID(), UUID.randomUUID(), "victim", null, null, EchoType.DEATH, "death",
                System.currentTimeMillis(), expiresAt, new EchoLocation(UUID.randomUUID(), "world", 0.0D, 64.0D, 0.0D, 0.0F, 0.0F), List.of(), Map.of(), 0, 0);
    }
}