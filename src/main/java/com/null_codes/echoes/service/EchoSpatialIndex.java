package com.null_codes.echoes.service;

import com.null_codes.echoes.model.Echo;
import com.null_codes.echoes.model.EchoLocation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;

public final class EchoSpatialIndex {
    private final Map<UUID, Map<ChunkKey, Set<UUID>>> byWorld = new HashMap<>();
    private final Map<UUID, IndexedLocation> locationsByEcho = new HashMap<>();

    public void add(Echo echo) {
        remove(echo.id());
        EchoLocation location = echo.location();
        ChunkKey chunk = ChunkKey.fromBlock(location.x(), location.z());
        byWorld.computeIfAbsent(location.worldId(), ignored -> new HashMap<>())
                .computeIfAbsent(chunk, ignored -> new HashSet<>())
                .add(echo.id());
        locationsByEcho.put(echo.id(), new IndexedLocation(location.worldId(), chunk));
    }

    public void remove(UUID echoId) {
        IndexedLocation indexed = locationsByEcho.remove(echoId);
        if (indexed == null) {
            return;
        }
        Map<ChunkKey, Set<UUID>> worldIndex = byWorld.get(indexed.worldId());
        if (worldIndex == null) {
            return;
        }
        Set<UUID> ids = worldIndex.get(indexed.chunk());
        if (ids != null) {
            ids.remove(echoId);
            if (ids.isEmpty()) {
                worldIndex.remove(indexed.chunk());
            }
        }
        if (worldIndex.isEmpty()) {
            byWorld.remove(indexed.worldId());
        }
    }

    public List<UUID> nearby(Location location, double radius) {
        if (location.getWorld() == null) {
            return List.of();
        }
        return nearby(location.getWorld().getUID(), location.getX(), location.getZ(), radius);
    }

    public List<UUID> nearby(UUID worldId, double x, double z, double radius) {
        Map<ChunkKey, Set<UUID>> worldIndex = byWorld.get(worldId);
        if (worldIndex == null) {
            return List.of();
        }
        int chunkRadius = Math.max(0, (int) Math.ceil(radius / 16.0D));
        ChunkKey center = ChunkKey.fromBlock(x, z);
        List<UUID> result = new ArrayList<>();
        for (int chunkX = center.x() - chunkRadius; chunkX <= center.x() + chunkRadius; chunkX++) {
            for (int chunkZ = center.z() - chunkRadius; chunkZ <= center.z() + chunkRadius; chunkZ++) {
                Set<UUID> ids = worldIndex.get(new ChunkKey(chunkX, chunkZ));
                if (ids != null) {
                    result.addAll(ids);
                }
            }
        }
        return result;
    }


    public List<UUID> inChunk(UUID worldId, double x, double z) {
        Map<ChunkKey, Set<UUID>> worldIndex = byWorld.get(worldId);
        if (worldIndex == null) {
            return List.of();
        }
        Set<UUID> ids = worldIndex.get(ChunkKey.fromBlock(x, z));
        if (ids == null) {
            return List.of();
        }
        return new ArrayList<>(ids);
    }

    public int countInChunk(UUID worldId, double x, double z) {
        return inChunk(worldId, x, z).size();
    }
    public void clear() {
        byWorld.clear();
        locationsByEcho.clear();
    }

    public int size() {
        return locationsByEcho.size();
    }

    public record ChunkKey(int x, int z) {
        public static ChunkKey fromBlock(double x, double z) {
            return new ChunkKey(floorChunk(x), floorChunk(z));
        }

        private static int floorChunk(double block) {
            return Math.floorDiv((int) Math.floor(block), 16);
        }
    }

    private record IndexedLocation(UUID worldId, ChunkKey chunk) {
    }
}