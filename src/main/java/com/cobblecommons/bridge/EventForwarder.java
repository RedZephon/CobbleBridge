package com.cobblecommons.bridge;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

public class EventForwarder implements Listener {

    private final CobbleBridge plugin;
    private final HttpClient httpClient;
    private final String botAppUrl;
    private final String secret;

    public EventForwarder(CobbleBridge plugin) {
        this.plugin = plugin;
        this.botAppUrl = plugin.getConfig().getString("bot-app-url", "http://localhost:3100");
        this.secret = plugin.getConfig().getString("secret", "changeme");
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    // --- Player Join ---
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!plugin.getConfig().getBoolean("events.player-join", true)) return;
        Player player = event.getPlayer();

        String json = String.format(
            "{\"type\":\"player_join\",\"player\":\"%s\",\"uuid\":\"%s\",\"firstTime\":%b,\"playerCount\":%d}",
            escapeJson(player.getName()),
            player.getUniqueId().toString(),
            !player.hasPlayedBefore(),
            plugin.getServer().getOnlinePlayers().size()
        );
        sendEvent(json);
    }

    // --- Player Quit ---
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (!plugin.getConfig().getBoolean("events.player-quit", true)) return;
        Player player = event.getPlayer();

        String json = String.format(
            "{\"type\":\"player_quit\",\"player\":\"%s\",\"uuid\":\"%s\",\"playerCount\":%d}",
            escapeJson(player.getName()),
            player.getUniqueId().toString(),
            Math.max(0, plugin.getServer().getOnlinePlayers().size() - 1)
        );
        sendEvent(json);
    }

    // --- Player Chat (Paper 1.19.1+ modern chat event) ---
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerChat(AsyncChatEvent event) {
        if (!plugin.getConfig().getBoolean("events.player-chat", true)) return;
        Player player = event.getPlayer();
        String message = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());

        String json = String.format(
            "{\"type\":\"player_chat\",\"player\":\"%s\",\"uuid\":\"%s\",\"message\":\"%s\"}",
            escapeJson(player.getName()),
            player.getUniqueId().toString(),
            escapeJson(message)
        );
        sendEvent(json);
    }

    // --- Advancement ---
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (!plugin.getConfig().getBoolean("events.player-advancement", true)) return;

        // Skip recipe unlocks and other non-display advancements
        if (event.getAdvancement().getDisplay() == null) return;

        Player player = event.getPlayer();
        String title = PlainTextComponentSerializer.plainText().serialize(event.getAdvancement().getDisplay().title());

        String json = String.format(
            "{\"type\":\"player_advancement\",\"player\":\"%s\",\"uuid\":\"%s\",\"advancement\":\"%s\"}",
            escapeJson(player.getName()),
            player.getUniqueId().toString(),
            escapeJson(title)
        );
        sendEvent(json);
    }

    // --- Death ---
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!plugin.getConfig().getBoolean("events.player-death", true)) return;
        Player player = event.getEntity();

        String deathMessage = event.deathMessage() != null
                ? PlainTextComponentSerializer.plainText().serialize(event.deathMessage())
                : player.getName() + " died";

        String json = String.format(
            "{\"type\":\"player_death\",\"player\":\"%s\",\"uuid\":\"%s\",\"message\":\"%s\"}",
            escapeJson(player.getName()),
            player.getUniqueId().toString(),
            escapeJson(deathMessage)
        );
        sendEvent(json);
    }

    // --- Command (optional) ---
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!plugin.getConfig().getBoolean("events.player-command", false)) return;
        Player player = event.getPlayer();

        String json = String.format(
            "{\"type\":\"player_command\",\"player\":\"%s\",\"uuid\":\"%s\",\"command\":\"%s\"}",
            escapeJson(player.getName()),
            player.getUniqueId().toString(),
            escapeJson(event.getMessage())
        );
        sendEvent(json);
    }

    // --- HTTP sender ---
    private void sendEvent(String json) {
        plugin.getLogger().info("[Event] Sending: " + json.substring(0, Math.min(json.length(), 120)));
        CompletableFuture.runAsync(() -> {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(botAppUrl + "/api/plugin-event"))
                        .header("Content-Type", "application/json")
                        .header("X-Bridge-Secret", secret)
                        .POST(HttpRequest.BodyPublishers.ofString(json))
                        .timeout(Duration.ofSeconds(5))
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) {
                    plugin.getLogger().warning("[Event] Bot app returned " + response.statusCode() + ": " + response.body());
                }
            } catch (Exception e) {
                plugin.getLogger().warning("[Event] Failed to send to bot app: " + e.getMessage());
            }
        });
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
