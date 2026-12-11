# Vespera Minecraft Ecosystem

A unified, production-oriented platform connecting **Minecraft (Paper 26.1.2)**, a **Discord Bot (`discord.js` v14)**, a **Modern React + Vite Website**, and a **Central Node.js + Express + WebSocket Backend**.

```
┌────────────────────────┐          HTTPS + WSS          ┌────────────────────────┐
│   Minecraft Server     │ ◄───────────────────────────► │    Central Backend     │
│  Paper 26.1.2 Plugin   │   X-Plugin-Key + Outbound WS  │  Node.js + Express     │
│  (MCServerHost Free)   │   (+ /api/plugin/poll fallback)│  WebSocket Hub (/ws/*) │
└────────────────────────┘                               │  SQLite (dev) /        │
                                                         │  PostgreSQL (prod)     │
┌────────────────────────┐          HTTPS + WSS          │                        │
│     Discord Bot        │ ◄───────────────────────────► │                        │
│  discord.js v14        │    X-Bot-Key + Outbound WS    │                        │
│  (Home PC or Cloud)    │                               │                        │
└────────────────────────┘                               └───────────▲────────────┘
                                                                     │ HTTPS + WSS
                                                                     │ Discord OAuth2 + JWT
                                                         ┌───────────▼────────────┐
                                                         │     React Website      │
                                                         │   Vite + Tailwind CSS  │
                                                         │       (Vercel)         │
                                                         └────────────────────────┘
```

---

## Repository Structure

| Directory | Purpose | Stack |
| :--- | :--- | :--- |
| `backend/` | Central REST API, WebSocket hub, Discord OAuth2, account linking, DB migrations | Node.js, TypeScript, Express, `ws`, `pg` / `node:sqlite`, Zod |
| `minecraft-plugin/` | RealityRP Paper `26.1.2` plugin (`realityrp-plugin-1.0.0.jar`) — Economy, 4%/4s Regen, HUD Sync, Discord Auth | Java 25, Paper API `26.1.2`, `java.net.http`, Kyori Adventure, Maven/Gradle |
| `fabric-mod/` | RealityRP Fabric `26.1.2` client mod (`realityrp-mod-1.0.0.jar`) — Custom HUD (`/hud`) & Discord OAuth UI | Java 25, Fabric Loader `0.20.1`, Fabric API `0.155.4+26.1.2` |
| `discord-bot/` | Slash commands, chat bridge, join/leave/status/news embeds | Node.js, TypeScript, `discord.js` v14, `ws` |
| `website/` | Public portal, live server telemetry, profiles, leaderboards, user & admin dashboards | React 19, Vite, TypeScript, Tailwind CSS v4 |
| `docs/` | Complete setup, Discord configuration, MCServerHost, Vercel, and troubleshooting guides | Markdown |

---

## Core Integrated Flows

1. **Live Server Telemetry & Playtime**:
   - The Paper plugin sends non-blocking async heartbeats, join/leave events, and batched combat/block deltas to the backend.
   - If the Minecraft server stops or misses heartbeats (e.g., free-tier host auto-sleep), the backend watchdog closes active sessions cleanly and broadcasts the offline transition.
2. **Bidirectional Account Linking**:
   - **Discord / Web → Minecraft**: Authenticate via Discord OAuth2 on the website (or `/link` in Discord) to generate a 10-minute `VSP-XXXXXX` code, then run `/link VSP-XXXXXX` in-game.
   - **Minecraft → Discord / Web**: Run `/link` in-game to get an `MC-XXXXXX` code, then enter it via `/link code:MC-XXXXXX` in Discord or on the Website Dashboard.
3. **Loop-Safe Two-Way Chat Bridge**:
   - Minecraft `AsyncChatEvent` → Plugin → Backend → Discord Bot (`allowedMentions: { parse: [] }`).
   - Discord `MessageCreate` (in configured chat channel, ignoring all bots/webhooks) → Backend → Plugin WebSocket (or `/api/plugin/poll` fallback) → `Bukkit.broadcast(...)` using MiniMessage `Placeholder.unparsed`.
4. **Announcements, Events & Admin Operations**:
   - Protected `/admin` dashboard allows creating/pinning/publishing news & events (which broadcast live to Discord & the website), managing linked accounts, configuring Discord channel IDs, and inspecting system/error logs.

---

## Documentation Index

- **[RealityRP Integration Guide](docs/REALITYRP_INTEGRATION.md)** — Economy commands & DB schema, custom 4%/4s health regen, Client HUD layout & `/hud` customization, and JAR installation.
- **[Discord Auth Setup & Build Guide](docs/DISCORD_AUTH_SETUP.md)** — Discord role verification, OAuth2 client login, and Paper/Fabric build steps.
- **[Local Setup & Development Guide](docs/SETUP_AND_LOCAL_DEV.md)** — Dependencies, environment variables, Discord Developer Portal setup, and running all services locally.
- **[Production Deployment Guide](docs/DEPLOYMENT.md)** — Free-tier PostgreSQL (Neon/Supabase), Backend hosting (Render/Koyeb), Website on Vercel, Discord Bot hosting, MCServerHost Free JAR installation, and troubleshooting.
