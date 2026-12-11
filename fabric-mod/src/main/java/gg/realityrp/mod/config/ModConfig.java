package gg.realityrp.mod.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gg.realityrp.mod.RealityRPClientMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "realityrp-client.json";
    private static final String LEGACY_FILE_NAME = "vespera-discord-auth.json";
    private static final String DEFAULT_BACKEND_URL = "https://reality-rp-qohz.onrender.com";

    private String backendUrl = DEFAULT_BACKEND_URL;
    private String characterScreenBackground = "config/realityrp/assets/character_bg.png";
    private String characterScreenLogo = "config/realityrp/assets/server_logo.png";
    private float characterScreenOverlayOpacity = 0.58f;

    public String backendUrl() {
        String raw = backendUrl == null || backendUrl.isBlank() ? DEFAULT_BACKEND_URL : backendUrl.trim();
        return raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
    }

    public String characterScreenBackground() {
        return (characterScreenBackground == null || characterScreenBackground.isBlank())
                ? "config/realityrp/assets/character_bg.png"
                : characterScreenBackground.trim();
    }

    public String characterScreenLogo() {
        return (characterScreenLogo == null || characterScreenLogo.isBlank())
                ? "config/realityrp/assets/server_logo.png"
                : characterScreenLogo.trim();
    }

    public float characterScreenOverlayOpacity() {
        if (!Float.isFinite(characterScreenOverlayOpacity)) return 0.58f;
        return Math.max(0.0f, Math.min(0.95f, characterScreenOverlayOpacity));
    }

    public static ModConfig loadOrCreate() {
        Path configDir = FabricLoader.getInstance().getConfigDir();
        try {
            Files.createDirectories(configDir.resolve("realityrp").resolve("assets"));
        } catch (IOException ignored) {
        }
        Path path = configDir.resolve(FILE_NAME);
        Path legacyPath = configDir.resolve(LEGACY_FILE_NAME);

        Path source = Files.exists(path) ? path : (Files.exists(legacyPath) ? legacyPath : null);
        if (source != null) {
            try {
                String json = Files.readString(source, StandardCharsets.UTF_8);
                ModConfig loaded = GSON.fromJson(json, ModConfig.class);
                if (loaded != null) {
                    if (loaded.backendUrl != null && isLocalUrl(loaded.backendUrl)) {
                        loaded.backendUrl = DEFAULT_BACKEND_URL;
                        Files.writeString(path, GSON.toJson(loaded), StandardCharsets.UTF_8);
                        RealityRPClientMod.LOGGER.info("Updated local backend address in {} to {}", FILE_NAME, DEFAULT_BACKEND_URL);
                    }
                    if (!Files.exists(path)) {
                        Files.writeString(path, GSON.toJson(loaded), StandardCharsets.UTF_8);
                    }
                    return loaded;
                }
            } catch (Exception e) {
                RealityRPClientMod.LOGGER.warn("Failed reading {}, using defaults: {}", source.getFileName(), e.getMessage());
            }
        }

        ModConfig defaults = new ModConfig();
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(defaults), StandardCharsets.UTF_8);
        } catch (IOException e) {
            RealityRPClientMod.LOGGER.warn("Could not write default {}: {}", FILE_NAME, e.getMessage());
        }
        return defaults;
    }

    private static boolean isLocalUrl(String url) {
        String lower = url.trim().toLowerCase(java.util.Locale.ROOT);
        return lower.startsWith("http://localhost") || lower.startsWith("https://localhost")
                || lower.startsWith("http://127.0.0.1") || lower.startsWith("https://127.0.0.1");
    }
}
