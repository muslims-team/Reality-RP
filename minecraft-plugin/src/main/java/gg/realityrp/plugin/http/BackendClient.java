package gg.realityrp.plugin.http;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.realityrp.plugin.config.PluginConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

public final class BackendClient {

    public record ApiResult(int statusCode, JsonObject body, String errorMessage) {
        public boolean isOk() {
            return statusCode >= 200 && statusCode < 300;
        }
    }

    private record QueuedPost(String path, String jsonBody, int attempts) {}

    private final Gson gson = new Gson();
    private final Logger logger;
    private volatile PluginConfig config;
    private final ExecutorService executor;
    private final HttpClient http;
    private final ConcurrentLinkedDeque<QueuedPost> retryQueue = new ConcurrentLinkedDeque<>();
    private final BiConsumer<String, JsonObject> wsEventHandler;

    private volatile WebSocket webSocket;
    private final AtomicBoolean wsConnected = new AtomicBoolean(false);
    private final AtomicBoolean wsConnecting = new AtomicBoolean(false);
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private final AtomicLong lastSuccessMillis = new AtomicLong(0L);

    public BackendClient(PluginConfig config, Logger logger, BiConsumer<String, JsonObject> wsEventHandler) {
        this.config = config;
        this.logger = logger;
        this.wsEventHandler = wsEventHandler;
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .executor(this.executor)
                .connectTimeout(Duration.ofSeconds(config.timeoutSeconds()))
                .build();
    }

    public void updateConfig(PluginConfig newConfig) {
        this.config = newConfig;
        reconnectWebSocket();
    }

    public boolean isWebSocketConnected() {
        return wsConnected.get();
    }

    public int retryQueueSize() {
        return retryQueue.size();
    }

    public long lastSuccessMillis() {
        return lastSuccessMillis.get();
    }

    public Gson gson() {
        return gson;
    }

    public CompletableFuture<ApiResult> postAsync(String path, JsonObject body, boolean queueOnFailure) {
        String json = gson.toJson(body);
        return sendRequestAsync("POST", path, json).thenApply(res -> {
            if (!res.isOk() && queueOnFailure && (res.statusCode() == 0 || res.statusCode() >= 500)) {
                enqueueRetry(path, json, 1);
            }
            return res;
        });
    }

    public CompletableFuture<ApiResult> getAsync(String path) {
        return sendRequestAsync("GET", path, null);
    }

