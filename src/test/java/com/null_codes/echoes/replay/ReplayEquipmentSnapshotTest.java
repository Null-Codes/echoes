package com.null_codes.echoes.replay;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.model.ReplayFrame;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReplayEquipmentSnapshotTest {
    @Test
    void emptyEquipmentSnapshotsAreStableAndNullPreviousDiffers() {
        UUID world = UUID.randomUUID();
        ReplayFrame frame = new ReplayFrame(world, "world", 0.0D, 64.0D, 0.0D, 0.0F, 0.0F,
                false, false, 20.0D, null, null, null);

        ReplayEquipmentSnapshot snapshot = ReplayEquipmentSnapshot.from(frame);
        ReplayEquipmentSnapshot sameSnapshot = ReplayEquipmentSnapshot.from(frame);

        assertFalse(snapshot.differsFrom(sameSnapshot));
        assertTrue(snapshot.differsFrom(null));
    }
}