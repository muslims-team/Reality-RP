package gg.realityrp.mod.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import gg.realityrp.mod.RealityRPClientMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class HudConfig {

    public enum GaugeStyle {
        CIRCLE("Circle"),
        HEXAGON("Hexagon"),
        BAR("Long Bar");

        private final String displayName;

        GaugeStyle(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public GaugeStyle next() {
            GaugeStyle[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum EconomyBoxStyle {
        BOXED("Glass Box"),
        ROUNDED("Rounded Pill"),
        MINIMAL("Minimal");

        private final String displayName;

        EconomyBoxStyle(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public EconomyBoxStyle next() {
            EconomyBoxStyle[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "realityrp-hud.json";
    private static final int CONFIG_VERSION = 6;

    private int configVersion = CONFIG_VERSION;

    // Category 1: General & TAB Visibility
    private boolean enabled = true;
    private float hudOpacity = 0.90f;
    private boolean hotbarTabOnly = true;
    private boolean economyTabOnly = false;
    private float hotbarScale = 1.0f;
    private boolean showXpBar = true;
    private boolean xpBarTabOnly = false;
    private float levelScale = 1.0f;
    private int levelOffsetX = 0;
    private int levelOffsetY = 0;
    private boolean showLocation = true;
    private float locationScale = 1.0f;
    private int locationOffsetX = 0;
    private int locationOffsetY = 0;

    // Category 2: Economy (shared Box Style + separate layout per Money & Bank)
    private boolean showWallet = true;
    private boolean showBank = true;
    private EconomyBoxStyle economyBoxStyle = EconomyBoxStyle.ROUNDED;

    private float walletScale = 1.0f;
    private int walletOffsetX = 0;
    private int walletOffsetY = 0;

    private float bankScale = 1.0f;
    private int bankOffsetX = 0;
    private int bankOffsetY = 0;

    // Category 3: Vitals (Health, Hunger, Thirst — shared Style + independent layouts)
    private boolean showHealth = true;
    private boolean showHunger = true;
    private boolean showThirst = true;
    private GaugeStyle vitalsStyle = GaugeStyle.CIRCLE;
    private boolean vitalsShowBackground = true;

    private float healthScale = 1.0f;
    private int healthOffsetX = 0;
    private int healthOffsetY = 0;

    private float hungerScale = 1.0f;
    private int hungerOffsetX = 0;
    private int hungerOffsetY = 0;

    private float thirstScale = 1.0f;
    private int thirstOffsetX = 0;
    private int thirstOffsetY = 0;

    // Category 4: Custom Chat HUD
    private boolean showChat = true;
    private boolean chatAutoHideMessages = true;
    private boolean chatAlwaysVisible = false;
    private boolean chatShowBackground = true;
    private float chatOpacity = 0.85f;
    private float chatScale = 1.0f;
    private int chatWidth = 246;
    private int chatHeight = 96;
    private int chatOffsetX = 0;
    private int chatOffsetY = 0;

    // --- General & TAB ---
    public boolean enabled() { return enabled; }
    public float hudOpacity() { return clampOpacity(hudOpacity); }
    public boolean hotbarTabOnly() { return hotbarTabOnly; }
    public boolean economyTabOnly() { return economyTabOnly; }
    public float hotbarScale() { return clampHotbarScale(hotbarScale); }
    public boolean showXpBar() { return showXpBar; }
    public boolean xpBarTabOnly() { return xpBarTabOnly; }
    public float levelScale() { return clampScale(levelScale); }
    public int levelOffsetX() { return clampOffset(levelOffsetX); }
    public int levelOffsetY() { return clampOffset(levelOffsetY); }
    public boolean showLocation() { return showLocation; }
    public float locationScale() { return clampScale(locationScale); }
    public int locationOffsetX() { return clampOffset(locationOffsetX); }
    public int locationOffsetY() { return clampOffset(locationOffsetY); }

    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public void setHudOpacity(float opacity) { this.hudOpacity = clampOpacity(opacity); }
    public void setHotbarTabOnly(boolean hotbarTabOnly) { this.hotbarTabOnly = hotbarTabOnly; }
    public void setEconomyTabOnly(boolean economyTabOnly) { this.economyTabOnly = economyTabOnly; }
    public void setHotbarScale(float scale) { this.hotbarScale = clampHotbarScale(scale); }
    public void setShowXpBar(boolean showXpBar) { this.showXpBar = showXpBar; }
    public void setXpBarTabOnly(boolean xpBarTabOnly) { this.xpBarTabOnly = xpBarTabOnly; }
    public void setLevelScale(float scale) { this.levelScale = clampScale(scale); }
    public void setLevelOffsetX(int x) { this.levelOffsetX = clampOffset(x); }
    public void setLevelOffsetY(int y) { this.levelOffsetY = clampOffset(y); }
    public void resetLevelTransform() { this.levelScale = 1.0f; this.levelOffsetX = 0; this.levelOffsetY = 0; }
    public void setShowLocation(boolean showLocation) { this.showLocation = showLocation; }
    public void setLocationScale(float scale) { this.locationScale = clampScale(scale); }
    public void setLocationOffsetX(int x) { this.locationOffsetX = clampOffset(x); }
    public void setLocationOffsetY(int y) { this.locationOffsetY = clampOffset(y); }
    public void resetLocationTransform() { this.locationScale = 1.0f; this.locationOffsetX = 0; this.locationOffsetY = 0; }

    // --- Economy ---
    public boolean showWallet() { return showWallet; }
    public boolean showBank() { return showBank; }
    public EconomyBoxStyle economyBoxStyle() { return economyBoxStyle == null ? EconomyBoxStyle.ROUNDED : economyBoxStyle; }

    public void setShowWallet(boolean showWallet) { this.showWallet = showWallet; }
    public void setShowBank(boolean showBank) { this.showBank = showBank; }
    public void setEconomyBoxStyle(EconomyBoxStyle style) {
        this.economyBoxStyle = style == null ? EconomyBoxStyle.ROUNDED : style;
    }

    public float walletScale() { return clampScale(walletScale); }
    public int walletOffsetX() { return clampOffset(walletOffsetX); }
    public int walletOffsetY() { return clampOffset(walletOffsetY); }
    public void setWalletScale(float scale) { this.walletScale = clampScale(scale); }
    public void setWalletOffsetX(int x) { this.walletOffsetX = clampOffset(x); }
    public void setWalletOffsetY(int y) { this.walletOffsetY = clampOffset(y); }
    public void resetWalletTransform() {
        this.walletScale = 1.0f;
        this.walletOffsetX = 0;
        this.walletOffsetY = 0;
    }

    public float bankScale() { return clampScale(bankScale); }
    public int bankOffsetX() { return clampOffset(bankOffsetX); }
    public int bankOffsetY() { return clampOffset(bankOffsetY); }
    public void setBankScale(float scale) { this.bankScale = clampScale(scale); }
    public void setBankOffsetX(int x) { this.bankOffsetX = clampOffset(x); }
    public void setBankOffsetY(int y) { this.bankOffsetY = clampOffset(y); }
    public void resetBankTransform() {
        this.bankScale = 1.0f;
        this.bankOffsetX = 0;
        this.bankOffsetY = 0;
    }

    // --- Vitals ---
    public boolean showHealth() { return showHealth; }
    public boolean showHunger() { return showHunger; }
    public boolean showThirst() { return showThirst; }
    public GaugeStyle vitalsStyle() { return vitalsStyle == null ? GaugeStyle.CIRCLE : vitalsStyle; }
    public boolean vitalsShowBackground() { return vitalsShowBackground; }

    public void setShowHealth(boolean showHealth) { this.showHealth = showHealth; }
    public void setShowHunger(boolean showHunger) { this.showHunger = showHunger; }
    public void setShowThirst(boolean showThirst) { this.showThirst = showThirst; }
    public void setVitalsStyle(GaugeStyle style) { this.vitalsStyle = style == null ? GaugeStyle.CIRCLE : style; }
    public void setVitalsShowBackground(boolean showBg) { this.vitalsShowBackground = showBg; }

    public float healthScale() { return clampScale(healthScale); }
    public int healthOffsetX() { return clampOffset(healthOffsetX); }
    public int healthOffsetY() { return clampOffset(healthOffsetY); }
    public void setHealthScale(float scale) { this.healthScale = clampScale(scale); }
    public void setHealthOffsetX(int x) { this.healthOffsetX = clampOffset(x); }
    public void setHealthOffsetY(int y) { this.healthOffsetY = clampOffset(y); }
    public void resetHealthTransform() {
        this.healthScale = 1.0f;
        this.healthOffsetX = 0;
        this.healthOffsetY = 0;
    }

    public float hungerScale() { return clampScale(hungerScale); }
    public int hungerOffsetX() { return clampOffset(hungerOffsetX); }
    public int hungerOffsetY() { return clampOffset(hungerOffsetY); }
    public void setHungerScale(float scale) { this.hungerScale = clampScale(scale); }
    public void setHungerOffsetX(int x) { this.hungerOffsetX = clampOffset(x); }
    public void setHungerOffsetY(int y) { this.hungerOffsetY = clampOffset(y); }
    public void resetHungerTransform() {
        this.hungerScale = 1.0f;
        this.hungerOffsetX = 0;
        this.hungerOffsetY = 0;
    }

    public float thirstScale() { return clampScale(thirstScale); }
    public int thirstOffsetX() { return clampOffset(thirstOffsetX); }
    public int thirstOffsetY() { return clampOffset(thirstOffsetY); }
    public void setThirstScale(float scale) { this.thirstScale = clampScale(scale); }
    public void setThirstOffsetX(int x) { this.thirstOffsetX = clampOffset(x); }
    public void setThirstOffsetY(int y) { this.thirstOffsetY = clampOffset(y); }
    public void resetThirstTransform() {
        this.thirstScale = 1.0f;
        this.thirstOffsetX = 0;
        this.thirstOffsetY = 0;
    }

    // --- Chat ---
    public boolean showChat() { return showChat; }
    public boolean chatAutoHideMessages() { return chatAutoHideMessages; }
    public boolean chatAlwaysVisible() { return chatAlwaysVisible; }
    public boolean chatShowBackground() { return chatShowBackground; }
    public float chatOpacity() { return clampOpacity(chatOpacity); }
    public float chatScale() { return clampScale(chatScale); }
    public int chatWidth() { return Math.max(170, Math.min(420, chatWidth <= 0 ? 246 : chatWidth)); }
    public int chatHeight() { return Math.max(60, Math.min(220, chatHeight <= 0 ? 96 : chatHeight)); }
    public int chatOffsetX() { return clampOffset(chatOffsetX); }
    public int chatOffsetY() { return clampOffset(chatOffsetY); }

    public void setShowChat(boolean showChat) { this.showChat = showChat; }
    public void setChatAutoHideMessages(boolean autoHide) { this.chatAutoHideMessages = autoHide; }
    public void setChatAlwaysVisible(boolean alwaysVisible) { this.chatAlwaysVisible = alwaysVisible; }
    public void setChatShowBackground(boolean showBg) { this.chatShowBackground = showBg; }
    public void setChatOpacity(float opacity) { this.chatOpacity = clampOpacity(opacity); }
    public void setChatScale(float scale) { this.chatScale = clampScale(scale); }
    public void setChatWidth(int w) { this.chatWidth = Math.max(170, Math.min(420, w)); }
    public void setChatHeight(int h) { this.chatHeight = Math.max(60, Math.min(220, h)); }
    public void setChatOffsetX(int x) { this.chatOffsetX = clampOffset(x); }
    public void setChatOffsetY(int y) { this.chatOffsetY = clampOffset(y); }
    public void resetChatTransform() {
        this.chatOpacity = 0.85f;
        this.chatScale = 1.0f;
        this.chatWidth = 246;
        this.chatHeight = 96;
        this.chatOffsetX = 0;
        this.chatOffsetY = 0;
    }

    public void resetDefaults() {
        this.configVersion = CONFIG_VERSION;
        this.enabled = true;
        this.hudOpacity = 0.90f;
        this.hotbarTabOnly = true;
        this.economyTabOnly = false;
        this.hotbarScale = 1.0f;
        this.showXpBar = true;
        this.xpBarTabOnly = false;
        resetLevelTransform();
        this.showLocation = true;
        resetLocationTransform();

        this.showWallet = true;
        this.showBank = true;
        this.economyBoxStyle = EconomyBoxStyle.ROUNDED;
        resetWalletTransform();
        resetBankTransform();

        this.showHealth = true;
        this.showHunger = true;
        this.showThirst = true;
        this.vitalsStyle = GaugeStyle.CIRCLE;
        this.vitalsShowBackground = true;
        resetHealthTransform();
        resetHungerTransform();
        resetThirstTransform();

        this.showChat = true;
        this.chatAutoHideMessages = true;
        this.chatAlwaysVisible = false;
        this.chatShowBackground = true;
        resetChatTransform();
    }

    private static float clampScale(float s) {
        if (Float.isNaN(s) || s <= 0.05f) return 1.0f;
        return Math.max(0.50f, Math.min(2.00f, Math.round(s * 20.0f) / 20.0f));
    }

    private static float clampHotbarScale(float s) {
        if (Float.isNaN(s) || s <= 0.05f) return 1.0f;
        return Math.max(0.60f, Math.min(1.60f, Math.round(s * 20.0f) / 20.0f));
    }

    private static float clampOpacity(float o) {
        if (Float.isNaN(o) || !Float.isFinite(o)) return 0.90f;
        return Math.max(0.35f, Math.min(1.0f, o));
    }

    private static int clampOffset(int offset) {
        return Math.max(-2000, Math.min(2000, offset));
    }

    public synchronized void applyFromServerJson(com.google.gson.JsonObject obj) {
        try {
            HudConfig s = GSON.fromJson(obj, HudConfig.class);
            if (s == null) return;
            this.enabled = s.enabled;
            this.hudOpacity = s.hudOpacity();
            this.hotbarTabOnly = s.hotbarTabOnly;
            this.economyTabOnly = s.economyTabOnly;
            this.hotbarScale = s.hotbarScale();
            this.showXpBar = s.showXpBar;
            this.xpBarTabOnly = s.xpBarTabOnly;
            this.levelScale = s.levelScale();
            this.levelOffsetX = s.levelOffsetX();
            this.levelOffsetY = s.levelOffsetY();
            this.showLocation = s.showLocation;
            this.locationScale = s.locationScale();
            this.locationOffsetX = s.locationOffsetX();
            this.locationOffsetY = s.locationOffsetY();
            this.showWallet = s.showWallet;
            this.showBank = s.showBank;
            this.economyBoxStyle = s.economyBoxStyle();
            this.walletScale = s.walletScale();
            this.walletOffsetX = s.walletOffsetX();
            this.walletOffsetY = s.walletOffsetY();
            this.bankScale = s.bankScale();
            this.bankOffsetX = s.bankOffsetX();
            this.bankOffsetY = s.bankOffsetY();
            this.showHealth = s.showHealth;
            this.showHunger = s.showHunger;
            this.showThirst = s.showThirst;
            this.vitalsStyle = s.vitalsStyle();
            this.vitalsShowBackground = s.vitalsShowBackground;
            this.healthScale = s.healthScale();
            this.healthOffsetX = s.healthOffsetX();
            this.healthOffsetY = s.healthOffsetY();
            this.hungerScale = s.hungerScale();
            this.hungerOffsetX = s.hungerOffsetX();
            this.hungerOffsetY = s.hungerOffsetY();
            this.thirstScale = s.thirstScale();
            this.thirstOffsetX = s.thirstOffsetX();
            this.thirstOffsetY = s.thirstOffsetY();
            this.showChat = s.showChat;
            this.chatAutoHideMessages = s.chatAutoHideMessages;
            this.chatAlwaysVisible = s.chatAlwaysVisible;
            this.chatShowBackground = s.chatShowBackground;
            this.chatOpacity = s.chatOpacity();
            this.chatScale = s.chatScale();
            this.chatWidth = s.chatWidth();
            this.chatHeight = s.chatHeight();
            this.chatOffsetX = s.chatOffsetX();
            this.chatOffsetY = s.chatOffsetY();
            save();
        } catch (Exception ignored) {
        }
    }

    public static HudConfig loadOrCreate() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        if (Files.exists(path)) {
            try {
                String json = Files.readString(path, StandardCharsets.UTF_8);
                HudConfig loaded = GSON.fromJson(json, HudConfig.class);
                if (loaded != null) {
                    if (loaded.configVersion < 3) {
                        loaded.resetDefaults();
                        loaded.save();
                    } else if (loaded.configVersion < CONFIG_VERSION) {
                        if (loaded.configVersion < 4) {
                            loaded.hotbarScale = 1.0f;
                            loaded.showXpBar = true;
                        }
                        if (loaded.configVersion < 5) {
                            loaded.xpBarTabOnly = false;
                            loaded.showChat = true;
                            loaded.chatAutoHideMessages = true;
                            loaded.chatAlwaysVisible = false;
                            loaded.chatShowBackground = true;
                            loaded.resetChatTransform();
                        }
                        loaded.configVersion = CONFIG_VERSION;
                        loaded.save();
                    }
                    return loaded;
                }
            } catch (Exception e) {
                RealityRPClientMod.LOGGER.warn("Failed reading {}, using HUD defaults: {}", FILE_NAME, e.getMessage());
            }
        }
        HudConfig defaults = new HudConfig();
        defaults.save();
        return defaults;
    }

    public synchronized void save() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            RealityRPClientMod.LOGGER.warn("Could not save {}: {}", FILE_NAME, e.getMessage());
        }
    }
}