    public void postBlockingShort(String path, JsonObject body, Duration timeout) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(config.backendUrl() + path))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("X-Plugin-Key", config.apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                    .build();
            http.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
            // Shutdown best-effort only
        }
    }

    public ApiResult postBlocking(String path, JsonObject body, Duration timeout) {
        if (shuttingDown.get() || !config.isConfigured()) {
            return new ApiResult(0, new JsonObject(), "Plugin not configured");
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(config.backendUrl() + path))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("X-Plugin-Key", config.apiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                    .build();
            HttpResponse<String> response = http.send(req, HttpResponse.BodyHandlers.ofString());
            int code = response.statusCode();
            JsonObject obj = parseJsonObject(response.body());
            if (code >= 200 && code < 300) {
                lastSuccessMillis.set(System.currentTimeMillis());
                return new ApiResult(code, obj, null);
            }
            String errMsg = "HTTP " + code;
            if (obj.has("error") && obj.get("error").isJsonObject()) {
                JsonObject e = obj.getAsJsonObject("error");
                if (e.has("message")) errMsg = e.get("message").getAsString();
            }
            return new ApiResult(code, obj, errMsg);
        } catch (Exception ex) {
            return new ApiResult(0, new JsonObject(), ex.getMessage());
        }
    }

    public void drainRetryQueue() {
        int processed = 0;
        while (processed < 10 && !retryQueue.isEmpty()) {
            QueuedPost item = retryQueue.pollFirst();
            if (item == null) break;
            processed++;
            sendRequestAsync("POST", item.path(), item.jsonBody()).thenAccept(res -> {
                if (!res.isOk() && (res.statusCode() == 0 || res.statusCode() >= 500) && item.attempts() < 5) {
                    enqueueRetry(item.path(), item.jsonBody(), item.attempts() + 1);
                }
            });
        }
    }

    private void enqueueRetry(String path, String jsonBody, int attempts) {
        while (retryQueue.size() >= config.maxRetryQueueSize()) {
            retryQueue.pollFirst();
        }
        retryQueue.addLast(new QueuedPost(path, jsonBody, attempts));
    }

    private CompletableFuture<ApiResult> sendRequestAsync(String method, String path, String jsonBody) {
        if (shuttingDown.get() || !config.isConfigured()) {
            return CompletableFuture.completedFuture(new ApiResult(0, new JsonObject(), "Plugin not configured"));
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(config.backendUrl() + path))
                .timeout(Duration.ofSeconds(config.timeoutSeconds()))
                .header("X-Plugin-Key", config.apiKey());

        if ("POST".equals(method)) {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody != null ? jsonBody : "{}"));
        } else {
            builder.GET();
        }

        return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    int code = response.statusCode();
                    JsonObject obj = parseJsonObject(response.body());
                    if (code >= 200 && code < 300) {
                        lastSuccessMillis.set(System.currentTimeMillis());
                        return new ApiResult(code, obj, null);
                    }
                    String errMsg = "HTTP " + code;
                    if (obj.has("error") && obj.get("error").isJsonObject()) {
                        JsonObject e = obj.getAsJsonObject("error");
                        if (e.has("message")) errMsg = e.get("message").getAsString();
                    }
                    return new ApiResult(code, obj, errMsg);
                })
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    return new ApiResult(0, new JsonObject(), cause.getMessage());
                });
    }

    public void connectWebSocket() {
        if (shuttingDown.get() || !config.isConfigured()) return;
        if (wsConnected.get() || !wsConnecting.compareAndSet(false, true)) return;

        try {
            http.newWebSocketBuilder()
                    .header("X-Plugin-Key", config.apiKey())
                    .connectTimeout(Duration.ofSeconds(config.timeoutSeconds()))
                    .buildAsync(URI.create(config.wsUrl()), new WsListener())
                    .whenComplete((ws, err) -> {
                        wsConnecting.set(false);
                        if (err != null) {
                            wsConnected.set(false);
                            logger.warning("Backend WebSocket connect failed (using HTTP fallback): " + err.getMessage());
                            return;
                        }
                        this.webSocket = ws;
                        this.wsConnected.set(true);
                        logger.info("Connected to central backend WebSocket.");
                    });
        } catch (Exception ex) {
            wsConnecting.set(false);
            wsConnected.set(false);
            logger.warning("Unable to start backend WebSocket: " + ex.getMessage());
        }
    }

    public void reconnectWebSocket() {
        WebSocket current = this.webSocket;
        this.webSocket = null;
        this.wsConnected.set(false);
        if (current != null) {
            try {
                current.sendClose(WebSocket.NORMAL_CLOSURE, "reconnecting");
            } catch (Exception ignored) {
            }
        }
        connectWebSocket();
    }

    public void sendWsPingIfConnected() {
        WebSocket ws = this.webSocket;
        if (ws != null && wsConnected.get()) {
            ws.sendText("{\"type\":\"ping\"}", true);
        }
    }

    public void pollFallbackIfDisconnected() {
        if (wsConnected.get() || !config.isConfigured() || shuttingDown.get()) return;
        getAsync("/api/plugin/poll").thenAccept(res -> {
            if (!res.isOk()) return;
            dispatchPollArray(res.body(), "messages");
            dispatchPollArray(res.body(), "authEvents");
        });
    }

    private void dispatchPollArray(JsonObject body, String fieldName) {
        if (!body.has(fieldName) || !body.get(fieldName).isJsonArray()) return;
        JsonArray arr = body.getAsJsonArray(fieldName);
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject item = el.getAsJsonObject();
            String type = item.has("type") ? item.get("type").getAsString() : "";
            JsonObject payload = item.has("payload") && item.get("payload").isJsonObject()
                    ? item.getAsJsonObject("payload")
                    : new JsonObject();
            if (!type.isEmpty()) {
                wsEventHandler.accept(type, payload);
            }
        }
    }

    public void shutdown() {
        shuttingDown.set(true);
        WebSocket ws = this.webSocket;
        if (ws != null) {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "Server stopping");
            } catch (Exception ignored) {
            }
        }
        executor.shutdownNow();
    }

    private JsonObject parseJsonObject(String raw) {
        if (raw == null || raw.isBlank()) return new JsonObject();
        try {
            JsonElement el = JsonParser.parseString(raw);
            return el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private final class WsListener implements WebSocket.Listener {
        private final StringBuilder buffer = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String full = buffer.toString();
                buffer.setLength(0);
                JsonObject msg = parseJsonObject(full);
                String type = msg.has("type") ? msg.get("type").getAsString() : "";
                JsonObject payload = msg.has("payload") && msg.get("payload").isJsonObject()
                        ? msg.getAsJsonObject("payload")
                        : new JsonObject();
                if (!type.isEmpty() && !type.equals("pong") && !type.equals("connected")) {
                    wsEventHandler.accept(type, payload);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            wsConnected.set(false);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            wsConnected.set(false);
        }
    }
}
