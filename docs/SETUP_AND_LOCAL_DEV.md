# Local Setup & Development Guide

This guide walks through configuring and running the entire ecosystem locally from scratch.

---

## 1. Prerequisites

- **Node.js**: v22.5+ or v24+/v26+ (this project uses built-in `node:sqlite` for zero-setup local databases and was verified on Node v26.5.0).
- **Java Development Kit**: **Java 25** (required by Paper `26.1.2`) if compiling the Minecraft plugin locally.
- **PaperMC 26.1.2 Server** (or an MCServerHost Free Paper 26.1.2 server) for in-game testing.
- A **Discord Account** and a test Discord Server where you have `Manage Server` / `Administrator` permissions.

---

## 2. Install Dependencies

From the project root:

```bash
npm --prefix backend install
npm --prefix discord-bot install
npm --prefix website install
```

---

## 3. Create the Discord Application, Bot & OAuth2

1. Open the [Discord Developer Portal](https://discord.com/developers/applications) and click **New Application**.
2. Go to **OAuth2 → General**:
   - Copy **Client ID** (`DISCORD_CLIENT_ID`).
   - Reset/copy **Client Secret** (`DISCORD_CLIENT_SECRET`).
   - Under **Redirects**, add:
     - Local: `http://localhost:4000/api/auth/discord/callback`
     - Production (later): `https://your-backend-domain.com/api/auth/discord/callback`
3. Go to **Bot**:
   - Click **Reset Token** and copy your **Bot Token** (`DISCORD_TOKEN`).
   - Enable **MESSAGE CONTENT INTENT** under *Privileged Gateway Intents* (required for reading messages in the Minecraft ↔ Discord chat bridge channel).
4. Invite the Bot to your Discord Server:
   - Go to **OAuth2 → URL Generator**.
   - Scopes: `bot`, `applications.commands`.
   - Bot Permissions: `View Channels`, `Send Messages`, `Embed Links`, `Read Message History`, `Manage Roles` (optional, only if using the Linked Member auto-role).
   - Open the generated URL and authorize your server.
5. Copy your Discord Server **Guild ID** and your own **Discord User ID** (enable *Developer Mode* in Discord User Settings → Advanced, then right-click your server / your username → Copy ID).

---

## 4. Configure Environment Variables

Generate three strong random secrets (you can run this in PowerShell or Bash):

```bash
node -e "console.log('JWT:', require('crypto').randomBytes(48).toString('hex')); console.log('PLUGIN:', require('crypto').randomBytes(32).toString('hex')); console.log('BOT:', require('crypto').randomBytes(32).toString('hex'));"
```

### A. Backend (`backend/.env`)

Copy `backend/.env.example` to `backend/.env` and fill in your values:

```env
PORT=4000
NODE_ENV=development
DATABASE_URL=file:./data/vespera.db

FRONTEND_URL=http://localhost:5173
CORS_ORIGINS=http://localhost:5173

JWT_SECRET=<your-jwt-secret>
PLUGIN_API_KEY=<your-plugin-key>
BOT_API_KEY=<your-bot-key>

DISCORD_CLIENT_ID=<your-discord-client-id>
DISCORD_CLIENT_SECRET=<your-discord-client-secret>
DISCORD_REDIRECT_URI=http://localhost:4000/api/auth/discord/callback
DISCORD_GUILD_ID=<your-discord-guild-id>
DISCORD_INVITE_URL=https://discord.gg/your-invite

# Your Discord User ID so you receive Admin Dashboard access automatically
ADMIN_DISCORD_IDS=<your-discord-user-id>

MC_SERVER_NAME=Vespera SMP
MC_SERVER_IP=play.vespera.gg
MC_SERVER_VERSION=26.1.2
MC_SERVER_SOFTWARE=Paper
```

### B. Discord Bot (`discord-bot/.env`)

Copy `discord-bot/.env.example` to `discord-bot/.env`:

```env
DISCORD_TOKEN=<your-discord-bot-token>
DISCORD_CLIENT_ID=<your-discord-client-id>
DISCORD_GUILD_ID=<your-discord-guild-id>

BACKEND_URL=http://localhost:4000
BOT_API_KEY=<same-BOT_API_KEY-as-backend>

WEBSITE_URL=http://localhost:5173
MC_SERVER_IP=play.vespera.gg
AUTO_DEPLOY_COMMANDS=true
```

### C. Website (`website/.env`)

Copy `website/.env.example` to `website/.env`:

```env
VITE_API_URL=http://localhost:4000
```

---

## 5. Run Everything Locally

Open three terminals from the repository root:

1. **Start Backend**:
   ```bash
   npm run dev:backend
   ```
   Verify health at `http://localhost:4000/api/public/health`.

2. **Start Discord Bot**:
   ```bash
   npm run dev:bot
   ```
   On startup, it registers all 10 slash commands (`/mcstatus`, `/players`, `/serverinfo`, `/player`, `/leaderboard`, `/link`, `/unlink`, `/playtime`, `/help`, `/setup`) and connects to `/ws/bot`.

3. **Start Website**:
   ```bash
   npm run dev:web
   ```
   Open `http://localhost:5173`.

4. **Configure Discord Channels**:
   - In your Discord server, run `/setup channels` to assign channels for chat bridge, join/leave logs, server status, announcements, and admin logs (or configure them in the Website Admin Dashboard at `/admin`).

---

## 6. Build & Run Tests

```bash
npm run build:all
npm run test:backend
npm run test:bot
```

To build the Minecraft Paper `26.1.2` plugin JAR (with Java 25 installed):

```bash
cd minecraft-plugin
mvn clean package
```

The output JAR is created at `minecraft-plugin/target/VesperaBridge-1.0.0.jar` (or use `./gradlew build` for `build/libs/VesperaBridge-1.0.0.jar`).
