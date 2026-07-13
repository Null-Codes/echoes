package com.null_codes.echoes.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EchoesConfigTest {
    @Test
    void calculatesNormalFrameCapacity() {
        assertEquals(60, EchoesConfig.calculateMaxRecordedFrames(15, 5));
    }

    @Test
    void intervalLargerThanDurationStillKeepsOneFrame() {
        assertEquals(1, EchoesConfig.calculateMaxRecordedFrames(1, 200));
    }

    @Test
    void invalidValuesFallBackToOneFrame() {
        assertEquals(1, EchoesConfig.calculateMaxRecordedFrames(0, 5));
        assertEquals(1, EchoesConfig.calculateMaxRecordedFrames(15, 0));
    }

    @Test
    void hardMaximumCapsExtremeBuffers() {
        assertEquals(20_000, EchoesConfig.calculateMaxRecordedFrames(100_000, 1));
    }
}