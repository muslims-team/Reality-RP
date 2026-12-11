# Vespera Discord Authentication System — Setup, Build & Installation

## 1. Prerequisites

- **Node.js**: v22.5+ (verified on v26.5.0)
- **Java Development Kit**: **Java 25** (required for both Paper `26.1.2` and Fabric `26.1.2`)
- **PaperMC Server**: `26.1.2`
- **Minecraft Client**: `26.1.2` with **Fabric Loader `0.20.1+`** and **Fabric API `0.155.4+26.1.2+`**

---

## 2. Discord Developer Portal Configuration

1. Open your existing application in the [Discord Developer Portal](https://discord.com/developers/applications).
2. Under **Bot → Privileged Gateway Intents**, ensure BOTH are enabled:
   - **SERVER MEMBERS INTENT** (required for live guild membership and role-change detection)
   - **MESSAGE CONTENT INTENT** (required for chat relay and DM confirmation code replies)
3. Under **OAuth2 → General → Redirects**, keep your existing backend callback URL:
   - Local: `http://localhost:4000/api/auth/discord/callback`
   - Production: `https://your-backend-domain/api/auth/discord/callback`

---

## 3. Configuration Examples

### A. Backend (`backend/.env`)
Ensure `DISCORD_GUILD_ID` is set, and optionally configure default required roles:
```env
DISCORD_GUILD_ID=123456789012345678
DISCORD_REQUIRED_ROLE_IDS=987654321098765432
DISCORD_ROLE_MATCH_MODE=any
```
*(You can also configure `discordGuildId`, `requiredRoleIds`, and `roleMatchMode` dynamically via `/setup auth` in Discord or `PATCH /api/admin/bot-config`.)*

### B. Paper Plugin (`plugins/RealityRP/config.yml`)
```yaml
backend:
  url: "http://localhost:4000"
  api-key: "your-plugin-api-key"
  timeout-seconds: 10

access-control:
  enabled: true
  discord-guild-id: "123456789012345678"
  required-role-ids:
    - "987654321098765432"
  role-match-mode: "ANY" # ANY or ALL
  cache-duration-seconds: 60
  role-refresh-interval-seconds: 120
  fail-closed-on-backend-error: true
  require-discord-even-if-whitelisted: true
  messages:
    not-linked: "You must link your Minecraft account with Discord before joining."
    missing-role: "You do not have the required Discord role to access this server."
    not-member: "You must join our official Discord server first."
    blocked: "Your linked account is currently blocked from accessing this server."
    backend-unavailable: "Authentication service is temporarily unavailable. Please try again later."
    role-revoked-kick: "Your access was revoked because you no longer hold the required Discord role."
```

### C. Fabric Client Mod (`<minecraft-dir>/config/realityrp-client.json`)
Auto-generated on first launch (example also at `fabric-mod/realityrp-client.example.json`):
```json
{
  "backendUrl": "http://localhost:4000"
}
```
Point `backendUrl` to your production HTTPS backend URL when distributing the modpack/client mod.

---

## 4. Development & Production Builds

### Backend, Discord Bot, Website
```bash
npm install --prefix backend
npm install --prefix discord-bot
npm install --prefix website

npm run build:all
npm run test:backend
npm run test:bot
```

### Paper 26.1.2 Plugin (`realityrp-plugin-1.0.0.jar`)
Using Maven + Java 25:
```bash
cd minecraft-plugin
mvn clean package
```
Output JAR: `minecraft-plugin/target/realityrp-plugin-1.0.0.jar`

### Fabric 26.1.2 Client Mod (`realityrp-mod-1.0.0.jar`)
Using Gradle Wrapper + Java 25:
```bash
cd fabric-mod
./gradlew build   # on Windows: .\gradlew.bat build
```
Output JAR: `fabric-mod/build/libs/realityrp-mod-1.0.0.jar`

---

## 5. Installation Instructions

1. **Start Backend & Discord Bot**:
   - Run database migrations automatically on backend boot (`002_discord_auth_ecosystem` applies cleanly on existing SQLite or PostgreSQL databases).
   - Start `discord-bot` (`npm run dev:bot` or `npm --prefix discord-bot start`) so slash commands (`/setup`, `/authlookup`, `/unlink`) register.
2. **Install Paper Plugin**:
   - Copy `minecraft-plugin/target/realityrp-plugin-1.0.0.jar` into your Paper `26.1.2` server's `plugins/` folder.
   - Configure `plugins/RealityRP/config.yml` with `backend.url`, `backend.api-key`, `economy`, `health-regen`, and `access-control` settings, then restart or run `/realityrp reload`.
3. **Install Fabric Client Mod**:
   - Install Fabric Loader (`0.20.1+`) for Minecraft `26.1.2` and place **Fabric API (`0.155.4+26.1.2+`)** plus `fabric-mod/build/libs/realityrp-mod-1.0.0.jar` into `.minecraft/mods/`.
   - Launch Minecraft `26.1.2`, edit `.minecraft/config/realityrp-client.json` if pointing to a remote backend, and use the **Login with Discord** button in the top-right corner of the Main Menu or Multiplayer menu.
