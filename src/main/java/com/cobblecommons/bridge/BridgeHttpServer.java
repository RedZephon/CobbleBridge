package com.cobblecommons.bridge;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

public class BridgeHttpServer {

    private final CobbleBridge plugin;
    private final int port;
    private HttpServer server;

    public BridgeHttpServer(CobbleBridge plugin, int port) {
        this.plugin = plugin;
        this.port = port;
    }

    public void start() {
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            server.setExecutor(Executors.newFixedThreadPool(4));

            server.createContext("/api/health", this::handleHealth);
            server.createContext("/api/config", this::handleConfig);
            server.createContext("/api/plugins", this::handlePluginList);
            server.createContext("/api/players", this::handlePlayers);
            server.createContext("/api/player/", this::handlePlayerInfo);
            server.createContext("/api/chat", this::handleChat);
            server.createContext("/api/whisper", this::handleWhisper);

            server.start();
            plugin.getLogger().info("HTTP API started on port " + port);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to start HTTP server: " + e.getMessage());
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    // --- Auth check ---
    private boolean checkAuth(HttpExchange exchange) {
        String secret = plugin.getConfig().getString("secret", "changeme");
        String provided = exchange.getRequestHeaders().getFirst("X-Bridge-Secret");
        if (provided == null || !provided.equals(secret)) {
            sendJson(exchange, 403, "{\"error\":\"unauthorized\"}");
            return false;
        }
        return true;
    }

    // --- Health ---
    private void handleHealth(HttpExchange exchange) throws IOException {
        String json = String.format(
            "{\"status\":\"ok\",\"players\":%d,\"tps\":%.1f}",
            Bukkit.getOnlinePlayers().size(),
            Bukkit.getTPS()[0]
        );
        sendJson(exchange, 200, json);
    }

    // --- Plugin list ---
    private void handlePluginList(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;
        List<String> plugins = plugin.getConfigReader().listPlugins();
        String json = "[" + plugins.stream().map(p -> "\"" + escapeJson(p) + "\"").collect(Collectors.joining(",")) + "]";
        sendJson(exchange, 200, json);
    }

    // --- Config reader ---
    // GET /api/config/PluginName
    // GET /api/config/PluginName/some.path.here
    // GET /api/config/PluginName?file=somefile.yml
    private void handleConfig(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;

        String path = exchange.getRequestURI().getPath();
        String[] parts = path.replace("/api/config/", "").split("/", 2);

        if (parts.length == 0 || parts[0].isEmpty()) {
            sendJson(exchange, 400, "{\"error\":\"Plugin name required. Use /api/config/PluginName\"}");
            return;
        }

        String pluginName = parts[0];

        // Check for ?file= parameter
        String query = exchange.getRequestURI().getQuery();
        if (query != null && query.startsWith("file=")) {
            String fileName = query.substring(5);
            Map<String, Object> result = plugin.getConfigReader().readFile(pluginName, fileName);
            sendJson(exchange, 200, mapToJson(result));
            return;
        }

        if (parts.length > 1 && !parts[1].isEmpty()) {
            String configPath = parts[1].replace("/", ".");
            Object result = plugin.getConfigReader().readConfigPath(pluginName, configPath);
            if (result instanceof Map) {
                sendJson(exchange, 200, mapToJson((Map<String, Object>) result));
            } else {
                sendJson(exchange, 200, "{\"value\":" + valueToJson(result) + "}");
            }
        } else {
            Map<String, Object> result = plugin.getConfigReader().readConfig(pluginName);
            sendJson(exchange, 200, mapToJson(result));
        }
    }

    // --- Online players ---
    private void handlePlayers(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;

        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!first) sb.append(",");
            sb.append(String.format(
                "{\"name\":\"%s\",\"uuid\":\"%s\",\"health\":%.1f,\"level\":%d,\"world\":\"%s\"}",
                escapeJson(p.getName()),
                p.getUniqueId().toString(),
                p.getHealth(),
                p.getLevel(),
                escapeJson(p.getWorld().getName())
            ));
            first = false;
        }
        sb.append("]");
        sendJson(exchange, 200, sb.toString());
    }

    // --- Player info ---
    // GET /api/player/PlayerName
    private void handlePlayerInfo(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;

        String path = exchange.getRequestURI().getPath();
        String playerName = path.replace("/api/player/", "").trim();

        if (playerName.isEmpty()) {
            sendJson(exchange, 400, "{\"error\":\"Player name required\"}");
            return;
        }

        // Check online first
        Player online = Bukkit.getPlayerExact(playerName);
        if (online != null) {
            int playTimeTicks = online.getStatistic(Statistic.PLAY_ONE_MINUTE);
            int playTimeHours = playTimeTicks / 20 / 3600;

            String json = String.format(
                "{\"name\":\"%s\",\"uuid\":\"%s\",\"online\":true,\"health\":%.1f,\"level\":%d," +
                "\"world\":\"%s\",\"playTimeHours\":%d,\"firstPlayed\":%d,\"lastPlayed\":%d," +
                "\"x\":%.0f,\"y\":%.0f,\"z\":%.0f,\"deaths\":%d}",
                escapeJson(online.getName()),
                online.getUniqueId().toString(),
                online.getHealth(),
                online.getLevel(),
                escapeJson(online.getWorld().getName()),
                playTimeHours,
                online.getFirstPlayed(),
                System.currentTimeMillis(),
                online.getLocation().getX(),
                online.getLocation().getY(),
                online.getLocation().getZ(),
                online.getStatistic(Statistic.DEATHS)
            );
            sendJson(exchange, 200, json);
            return;
        }

        // Check offline
        @SuppressWarnings("deprecation")
        OfflinePlayer offline = Bukkit.getOfflinePlayer(playerName);
        if (offline.hasPlayedBefore()) {
            String json = String.format(
                "{\"name\":\"%s\",\"uuid\":\"%s\",\"online\":false," +
                "\"firstPlayed\":%d,\"lastPlayed\":%d}",
                escapeJson(offline.getName() != null ? offline.getName() : playerName),
                offline.getUniqueId().toString(),
                offline.getFirstPlayed(),
                offline.getLastPlayed()
            );
            sendJson(exchange, 200, json);
        } else {
            sendJson(exchange, 404, "{\"error\":\"Player not found\"}");
        }
    }

    // --- Chat (send as virtual player) ---
    // POST /api/chat { "message": "text" }
    private void handleChat(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;
        if (!exchange.getRequestMethod().equals("POST")) {
            sendJson(exchange, 405, "{\"error\":\"POST required\"}");
            return;
        }

        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String message = extractJsonString(body, "message");

        if (message == null || message.isEmpty()) {
            sendJson(exchange, 400, "{\"error\":\"message field required\"}");
            return;
        }

        plugin.getChatBridge().sendChat(message);
        sendJson(exchange, 200, "{\"ok\":true}");
    }

    // --- Whisper ---
    // POST /api/whisper { "target": "PlayerName", "message": "text" }
    private void handleWhisper(HttpExchange exchange) throws IOException {
        if (!checkAuth(exchange)) return;
        if (!exchange.getRequestMethod().equals("POST")) {
            sendJson(exchange, 405, "{\"error\":\"POST required\"}");
            return;
        }

        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String target = extractJsonString(body, "target");
        String message = extractJsonString(body, "message");

        if (target == null || message == null || target.isEmpty() || message.isEmpty()) {
            sendJson(exchange, 400, "{\"error\":\"target and message fields required\"}");
            return;
        }

        plugin.getChatBridge().sendWhisper(target, message);
        sendJson(exchange, 200, "{\"ok\":true}");
    }

    // --- Helpers ---
    private void sendJson(HttpExchange exchange, int code, String json) {
        try {
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        } catch (IOException e) {
            // Connection may have closed
        }
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    // Simple JSON string extractor (avoids needing Gson dependency)
    private String extractJsonString(String json, String key) {
        String search = "\"" + key + "\"";
        int idx = json.indexOf(search);
        if (idx < 0) return null;
        int colonIdx = json.indexOf(":", idx + search.length());
        if (colonIdx < 0) return null;
        int startQuote = json.indexOf("\"", colonIdx + 1);
        if (startQuote < 0) return null;
        int endQuote = startQuote + 1;
        while (endQuote < json.length()) {
            char c = json.charAt(endQuote);
            if (c == '"' && json.charAt(endQuote - 1) != '\\') break;
            endQuote++;
        }
        if (endQuote >= json.length()) return null;
        return json.substring(startQuote + 1, endQuote)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    @SuppressWarnings("unchecked")
    private String mapToJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (!first) sb.append(",");
            sb.append("\"").append(escapeJson(entry.getKey())).append("\":");
            sb.append(valueToJson(entry.getValue()));
            first = false;
        }
        sb.append("}");
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private String valueToJson(Object value) {
        if (value == null) return "null";
        if (value instanceof Map) return mapToJson((Map<String, Object>) value);
        if (value instanceof List<?> list) {
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(valueToJson(list.get(i)));
            }
            sb.append("]");
            return sb.toString();
        }
        if (value instanceof Number || value instanceof Boolean) return value.toString();
        return "\"" + escapeJson(value.toString()) + "\"";
    }
}
