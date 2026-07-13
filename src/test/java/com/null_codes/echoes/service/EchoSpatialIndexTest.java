package com.null_codes.echoes.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import com.null_codes.echoes.model.EchoType;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EchoSpatialIndexTest {
    @Test
    void addsAndRetrievesByNearbyChunk() {
        UUID world = UUID.randomUUID();
        Echo echo = echo(world, 4.0D, 4.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(echo);

        assertEquals(List.of(echo.id()), index.nearby(world, 0.0D, 0.0D, 16.0D));
    }

    @Test
    void removesEcho() {
        UUID world = UUID.randomUUID();
        Echo echo = echo(world, 4.0D, 4.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(echo);
        index.remove(echo.id());

        assertTrue(index.nearby(world, 0.0D, 0.0D, 16.0D).isEmpty());
        assertEquals(0, index.size());
    }

    @Test
    void separatesWorlds() {
        UUID firstWorld = UUID.randomUUID();
        UUID secondWorld = UUID.randomUUID();
        Echo first = echo(firstWorld, 0.0D, 0.0D);
        Echo second = echo(secondWorld, 0.0D, 0.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(first);
        index.add(second);

        assertEquals(List.of(first.id()), index.nearby(firstWorld, 0.0D, 0.0D, 1.0D));
        assertEquals(List.of(second.id()), index.nearby(secondWorld, 0.0D, 0.0D, 1.0D));
    }

    @Test
    void handlesNegativeChunkCoordinates() {
        UUID world = UUID.randomUUID();
        Echo echo = echo(world, -17.0D, -1.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(echo);

        assertTrue(index.nearby(world, -17.0D, -1.0D, 1.0D).contains(echo.id()));
        assertEquals(new EchoSpatialIndex.ChunkKey(-2, -1), EchoSpatialIndex.ChunkKey.fromBlock(-17.0D, -1.0D));
    }

    @Test
    void neighboringChunkQueriesIncludeAdjacentChunks() {
        UUID world = UUID.randomUUID();
        Echo echo = echo(world, 17.0D, 0.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(echo);

        assertTrue(index.nearby(world, 0.0D, 0.0D, 16.0D).contains(echo.id()));
    }

    @Test
    void duplicateInsertionDoesNotDuplicateResults() {
        UUID world = UUID.randomUUID();
        Echo echo = echo(world, 0.0D, 0.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(echo);
        index.add(echo);

        assertEquals(1, index.size());
        assertEquals(1, index.nearby(world, 0.0D, 0.0D, 1.0D).size());
    }

    @Test
    void clearRemovesAllState() {
        UUID world = UUID.randomUUID();
        EchoSpatialIndex index = new EchoSpatialIndex();
        index.add(echo(world, 0.0D, 0.0D));

        index.clear();

        assertTrue(index.nearby(world, 0.0D, 0.0D, 16.0D).isEmpty());
        assertEquals(0, index.size());
    }


    @Test
    void countsEchoesInExactChunk() {
        UUID world = UUID.randomUUID();
        Echo first = echo(world, 0.0D, 0.0D);
        Echo second = echo(world, 15.9D, 15.9D);
        Echo otherChunk = echo(world, 16.0D, 0.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(first);
        index.add(second);
        index.add(otherChunk);

        assertEquals(2, index.countInChunk(world, 0.0D, 0.0D));
        assertEquals(1, index.countInChunk(world, 16.0D, 0.0D));
    }

    @Test
    void countsNegativeBoundaryChunks() {
        UUID world = UUID.randomUUID();
        Echo first = echo(world, -0.1D, -16.0D);
        Echo second = echo(world, -16.1D, -16.0D);
        EchoSpatialIndex index = new EchoSpatialIndex();

        index.add(first);
        index.add(second);

        assertEquals(1, index.countInChunk(world, -0.1D, -16.0D));
        assertEquals(1, index.countInChunk(world, -16.1D, -16.0D));
    }
    private static Echo echo(UUID worldId, double x, double z) {
        UUID id = UUID.randomUUID();
        return new Echo(id, UUID.randomUUID(), "victim", null, null, EchoType.DEATH, "death",
                System.currentTimeMillis(), new EchoLocation(worldId, "world", x, 64.0D, z, 0.0F, 0.0F), List.of());
    }
}