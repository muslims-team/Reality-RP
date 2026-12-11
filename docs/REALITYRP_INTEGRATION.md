# RealityRP — Economy, Custom Regeneration & Client HUD Guide

Complete installation, configuration, and architectural reference for **RealityRP** on **Paper 26.1.2** + **Fabric 26.1.2**.

---

## 1. Build Artifacts

| Component | Output Path | Target Version |
| :--- | :--- | :--- |
| Paper Plugin | `minecraft-plugin/target/realityrp-plugin-1.0.0.jar` | Paper `26.1.2` (Java 25) |
| Fabric Client Mod | `fabric-mod/build/libs/realityrp-mod-1.0.0.jar` | Minecraft `26.1.2` + Fabric Loader `0.20.1+` + Fabric API `0.155.4+26.1.2+` (Java 25) |

### Building Both JARs

```powershell
# Paper Plugin
mvn -f minecraft-plugin/pom.xml clean package

# Fabric Client Mod
cd fabric-mod
.\gradlew.bat clean build
```

---

## 2. Database Integration (`003_realityrp_economy`)

The RealityRP economy reuses the **existing database** configured by `backend/` (`SQLite` in development at `backend/data/vespera.db` or `PostgreSQL` via `DATABASE_URL` in production). No secondary database is created.

Migration `003_realityrp_economy` in `backend/src/db/migrations.ts`:
- Preserves all existing `players`, `users`, `linked_accounts`, and `player_stats` records without reset.
- Extends `players` with:
  - `wallet_cents BIGINT NOT NULL DEFAULT 0`
  - `bank_cents BIGINT NOT NULL DEFAULT 0`
  - `economy_initialized INTEGER NOT NULL DEFAULT 0`
  - `economy_updated_at TEXT`
- Creates `economy_transactions` (`id`, `idempotency_key UNIQUE`, `tx_type`, `actor_uuid`, `target_uuid`, `amount_cents`, `wallet_after_cents`, `bank_after_cents`, `note`, `created_at`) plus index `idx_econ_tx_actor`.

### Backend API Endpoints (`/api/plugin/economy/*`, authenticated by `X-Plugin-Key`)
- `POST /api/plugin/economy/account` — Synchronizes or initializes a player's wallet/bank balance once (`economy_initialized = 1`).
- `POST /api/plugin/economy/deposit` — Atomic SQL transaction moving cents from `wallet_cents` to `bank_cents` with idempotency support.
- `POST /api/plugin/economy/withdraw` — Atomic SQL transaction moving cents from `bank_cents` to `wallet_cents` with idempotency support.
- `POST /api/plugin/economy/pay` — Atomic wallet-to-wallet transfer between two players using `transactionId` idempotency and conditional `WHERE wallet_cents >= ?` balance guard to prevent double-spend races.

---

## 3. Paper Plugin Installation & Configuration (`plugins/RealityRP/config.yml`)

Copy `realityrp-plugin-1.0.0.jar` into Paper's `plugins/` folder and start the server to generate `plugins/RealityRP/config.yml`.

> [!NOTE]
> Migrating from an older `VesperaBridge` installation: point `plugins/RealityRP/config.yml` `backend.url` and `backend.api-key` to your existing backend.

### Economy Commands
All monetary calculations run server-side in integer cents (`long`) and synchronize immediately to the player's HUD on completion:
- `/balance` (alias `/bal`) — View both Wallet and Bank balances.
- `/wallet` — View Wallet balance.
- `/bank` — View Bank balance.
- `/deposit <amount|all>` (alias `/dep`) — Deposit money from Wallet into Bank.
- `/withdraw <amount|all>` (alias `/wd`) — Withdraw money from Bank into Wallet.
- `/pay <player> <amount>` — Send Wallet money to another registered player (also works cleanly with tab completion for online players).
- `/hud` — Opens the client-side HUD customization screen (works as both server command via `realityrp:open_hud` and local Fabric client command).
- `/realityrp <status|reload|clearcache>` (aliases `/rrp`, `/vespera`) — Admin diagnostics and reload.

### Configuration Sections (`config.yml`)

```yaml
economy:
  currency-symbol: "$"
  starting-wallet: 0.0
  starting-bank: 0.0
  min-transaction: 1.0
  max-transaction: 1000000000.0

health-regen:
  enabled: true
  percent-per-interval: 4.0
  interval-seconds: 4.0
  min-food-level: 18

client-mod:
  require-mod: false
  warn-incompatible-version: true
```

---

## 4. Custom Server-Authoritative Health Regeneration

Implemented in `gg.realityrp.plugin.health.CustomRegenManager`:
- Suppresses vanilla natural regeneration (`EntityRegainHealthEvent.RegainReason.SATIATED` and `REGEN`) when `health-regen.enabled` is `true` (while preserving golden apples, potions, and beacon effects).
- Every `interval-seconds` (default `4.0s`), for each online player:
  - Skips dead/creative/spectator players, full-health players (`health >= maxHealth`), or players with `foodLevel < min-food-level` (default `18`).
  - Restores `percent-per-interval%` (default `4.0%`) of `Attribute.MAX_HEALTH`, clamped strictly to `<= maxHealth`.
  - Pushes an immediate HUD health update to the client mod whenever health changes.

---

## 5. Fabric Client Mod & HUD (`realityrp-mod-1.0.0.jar`)

Install Fabric Loader `0.20.1+`, Fabric API `0.155.4+26.1.2+`, and `realityrp-mod-1.0.0.jar` into `.minecraft/mods/`.

### Client Config Files (`.minecraft/config/`)
- `realityrp-client.json` — Backend URL for Discord authentication & avatar fetching (auto-migrates `vespera-discord-auth.json` if present).
- `realityrp-session.json` — Persisted client session & cached account snapshot (auto-migrates `vespera-discord-session.json`).
- `realityrp-hud.json` — Persisted HUD customization (`enabled`, `showWallet`, `showBank`, `showHealth`, `showHunger`, `showBackground`, `scale`, `offsetX`, `offsetY`).

### HUD Layout & Customization (`/hud`)
Positioned by default on the **right side slightly above vertical center** (`36%` screen height, `14px` right margin) so vanilla hotbar, boss bars, and chat remain unobstructed:
- Top rows: **Wallet** (`wallet_coins.png`) & **Bank** (`bank_landmark.png`) with animated number roll and temporary delta indicator (`+amount` / `-amount`).
- Bottom row (side-by-side): Circular **Health** gauge (`health_heart.png` + `%`) and Circular **Hunger** gauge (`hunger_drumstick.png` + `%`) with smooth progress interpolation.
- Run `/hud` anytime in-game to toggle HUD visibility, individual elements, subtle backdrop, scale (`0.65x`–`1.50x`), X/Y offset adjustments, and Reset Defaults.

### Server ↔ Client Protocol (`PROTOCOL_VERSION = 1`)
Registered plugin channels on `realityrp:*`:
- `realityrp:hud_sync` *(S2C)* — JSON state carrying `protocol`, `walletCents`, `bankCents`, `currencySymbol`, `healthPercent`, `hungerPercent`.
- `realityrp:open_hud` *(S2C)* — Server-triggered command to open `HudSettingsScreen` on `/hud`.
- `realityrp:client_hello` *(C2S)* — Sent on join to identify mod protocol version for compatibility logging/warnings.

### Icon Assets License
HUD PNG icons under `assets/realityrp/textures/gui/hud/` were generated from Lucide SVG paths (ISC License). Attribution is preserved in `fabric-mod/src/main/resources/ASSETS_LICENSE.txt`.
