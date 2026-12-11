# Production Deployment & Integration Guide

This project is architected specifically around **free-tier hosting constraints**:
- **No paid APIs or paid services** required.
- **No ephemeral local filesystem reliance** in production (uses managed free PostgreSQL).
- **Graceful handling of sleeping free backends** (plugin retry queue + WebSocket reconnect + HTTP poll fallback).
- **Zero open ports required** on MCServerHost Free or on the Discord bot's host machine (both connect outbound via HTTPS + WSS).

---

## 1. Free-Tier PostgreSQL Database (Neon or Supabase)

Because free PaaS containers (Render, Koyeb, etc.) wipe local disk storage on redeploy/sleep, use a managed free PostgreSQL database:

1. Create a free project on **[Neon.tech](https://neon.tech)** (or **[Supabase](https://supabase.com)**).
2. Copy the PostgreSQL connection string (`postgresql://user:password@ep-xxx.aws.neon.tech/neondb?sslmode=require`).
3. You do **not** need to run manual SQL scripts—on startup, the backend automatically executes versioned migrations (`backend/src/db/migrations.ts`) and seeds initial rows safely.

### Backups & Recovery
- Neon provides point-in-time branch snapshots on the free tier.
- You can also export backups anytime via `pg_dump "$DATABASE_URL" > backup.sql`.

---

## 2. Deploy the Central Backend (Render / Koyeb / Railway)

1. Push your repository to GitHub.
2. Create a new **Web Service** pointing to the `backend` directory:
   - **Root Directory**: `backend`
   - **Build Command**: `npm install && npm run build`
   - **Start Command**: `npm start`
   - **Health Check Path**: `/api/public/health`
3. Set Environment Variables on the host:
   - `NODE_ENV=production`
   - `DATABASE_URL=<your-neon-or-supabase-postgresql-url>`
   - `FRONTEND_URL=https://your-site.vercel.app`
   - `CORS_ORIGINS=https://your-site.vercel.app`
   - `JWT_SECRET=<strong-random-hex>`
   - `PLUGIN_API_KEY=<strong-random-hex>`
   - `BOT_API_KEY=<strong-random-hex>`
   - `DISCORD_CLIENT_ID=<client-id>`
   - `DISCORD_CLIENT_SECRET=<client-secret>`
   - `DISCORD_REDIRECT_URI=https://your-backend.onrender.com/api/auth/discord/callback`
   - `DISCORD_GUILD_ID=<guild-id>`
   - `DISCORD_INVITE_URL=https://discord.gg/your-invite`
   - `ADMIN_DISCORD_IDS=<your-discord-user-id>`
   - `MC_SERVER_NAME=Vespera SMP`
   - `MC_SERVER_IP=your-mc-ip.mcserverhost.com`
4. **Important**: Add `https://your-backend.onrender.com/api/auth/discord/callback` to **Discord Developer Portal → OAuth2 → Redirects**.

> **Free-Tier Sleep Note**: Free PaaS instances may sleep after ~15 minutes of inactivity if no traffic arrives. While the Minecraft server is online, the Paper plugin's periodic heartbeat keeps the backend warm automatically; if the MC server is also offline, the first web request may take ~20-30s to cold-start.

---

## 3. Deploy the Website to Vercel

1. In [Vercel](https://vercel.com), import your GitHub repository.
2. Set **Root Directory** to `website`.
   - Framework Preset: **Vite**
   - Build Command: `npm run build`
   - Output Directory: `dist`
   - (`website/vercel.json` is already included so SPA client routes like `/dashboard`, `/admin`, `/players/Steve` rewrite cleanly to `/index.html`.)
3. Add Environment Variable in Vercel Project Settings:
   - `VITE_API_URL=https://your-backend.onrender.com`
4. Deploy and copy your Vercel URL (e.g. `https://vespera-smp.vercel.app`) back into the Backend's `FRONTEND_URL` and `CORS_ORIGINS`.

---

## 4. Install the Minecraft Plugin on MCServerHost Free (Paper 26.1.2)

MCServerHost Free does not grant SSH/root access or extra inbound ports. `VesperaBridge` works completely within those restrictions using only outbound HTTPS/WSS.

1. Build (or grab) `VesperaBridge-1.0.0.jar` from `minecraft-plugin/target/VesperaBridge-1.0.0.jar` (Maven) or `minecraft-plugin/build/libs/VesperaBridge-1.0.0.jar` (Gradle).
2. Open your **MCServerHost** control panel → ensure server software is **Paper 26.1.2** (Java 25).
3. Open **File Manager** → navigate to `/plugins/` → upload `VesperaBridge-1.0.0.jar`.
4. Start (or restart) the Minecraft server once so `plugins/VesperaBridge/config.yml` is generated.
5. Open `/plugins/VesperaBridge/config.yml` in the MCServerHost File Manager and configure:
   ```yaml
   backend:
     url: "https://your-backend.onrender.com"
     api-key: "<same-PLUGIN_API_KEY-from-backend>"
     timeout-seconds: 10
   ```
6. Run `/vespera reload` in the MCServerHost console (or restart the server).
7. Verify connection in console with `/vespera status`:
   - `WebSocket: Connected`
   - `Last Backend Sync: Xs ago`

---

## 5. Run the Discord Bot (Home PC First → Cloud Host Later)

Because the bot initiates outbound connections to Discord Gateway and your Backend WebSocket, it requires **no port forwarding**.

### Running on Your Computer Initially
1. Build once: `npm --prefix discord-bot run build`
2. Configure `discord-bot/.env` with `BACKEND_URL=https://your-backend.onrender.com`, `WEBSITE_URL=https://your-site.vercel.app`, `BOT_API_KEY`, `DISCORD_TOKEN`, `DISCORD_CLIENT_ID`, `DISCORD_GUILD_ID`.
3. Run `npm --prefix discord-bot start` (or keep it running in the background with `pm2`: `pm2 start dist/index.js --name vespera-bot`).

### Moving to a Cloud Host Later
- Deploy the `discord-bot/` folder as a **Background Worker** (Railway, Fly.io, Oracle Cloud Free Tier, or a small VPS) with:
  - Build: `npm install && npm run build`
  - Start: `npm start`

---

## 6. Troubleshooting Common Issues

| Symptom | Likely Cause | Fix |
| :--- | :--- | :--- |
| Website shows CORS error in browser console | `FRONTEND_URL` / `CORS_ORIGINS` mismatch | Ensure exact `https://...` origin (no trailing slash) is set in Backend env |
| Discord OAuth2 says `Invalid redirect_uri` | Redirect URL missing in Discord Portal | Add exact `DISCORD_REDIRECT_URI` to Discord Developer Portal → OAuth2 → Redirects |
| `/admin` redirects back to `/dashboard` | User does not have `admin` role | Add your Discord User ID to `ADMIN_DISCORD_IDS` in backend `.env` and sign in again |
| Plugin shows `WebSocket: Disconnected` | Wrong `backend.url` or `api-key`, or backend sleeping | Verify `config.yml`, test `/api/public/health`, wait 30s for free host wake-up, run `/vespera reload` |
| Discord chat messages don't appear in Minecraft | `chatChannelId` not configured or Message Content Intent disabled | Enable **Message Content Intent** in Discord Portal and run `/setup channels chat:#channel` |
| Minecraft server stuck "Online" after host force-kill | Heartbeat stopped abruptly | Backend watchdog automatically marks server offline & closes sessions after `HEARTBEAT_TIMEOUT_SECONDS` (default 90s) |
