package gg.realityrp.mod.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.network.RealityRPNetworking;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RealitySettings {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "realityrp-settings.json";

    // Interface
    private float uiScale = 1.0f;
    private float uiOpacity = 0.90f;
    private boolean animationsEnabled = true;

    // Gameplay
    private boolean showCoordinatesCompass = true;
    private boolean showNotifications = true;
    private boolean showPlayerLevelHud = true;
    private boolean levelHudTabOnly = false;
    private boolean showLocationHud = true;

    // Audio
    private float masterVolume = 0.85f;
    private float voiceCallVolume = 1.0f;
    private boolean notificationSounds = true;
    private boolean interfaceSounds = true;
    private boolean micMuted = false;

    // Controls (GLFW key codes)
    private int settingsKeyCode = GLFW.GLFW_KEY_RIGHT_SHIFT;
    private int phoneKeyCode = GLFW.GLFW_KEY_P;
    private int identityKeyCode = GLFW.GLFW_KEY_I;
    private int muteMicKeyCode = GLFW.GLFW_KEY_M;

    // Smartphone
    private String phoneTheme = "ocean_blue";
    private boolean phoneRingtone = true;
    private boolean phoneDoNotDisturb = false;
    private boolean phoneShowOnlineStatus = true;

    public float uiScale() { return clamp(uiScale, 0.75f, 1.35f); }
    public float uiOpacity() { return clamp(uiOpacity, 0.45f, 1.0f); }
    public boolean animationsEnabled() { return animationsEnabled; }

    public boolean showCoordinatesCompass() { return showCoordinatesCompass; }
    public boolean showNotifications() { return showNotifications; }
    public boolean showPlayerLevelHud() { return showPlayerLevelHud; }
    public boolean levelHudTabOnly() { return levelHudTabOnly; }
    public boolean showLocationHud() { return showLocationHud; }

    public float masterVolume() { return clamp(masterVolume, 0.0f, 1.0f); }
    public float voiceCallVolume() { return clamp(voiceCallVolume, 0.0f, 1.5f); }
    public boolean notificationSounds() { return notificationSounds; }
    public boolean interfaceSounds() { return interfaceSounds; }
    public boolean micMuted() { return micMuted; }

    public int settingsKeyCode() { return settingsKeyCode > 0 ? settingsKeyCode : GLFW.GLFW_KEY_RIGHT_SHIFT; }
    public int phoneKeyCode() { return phoneKeyCode > 0 ? phoneKeyCode : GLFW.GLFW_KEY_P; }
    public int identityKeyCode() { return identityKeyCode > 0 ? identityKeyCode : GLFW.GLFW_KEY_I; }
    public int muteMicKeyCode() { return muteMicKeyCode > 0 ? muteMicKeyCode : GLFW.GLFW_KEY_M; }

    public String phoneTheme() { return phoneTheme != null ? phoneTheme : "ocean_blue"; }
    public boolean phoneRingtone() { return phoneRingtone; }
    public boolean phoneDoNotDisturb() { return phoneDoNotDisturb; }
    public boolean phoneShowOnlineStatus() { return phoneShowOnlineStatus; }

    public void setUiScale(float v) { this.uiScale = clamp(v, 0.75f, 1.35f); }
    public void setUiOpacity(float v) { this.uiOpacity = clamp(v, 0.45f, 1.0f); }
    public void setAnimationsEnabled(boolean v) { this.animationsEnabled = v; }

    public void setShowCoordinatesCompass(boolean v) { this.showCoordinatesCompass = v; }
    public void setShowNotifications(boolean v) { this.showNotifications = v; }
    public void setShowPlayerLevelHud(boolean v) { this.showPlayerLevelHud = v; }
    public void setLevelHudTabOnly(boolean v) { this.levelHudTabOnly = v; }
    public void setShowLocationHud(boolean v) { this.showLocationHud = v; }

    public void setMasterVolume(float v) { this.masterVolume = clamp(v, 0.0f, 1.0f); }
    public void setVoiceCallVolume(float v) { this.voiceCallVolume = clamp(v, 0.0f, 1.5f); }
    public void setNotificationSounds(boolean v) { this.notificationSounds = v; }
    public void setInterfaceSounds(boolean v) { this.interfaceSounds = v; }
    public void setMicMuted(boolean v) { this.micMuted = v; }

    public void setSettingsKeyCode(int key) { this.settingsKeyCode = key; }
    public void setPhoneKeyCode(int key) { this.phoneKeyCode = key; }
    public void setIdentityKeyCode(int key) { this.identityKeyCode = key; }
    public void setMuteMicKeyCode(int key) { this.muteMicKeyCode = key; }

    public void setPhoneTheme(String theme) { this.phoneTheme = theme; }
    public void setPhoneRingtone(boolean v) { this.phoneRingtone = v; }
    public void setPhoneDoNotDisturb(boolean v) { this.phoneDoNotDisturb = v; }
    public void setPhoneShowOnlineStatus(boolean v) { this.phoneShowOnlineStatus = v; }

    public int phoneAccentRgb() {
        return switch (phoneTheme()) {
            case "midnight_navy" -> 0x3B82F6;
            case "ice_cyan" -> 0x38BDF8;
            case "cobalt" -> 0x6366F1;
            default -> 0x2563EB; // ocean_blue
        };
    }

    public void resetDefaults() {
        this.uiScale = 1.0f;
        this.uiOpacity = 0.90f;
        this.animationsEnabled = true;
        this.showCoordinatesCompass = true;
        this.showNotifications = true;
        this.showPlayerLevelHud = true;
        this.levelHudTabOnly = false;
        this.showLocationHud = true;
        this.masterVolume = 0.85f;
        this.voiceCallVolume = 1.0f;
        this.notificationSounds = true;
        this.interfaceSounds = true;
        this.micMuted = false;
        this.settingsKeyCode = GLFW.GLFW_KEY_RIGHT_SHIFT;
        this.phoneKeyCode = GLFW.GLFW_KEY_P;
        this.identityKeyCode = GLFW.GLFW_KEY_I;
        this.muteMicKeyCode = GLFW.GLFW_KEY_M;
        this.phoneTheme = "ocean_blue";
        this.phoneRingtone = true;
        this.phoneDoNotDisturb = false;
        this.phoneShowOnlineStatus = true;
    }

    public static String keyName(int glfwKey) {
        if (glfwKey == GLFW.GLFW_KEY_RIGHT_SHIFT) return "R-SHIFT";
        if (glfwKey == GLFW.GLFW_KEY_LEFT_SHIFT) return "L-SHIFT";
        if (glfwKey == GLFW.GLFW_KEY_RIGHT_CONTROL) return "R-CTRL";
        if (glfwKey == GLFW.GLFW_KEY_LEFT_CONTROL) return "L-CTRL";
        String name = GLFW.glfwGetKeyName(glfwKey, 0);
        if (name != null && !name.isBlank()) {
            return name.toUpperCase();
        }
        return "KEY_" + glfwKey;
    }

    public static RealitySettings loadOrCreate() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        if (Files.exists(path)) {
            try {
                String json = Files.readString(path, StandardCharsets.UTF_8);
                RealitySettings loaded = GSON.fromJson(json, RealitySettings.class);
                if (loaded != null) {
                    return loaded;
                }
            } catch (Exception e) {
                RealityRPClientMod.LOGGER.warn("Failed reading {}, using defaults: {}", FILE_NAME, e.getMessage());
            }
        }
        RealitySettings def = new RealitySettings();
        def.save(false);
        return def;
    }

    public synchronized void save(boolean syncToServer) {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            RealityRPClientMod.LOGGER.warn("Could not save {}: {}", FILE_NAME, e.getMessage());
        }
        if (syncToServer) {
            syncToServer();
        }
    }

    public void syncToServer() {
        try {
            JsonObject payload = new JsonObject();
            payload.add("client", GSON.toJsonTree(this));
            HudConfig hud = RealityRPClientMod.hudConfig();
            if (hud != null) {
                payload.add("hud", GSON.toJsonTree(hud));
            }
            RealityRPNetworking.sendSettingsSave(payload);
        } catch (Exception ignored) {
        }
    }

    public synchronized void applyFromServerPayload(JsonObject payload, HudConfig hudConfig) {
        if (payload == null || !payload.has("settings") || !payload.get("settings").isJsonObject()) return;
        JsonObject root = payload.getAsJsonObject("settings");
        if (root.has("client") && root.get("client").isJsonObject()) {
            try {
                RealitySettings serverCopy = GSON.fromJson(root.getAsJsonObject("client"), RealitySettings.class);
                if (serverCopy != null) {
                    this.uiScale = serverCopy.uiScale();
                    this.uiOpacity = serverCopy.uiOpacity();
                    this.animationsEnabled = serverCopy.animationsEnabled();
                    this.showCoordinatesCompass = serverCopy.showCoordinatesCompass();
                    this.showNotifications = serverCopy.showNotifications();
                    this.showPlayerLevelHud = serverCopy.showPlayerLevelHud();
                    this.levelHudTabOnly = serverCopy.levelHudTabOnly();
                    this.showLocationHud = serverCopy.showLocationHud();
                    this.masterVolume = serverCopy.masterVolume();
                    this.voiceCallVolume = serverCopy.voiceCallVolume();
                    this.notificationSounds = serverCopy.notificationSounds();
                    this.interfaceSounds = serverCopy.interfaceSounds();
                    this.micMuted = serverCopy.micMuted();
                    this.settingsKeyCode = serverCopy.settingsKeyCode();
                    this.phoneKeyCode = serverCopy.phoneKeyCode();
                    this.identityKeyCode = serverCopy.identityKeyCode();
                    this.muteMicKeyCode = serverCopy.muteMicKeyCode();
                    this.phoneTheme = serverCopy.phoneTheme();
                    this.phoneRingtone = serverCopy.phoneRingtone();
                    this.phoneDoNotDisturb = serverCopy.phoneDoNotDisturb();
                    this.phoneShowOnlineStatus = serverCopy.phoneShowOnlineStatus();
                    save(false);
                }
            } catch (Exception ignored) {
            }
        }
        if (hudConfig != null && root.has("hud") && root.get("hud").isJsonObject()) {
            hudConfig.applyFromServerJson(root.getAsJsonObject("hud"));
        }
    }

    private static float clamp(float v, float min, float max) {
        if (!Float.isFinite(v)) return min;
        return Math.max(min, Math.min(max, v));
    }
}
