package gg.realityrp.plugin.state;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class PlayerSessionTracker {

    public static final class SessionCounters {
        public volatile String username;
        public volatile String world;
        public final long joinedAtMillis;
        public volatile long lastFlushMillis;
        public final AtomicInteger kills = new AtomicInteger();
        public final AtomicInteger deaths = new AtomicInteger();
        public final AtomicInteger blocksBroken = new AtomicInteger();
        public final AtomicInteger blocksPlaced = new AtomicInteger();
        public final AtomicInteger mobKills = new AtomicInteger();

        SessionCounters(String username, String world, long now) {
            this.username = username;
            this.world = world;
            this.joinedAtMillis = now;
            this.lastFlushMillis = now;
        }

        public boolean hasStatDeltas() {
            return kills.get() > 0
                    || deaths.get() > 0
                    || blocksBroken.get() > 0
                    || blocksPlaced.get() > 0
                    || mobKills.get() > 0;
        }

        public JsonObject drainDeltas(boolean includePlaytime, long nowMillis) {
            JsonObject delta = new JsonObject();
            int k = kills.getAndSet(0);
            int d = deaths.getAndSet(0);
            int bb = blocksBroken.getAndSet(0);
            int bp = blocksPlaced.getAndSet(0);
            int mk = mobKills.getAndSet(0);

            if (k > 0) delta.addProperty("kills", k);
            if (d > 0) delta.addProperty("deaths", d);
            if (bb > 0) delta.addProperty("blocksBroken", bb);
            if (bp > 0) delta.addProperty("blocksPlaced", bp);
            if (mk > 0) delta.addProperty("mobKills", mk);

            if (includePlaytime) {
                long elapsedSec = Math.max(0L, (nowMillis - lastFlushMillis) / 1000L);
                lastFlushMillis = nowMillis;
                if (elapsedSec > 0) {
                    delta.addProperty("playtimeSeconds", elapsedSec);
                }
            }
            return delta;
        }
    }

    public record LinkedCacheEntry(boolean linked, String discordUsername, long expiresAtMillis) {}

    private final Map<UUID, SessionCounters> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, LinkedCacheEntry> linkCache = new ConcurrentHashMap<>();

    public void startSession(UUID uuid, String username, String world) {
        long now = System.currentTimeMillis();
        sessions.put(uuid, new SessionCounters(username, world, now));
    }

    public SessionCounters get(UUID uuid) {
        return sessions.get(uuid);
    }

    public SessionCounters endSession(UUID uuid) {
        return sessions.remove(uuid);
    }

    public void updateWorld(UUID uuid, String world) {
        SessionCounters c = sessions.get(uuid);
        if (c != null) c.world = world;
    }

    public List<JsonObject> drainPeriodicBatches() {
        long now = System.currentTimeMillis();
        List<JsonObject> list = new ArrayList<>();
        for (Map.Entry<UUID, SessionCounters> entry : sessions.entrySet()) {
            SessionCounters c = entry.getValue();
            if (!c.hasStatDeltas()) continue;
            JsonObject delta = c.drainDeltas(false, now);
            if (delta.size() == 0) continue;

            JsonObject item = new JsonObject();
            item.addProperty("uuid", entry.getKey().toString());
            item.addProperty("username", c.username);
            if (c.world != null) item.addProperty("world", c.world);
            item.add("statsDelta", delta);
            list.add(item);
        }
        return list;
    }

    public LinkedCacheEntry getCachedLink(UUID uuid) {
        LinkedCacheEntry entry = linkCache.get(uuid);
        if (entry == null) return null;
        if (System.currentTimeMillis() > entry.expiresAtMillis()) {
            linkCache.remove(uuid);
            return null;
        }
        return entry;
    }

    public void cacheLink(UUID uuid, boolean linked, String discordUsername) {
        linkCache.put(uuid, new LinkedCacheEntry(linked, discordUsername, System.currentTimeMillis() + 120_000L));
    }

    public void invalidateLink(UUID uuid) {
        linkCache.remove(uuid);
    }
}
