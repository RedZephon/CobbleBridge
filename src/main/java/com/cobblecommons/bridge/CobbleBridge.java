package com.cobblecommons.bridge;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public class CobbleBridge extends JavaPlugin {

    private static CobbleBridge instance;
    private BridgeHttpServer httpServer;
    private EventForwarder eventForwarder;
    private ChatBridge chatBridge;
    private ConfigReader configReader;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        configReader = new ConfigReader(this);
        chatBridge = new ChatBridge(this);
        eventForwarder = new EventForwarder(this);

        getServer().getPluginManager().registerEvents(eventForwarder, this);

        int port = getConfig().getInt("http-port", 3101);
        httpServer = new BridgeHttpServer(this, port);
        httpServer.start();

        getLogger().info("CobbleBridge enabled on port " + port);
        getLogger().info("Bot app URL: " + getConfig().getString("bot-app-url", "http://localhost:3100"));
    }

    @Override
    public void onDisable() {
        if (httpServer != null) {
            httpServer.stop();
        }
        getLogger().info("CobbleBridge disabled");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("cobblebridge")) return false;
        if (!sender.hasPermission("cobblebridge.admin")) {
            sender.sendMessage("No permission.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            configReader = new ConfigReader(this);
            chatBridge = new ChatBridge(this);
            sender.sendMessage("[CobbleBridge] Config reloaded.");
            return true;
        }
        sender.sendMessage("[CobbleBridge] Usage: /cobblebridge reload");
        return true;
    }

    public static CobbleBridge getInstance() { return instance; }
    public EventForwarder getEventForwarder() { return eventForwarder; }
    public ChatBridge getChatBridge() { return chatBridge; }
    public ConfigReader getConfigReader() { return configReader; }
}
