package com.null_codes.echoes.model;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

public record EchoLocation(UUID worldId, String worldName, double x, double y, double z, float yaw, float pitch) {

    public static EchoLocation from(Location location) {
        World world = location.getWorld();
        return new EchoLocation(
            world.getUID(),
            world.getName(),
            location.getX(),
            location.getY(),
            location.getZ(),
            location.getYaw(),
            location.getPitch()
        );
    }

    public Location toLocation() {
        World world = Bukkit.getWorld(worldId);
        if (world == null) {
            world = Bukkit.getWorld(worldName);
        }
        if (world == null) {
            return null;
        }
        return new Location(world, x, y, z, yaw, pitch);
    }
}

