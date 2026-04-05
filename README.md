# CobbleBridge

A Paper plugin that bridges your Minecraft server with [MC Presence Bot](https://github.com/RedZephon/Minecraft-Present-Bot). Run an AI-powered virtual support bot, forward server events, and expose plugin configs — all without a real Minecraft account.

## Features

- **Virtual player chat** — send messages and whispers as a configurable bot identity with full color code support
- **Event forwarding** — push joins, quits, chat, deaths, advancements, and commands to MC Presence Bot over HTTP
- **Config reader API** — let the AI bot read whitelisted plugin configs to answer server questions
- **Player info API** — look up online/offline player stats, playtime, coordinates, and death count
- **Security** — shared-secret auth on all endpoints, config path blacklisting, directory traversal protection
- **Hot reload** — `/cobblebridge reload` applies config changes without restarting

## Requirements

- Paper 1.21+ (or any Paper fork like Purpur)
- Java 21+
- [MC Presence Bot](https://github.com/RedZephon/Minecraft-Present-Bot) running and reachable

## Setup

1. Build the plugin:
   ```bash
   ./gradlew jar
   ```

2. Copy `build/libs/CobbleBridge-1.0.0.jar` to your server's `plugins/` folder.

3. Start the server. CobbleBridge will generate `plugins/CobbleBridge/config.yml`.

4. Edit the config (see below), then run `/cobblebridge reload` or restart.

5. In MC Presence Bot, configure the bridge connection:
   - Set `BRIDGE_URL` to `http://<server-ip>:3101` (or whatever port you chose)
   - Set `BRIDGE_SECRET` to match the `secret` in your config.yml
   - Add a bot with type "bridge"

## Configuration

```yaml
# MC Presence Bot app URL (the Node.js app)
bot-app-url: "http://localhost:3100"

# HTTP server port for this plugin (bot app calls this)
http-port: 3101

# Shared secret for authentication (change this!)
secret: "changeme"

# Virtual support bot identity
virtual-player:
  enabled: true
  name: "CobbleBot"
  chat-format: "&d{name} &8» &7{message}"   # Supports & color codes

# Which events to forward to the bot app
events:
  player-join: true
  player-quit: true
  player-chat: true
  player-advancement: true
  player-death: true
  player-command: false       # disabled by default for privacy

# Which plugin configs the API can read (empty = allow all)
allowed-configs:
  - "Lands"
  - "LuckPerms"
  - "CMI"
  # ... add your plugins here

# Config paths to NEVER expose via API
config-blacklist-paths:
  - "database"
  - "mysql"
  - "password"
  - "secret"
  - "token"
  - "api-key"
  - "webhook"
```

## API Endpoints

All endpoints (except health) require the `X-Bridge-Secret` header.

| Method | Endpoint | Description |
|--------|----------|-------------|
| GET | `/api/health` | Server status, player count, TPS (no auth) |
| GET | `/api/players` | List online players with health, level, world |
| GET | `/api/player/{name}` | Detailed player info (playtime, coords, deaths) |
| GET | `/api/plugins` | List plugins with readable configs |
| GET | `/api/config/{plugin}` | Read a plugin's full config.yml |
| GET | `/api/config/{plugin}/{path}` | Read a specific config path |
| GET | `/api/config/{plugin}?file=path.yml` | Read any YAML file from a plugin folder |
| POST | `/api/chat` | Send a chat message as the virtual player |
| POST | `/api/whisper` | Send a whisper to a specific player |

### Examples

```bash
# Check server health
curl http://localhost:3101/api/health

# Get online players
curl -H "X-Bridge-Secret: changeme" http://localhost:3101/api/players

# Read a plugin config
curl -H "X-Bridge-Secret: changeme" http://localhost:3101/api/config/Lands

# Send chat as the virtual bot
curl -X POST http://localhost:3101/api/chat \
  -H "X-Bridge-Secret: changeme" \
  -H "Content-Type: application/json" \
  -d '{"message": "Hello everyone!"}'

# Whisper a player
curl -X POST http://localhost:3101/api/whisper \
  -H "X-Bridge-Secret: changeme" \
  -H "Content-Type: application/json" \
  -d '{"target": "PlayerName", "message": "Hey there!"}'
```

## Architecture

```
┌──────────────┐  events   ┌──────────────────┐
│  MC Server   │◄─────────►│  MC Presence Bot  │
│  (Paper)     │  HTTP     │  (Node.js)        │
│              │           └──────────────────┘
│  CobbleBridge│                 │
│  (plugin)    │◄────────────────┘
│              │  chat/whisper, config reads,
└──────────────┘  player lookups
```

**Event flow:** Player does something in-game &#8594; CobbleBridge forwards the event to MC Presence Bot &#8594; Bot processes it (AI response, greeting, Discord webhook) &#8594; Bot sends chat/whisper back through CobbleBridge &#8594; Message appears in-game as the virtual player.

## Building

```bash
# Build the plugin JAR
./gradlew jar

# Output: build/libs/CobbleBridge-1.0.0.jar
```

Requires Java 21+ and Gradle (wrapper included if you add one, otherwise use a system install).

## Commands & Permissions

| Command | Permission | Description |
|---------|------------|-------------|
| `/cobblebridge reload` | `cobblebridge.admin` | Reload config from disk |

The `cobblebridge.admin` permission defaults to OP.

## Security Notes

- **Always change the default secret** — `"changeme"` is not secure
- The config blacklist prevents the API from exposing database credentials, tokens, and other sensitive paths
- Directory traversal is blocked — file reads are sandboxed to plugin folders
- Only YAML files can be read through the file API
- Player command forwarding is disabled by default

## License

MIT
