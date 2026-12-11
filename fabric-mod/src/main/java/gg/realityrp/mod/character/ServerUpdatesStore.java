package gg.realityrp.mod.character;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.realityrp.mod.config.ModConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class ServerUpdatesStore {

    public record UpdatePost(
            String id,
            String title,
            String summary,
            String content,
            String category,
            boolean pinned,
            String authorName,
            String createdAt
    ) {}

    private final ModConfig config;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private volatile List<UpdatePost> posts = List.of();
    private volatile boolean loading = false;
    private volatile String lastError = null;
    private volatile String lastSeenTopId = null;

    public ServerUpdatesStore(ModConfig config) {
        this.config = config;
    }

    public List<UpdatePost> posts() { return posts; }
    public boolean isLoading() { return loading; }
    public String lastError() { return lastError; }

    public boolean hasUnread() {
        if (posts.isEmpty()) return false;
        return lastSeenTopId == null || !lastSeenTopId.equals(posts.getFirst().id());
    }

    public void markRead() {
        if (!posts.isEmpty()) {
            lastSeenTopId = posts.getFirst().id();
        }
    }

    public void applyServerSync(JsonObject payload) {
        if (payload == null) return;
        JsonArray arr = payload.has("updates") && payload.get("updates").isJsonArray()
                ? payload.getAsJsonArray("updates")
                : (payload.has("posts") && payload.get("posts").isJsonArray() ? payload.getAsJsonArray("posts") : null);
        if (arr == null) return;
        this.posts = parsePosts(arr);
        this.lastError = null;
    }

    public CompletableFuture<Void> fetchFromBackendAsync() {
        if (loading) return CompletableFuture.completedFuture(null);
        loading = true;
        lastError = null;
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(config.backendUrl() + "/api/public/news?limit=20"))
                .timeout(Duration.ofSeconds(6))
                .GET()
                .build();
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenAccept(res -> {
                    loading = false;
                    if (res.statusCode() >= 200 && res.statusCode() < 300) {
                        JsonElement el = JsonParser.parseString(res.body());
                        if (el.isJsonObject()) {
                            applyServerSync(el.getAsJsonObject());
                        }
                    } else {
                        lastError = "Server updates returned HTTP " + res.statusCode();
                    }
                })
                .exceptionally(ex -> {
                    loading = false;
                    lastError = "Unable to reach updates endpoint.";
                    return null;
                });
    }

    private static List<UpdatePost> parsePosts(JsonArray arr) {
        List<UpdatePost> out = new ArrayList<>();
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            out.add(new UpdatePost(
                    str(o, "id", ""),
                    str(o, "title", "Update"),
                    str(o, "summary", ""),
                    str(o, "content", ""),
                    str(o, "category", "update"),
                    o.has("isPinned") && o.get("isPinned").getAsBoolean(),
                    str(o, "authorName", "RealityRP Team"),
                    str(o, "createdAt", "")
            ));
        }
        return List.copyOf(out);
    }

    private static String str(JsonObject o, String k, String def) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }
}
