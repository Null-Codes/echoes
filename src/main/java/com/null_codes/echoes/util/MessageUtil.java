package com.null_codes.echoes.util;

import com.null_codes.echoes.config.EchoesConfig;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class MessageUtil {

    private MessageUtil() {
    }

    public static void sendConfMsg(CommandSender sender, EchoesConfig config, String path) {
        send(sender, config, config.message(path, path));
    }

    public static void send(CommandSender sender, EchoesConfig config, String message) {
        sender.sendMessage(color(config.prefix() + message));
    }

    public static @NotNull Component color(String message) {
        Component legacy = LegacyComponentSerializer.legacyAmpersand().deserialize(message);
        String mm = MiniMessage.miniMessage().serialize(legacy).replace("\\", "");
        return MiniMessage.miniMessage().deserialize(mm);
    }
}