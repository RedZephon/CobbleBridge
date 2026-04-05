package com.cobblecommons.bridge;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;

import java.util.Map;

public class ChatBridge {

    private final CobbleBridge plugin;

    // Legacy & codes to MiniMessage tags
    private static final Map<Character, String> LEGACY_COLORS = Map.ofEntries(
        Map.entry('0', "<black>"), Map.entry('1', "<dark_blue>"), Map.entry('2', "<dark_green>"),
        Map.entry('3', "<dark_aqua>"), Map.entry('4', "<dark_red>"), Map.entry('5', "<dark_purple>"),
        Map.entry('6', "<gold>"), Map.entry('7', "<gray>"), Map.entry('8', "<dark_gray>"),
        Map.entry('9', "<blue>"), Map.entry('a', "<green>"), Map.entry('b', "<aqua>"),
        Map.entry('c', "<red>"), Map.entry('d', "<light_purple>"), Map.entry('e', "<yellow>"),
        Map.entry('f', "<white>"), Map.entry('l', "<bold>"), Map.entry('m', "<strikethrough>"),
        Map.entry('n', "<underlined>"), Map.entry('o', "<italic>"), Map.entry('r', "<reset>")
    );

    public ChatBridge(CobbleBridge plugin) {
        this.plugin = plugin;
    }

    /**
     * Convert legacy & color codes to MiniMessage tags
     */
    private String legacyToMiniMessage(String text) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(i + 1));
                String tag = LEGACY_COLORS.get(code);
                if (tag != null) {
                    result.append(tag);
                    i++; // skip the code char
                    continue;
                }
            }
            result.append(c);
        }
        return result.toString();
    }

    /**
     * Send a chat message as the virtual player.
     */
    public void sendChat(String message) {
        if (!plugin.getConfig().getBoolean("virtual-player.enabled", true)) return;

        String name = plugin.getConfig().getString("virtual-player.name", "CobbleBot");
        String format = plugin.getConfig().getString("virtual-player.chat-format", "<{name}> {message}");

        // Escape player message content BEFORE inserting into format
        String safeMessage = escapeMinimessage(message);
        String formatted = format
                .replace("{name}", name)
                .replace("{message}", safeMessage);

        // Convert legacy & codes to MiniMessage, then parse
        String miniMessageText = legacyToMiniMessage(formatted);

        Bukkit.getScheduler().runTask(plugin, () -> {
            Component component = MiniMessage.miniMessage().deserialize(miniMessageText);
            Bukkit.getServer().sendMessage(component);
        });

        plugin.getLogger().info("[" + name + "] " + message);
    }

    /**
     * Send a whisper from the virtual player to a specific player
     */
    public void sendWhisper(String targetName, String message) {
        if (!plugin.getConfig().getBoolean("virtual-player.enabled", true)) return;

        String name = plugin.getConfig().getString("virtual-player.name", "CobbleBot");
        String safeMessage = escapeMinimessage(message);
        String safeName = escapeMinimessage(name);

        Bukkit.getScheduler().runTask(plugin, () -> {
            var target = Bukkit.getPlayerExact(targetName);
            if (target != null && target.isOnline()) {
                Component component = MiniMessage.miniMessage().deserialize(
                        "<gray>[<white>" + safeName + "<gray> -> <white>you<gray>] <white>" + safeMessage
                );
                target.sendMessage(component);
            }
        });
    }

    /**
     * Broadcast a system-style message
     */
    public void sendSystem(String message) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            Component component = MiniMessage.miniMessage().deserialize(
                    "<gray>[<gold>CobbleBridge<gray>] <white>" + escapeMinimessage(message)
            );
            Bukkit.getServer().sendMessage(component);
        });
    }

    public String getVirtualPlayerName() {
        return plugin.getConfig().getString("virtual-player.name", "CobbleBot");
    }

    private String escapeMinimessage(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("<", "\\<").replace(">", "\\>");
    }
}
