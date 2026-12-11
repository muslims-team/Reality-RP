# Discord Authentication API Reference

This document covers the endpoints added to the existing Vespera Backend (`backend/`) to support the Fabric 26.1.2 Client Mod, Paper 26.1.2 role verification, and Discord Bot DM unlink confirmation.

---

## 1. Fabric Client Mod OAuth2 Endpoints (`/api/auth/client/*`)

All endpoints reuse the existing `DISCORD_REDIRECT_URI` (`/api/auth/discord/callback`) and are protected by `authLimiter`. No Discord Bot Token or OAuth Client Secret is ever sent to the client.

### `POST /api/auth/client/start`
Starts a 5-minute single-use client authentication transaction.
- **Request JSON**:
  ```json
  {
    "callbackPort": 54321,
    "username": "Steve"
  }
  ```
- **Response `200`**:
  ```json
  {
    "transactionId": "uuid",
    "challengeId": "40-char-hex-mojang-server-id",
    "pollSecret": "secret-for-this-transaction",
    "authorizeUrl": "https://discord.com/api/oauth2/authorize?...",
    "expiresAt": "2026-12-06T12:05:00.000Z"
  }
  ```

### `POST /api/auth/client/mc-proof`
Verifies Minecraft UUID ownership via Mojang's official `sessionserver.mojang.com/session/minecraft/hasJoined` after the client calls `MinecraftSessionService.joinServer(uuid, accessToken, challengeId)`.
- **Request JSON**: `{ "transactionId": "uuid", "pollSecret": "...", "username": "Steve" }`
- **Response `200`**: `{ "verified": true, "uuid": "normalized-uuid", "username": "Steve" }` (or `{ "verified": false, "reason": "MOJANG_PROOF_NOT_FOUND" }`).

### `POST /api/auth/client/exchange`
Consumes the single-use `code` returned to the Mod's `127.0.0.1:<callbackPort>/callback` loopback listener and issues a standard user JWT (`sub`, `tv`).
- **Request JSON**: `{ "transactionId": "uuid", "code": "...", "pollSecret": "..." }`
- **Response `200`**: `{ "token": "<jwt>", "user": { ... } }`

### `POST /api/auth/client/status`
Checks transaction status (`pending`, `completed`, `failed`, `expired`) using `pollSecret` without exposing tokens.
- **Request JSON**: `{ "transactionId": "uuid", "pollSecret": "..." }`

---

## 2. Authenticated Client Account & Unlink Endpoints (`/api/client/*`)

### `GET /api/client/account` *(Bearer JWT)*
Returns the authenticated Discord profile, linked Minecraft account (`uuid`, `username`), `linkingStatus` (`LINKED` | `UNLINKED` | `BLOCKED`), `verificationStatus`, `lastVerifiedAt`, and `avatarPath` (`/api/client/avatar`).

### `POST /api/client/account/refresh` *(Bearer JWT)*
Triggers a live Discord guild membership & role check through the connected Discord Bot, updates `users` & `linked_accounts` in the database, and returns the refreshed account snapshot plus `{ refresh: { liveRefreshed, botOnline, checkedAt } }`.

### `GET /api/client/avatar` *(Bearer JWT)*
Safely fetches and caches (5 minutes) the user's Discord avatar PNG (or Discord default embed avatar) on the backend and streams `image/png` bytes to the Fabric Mod.

### `POST /api/client/unlink/request` *(Bearer JWT)*
Creates a 5-minute single-use unlink transaction, hashes a cryptographically random `XXXX-XXXX` confirmation code, and sends `unlink:send_dm` to the Discord Bot.
- **Response `200`**: `{ "transactionId": "uuid", "txSecret": "...", "status": "pending", "expiresAt": "...", "message": "..." }`
- **Response `503`**: `BOT_UNAVAILABLE` if the Discord Bot is offline.

### `POST /api/client/unlink/status`
Polls unlink transaction status using `{ transactionId, txSecret }` (works even after the user's JWT is revoked on unlink completion).
- **Response `200`**: `{ "transactionId": "uuid", "status": "pending|completed|expired|cancelled|dm_failed", "dmDelivered": true, "attempts": 0, "lastError": null, "expiresAt": "..." }`

---

## 3. Paper Plugin Access-Control Endpoints (`/api/plugin/auth/*`)

Authenticated via `X-Plugin-Key`.

### `POST /api/plugin/auth/verify-join`
Authoritative check for `AsyncPlayerPreLoginEvent`.
- **Request JSON**:
  ```json
  {
    "uuid": "player-uuid",
    "username": "Steve",
    "guildId": "optional-override",
    "requiredRoleIds": ["optional-role-id"],
    "roleMatchMode": "any"
  }
  ```
- **Response `200`**:
  ```json
  {
    "authorized": true,
    "linked": true,
    "linkStatus": "active",
    "verificationStatus": "verified",
    "reason": "AUTHORIZED",
    "message": "Discord membership and role requirements verified.",
    "playerUuid": "...",
    "playerUsername": "Steve",
    "discordId": "...",
    "discordUsername": "...",
    "inGuild": true,
    "roleIds": ["..."],
    "lastVerifiedAt": "...",
    "liveChecked": true
  }
  ```
- Denial `reason` values: `NOT_LINKED`, `NOT_IN_GUILD`, `MISSING_ROLE`, `ACCOUNT_BLOCKED`, `SERVICE_UNAVAILABLE`, `GUILD_NOT_CONFIGURED`.

### `POST /api/plugin/auth/verify-batch`
Batch-verifies all currently online players during periodic role refresh (`{ "players": [{ "uuid": "..." }], ... }`).

---

## 4. Discord Bot Integration Endpoints (`/api/bot/*`)

Authenticated via `X-Bot-Key`.
- `POST /api/bot/role-check-result`: Resolves a pending `bot:check_member_roles` WebSocket RPC request.
- `POST /api/bot/member-state`: Reports `GuildMemberUpdate` / `GuildMemberRemove` / `GuildMemberAdd` changes and broadcasts `auth:member_updated` to the Paper plugin.
- `POST /api/bot/unlink/dm-status`: Reports whether DM delivery succeeded.
- `POST /api/bot/unlink/confirm`: Validates `{ discordId, code, transactionId? }` (enforces ownership, 5-minute TTL, single-use, max 5 attempts), deletes `linked_accounts`, increments `users.token_version`, and emits `link:revoked`.
- `POST /api/bot/unlink/cancel`: Cancels a pending unlink transaction owned by `discordId`.
- `GET /api/bot/auth-lookup/:identifier`: Administrative lookup by Discord ID, Minecraft UUID, or Minecraft username.
