package com.cobblecommons.bridge;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.*;

public class ConfigReader {

    private final CobbleBridge plugin;
    private final List<String> allowedConfigs;
    private final List<String> blacklistPaths;

    public ConfigReader(CobbleBridge plugin) {
        this.plugin = plugin;
        this.allowedConfigs = plugin.getConfig().getStringList("allowed-configs");
        this.blacklistPaths = plugin.getConfig().getStringList("config-blacklist-paths");
    }

    /**
     * List available plugin configs
     */
    public List<String> listPlugins() {
        List<String> available = new ArrayList<>();
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null || !pluginsDir.isDirectory()) return available;

        for (File dir : Objects.requireNonNull(pluginsDir.listFiles(File::isDirectory))) {
            File configFile = new File(dir, "config.yml");
            if (configFile.exists()) {
                String name = dir.getName();
                if (isAllowed(name)) {
                    available.add(name);
                }
            }
        }
        Collections.sort(available);
        return available;
    }

    /**
     * Read a plugin's config.yml, with security filtering
     */
    public Map<String, Object> readConfig(String pluginName) {
        if (!isAllowed(pluginName)) {
            return Map.of("error", "Plugin not in allowed list");
        }

        File configFile = new File(
            plugin.getDataFolder().getParentFile(),
            pluginName + File.separator + "config.yml"
        );

        if (!configFile.exists()) {
            return Map.of("error", "Config file not found for " + pluginName);
        }

        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(configFile);
            Map<String, Object> result = sectionToMap(yaml, "");
            return result;
        } catch (Exception e) {
            return Map.of("error", "Failed to read config: " + e.getMessage());
        }
    }

    /**
     * Read a specific path within a plugin's config
     */
    public Object readConfigPath(String pluginName, String path) {
        if (!isAllowed(pluginName)) {
            return Map.of("error", "Plugin not in allowed list");
        }

        if (isBlacklisted(path)) {
            return Map.of("error", "Path is restricted");
        }

        File configFile = new File(
            plugin.getDataFolder().getParentFile(),
            pluginName + File.separator + "config.yml"
        );

        if (!configFile.exists()) {
            return Map.of("error", "Config file not found for " + pluginName);
        }

        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(configFile);
            Object value = yaml.get(path);
            if (value == null) {
                return Map.of("error", "Path not found: " + path);
            }
            if (value instanceof ConfigurationSection section) {
                return sectionToMap(section, path);
            }
            return value;
        } catch (Exception e) {
            return Map.of("error", "Failed to read config path: " + e.getMessage());
        }
    }

    /**
     * Read any YAML file from a plugin folder (e.g. "Lands/languages/en.yml")
     */
    public Map<String, Object> readFile(String pluginName, String fileName) {
        if (!isAllowed(pluginName)) {
            return Map.of("error", "Plugin not in allowed list");
        }

        // Security: prevent directory traversal
        if (fileName.contains("..") || fileName.startsWith("/")) {
            return Map.of("error", "Invalid file path");
        }

        File file = new File(
            plugin.getDataFolder().getParentFile(),
            pluginName + File.separator + fileName
        );

        if (!file.exists() || !file.isFile()) {
            return Map.of("error", "File not found: " + fileName);
        }

        if (!file.getName().endsWith(".yml") && !file.getName().endsWith(".yaml")) {
            return Map.of("error", "Only YAML files can be read");
        }

        try {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            return sectionToMap(yaml, "");
        } catch (Exception e) {
            return Map.of("error", "Failed to read file: " + e.getMessage());
        }
    }

    private boolean isAllowed(String pluginName) {
        if (allowedConfigs.isEmpty()) return true;
        return allowedConfigs.stream().anyMatch(a -> a.equalsIgnoreCase(pluginName));
    }

    private boolean isBlacklisted(String path) {
        String lower = path.toLowerCase();
        return blacklistPaths.stream().anyMatch(b -> lower.contains(b.toLowerCase()));
    }

    private Map<String, Object> sectionToMap(ConfigurationSection section, String parentPath) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            String fullPath = parentPath.isEmpty() ? key : parentPath + "." + key;

            if (isBlacklisted(fullPath) || isBlacklisted(key)) continue;

            Object value = section.get(key);
            if (value instanceof ConfigurationSection sub) {
                map.put(key, sectionToMap(sub, fullPath));
            } else {
                map.put(key, value);
            }
        }
        return map;
    }
}
