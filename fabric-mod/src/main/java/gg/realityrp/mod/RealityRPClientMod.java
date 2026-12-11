package gg.realityrp.mod;

import com.mojang.blaze3d.platform.InputConstants;
import gg.realityrp.mod.auth.DiscordAuthManager;
import gg.realityrp.mod.character.CharacterClientManager;
import gg.realityrp.mod.character.ServerUpdatesStore;
import gg.realityrp.mod.config.HudConfig;
import gg.realityrp.mod.config.ModConfig;
import gg.realityrp.mod.config.RealitySettings;
import gg.realityrp.mod.hud.FiveSlotHotbarRenderer;
import gg.realityrp.mod.hud.HudState;
import gg.realityrp.mod.hud.NotificationManager;
import gg.realityrp.mod.hud.NotificationManager.ToastKind;
import gg.realityrp.mod.hud.RealityRPHudRenderer;
import gg.realityrp.mod.network.RealityRPNetworking;
import gg.realityrp.mod.phone.PhoneClientManager;
import gg.realityrp.mod.ui.DiscordMenuController;
import gg.realityrp.mod.ui.GlobalSettingsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RealityRPClientMod implements ClientModInitializer {

    public static final String MOD_ID = "realityrp";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static ModConfig modConfig;
    private static DiscordAuthManager authManager;
    private static CharacterClientManager characterManager;
    private static HudConfig hudConfig;
    private static HudState hudState;
    private static RealitySettings settings;
    private static NotificationManager notifications;
    private static ServerUpdatesStore updatesStore;
    private static PhoneClientManager phoneManager;
    private static RealityRPHudRenderer hudRenderer;
    private static FiveSlotHotbarRenderer hotbarRenderer;

    // Hotkey tap/edge state so Right Shift opens Global Settings safely from anywhere without stealing Shift+Letter typing
    private static boolean inWorldSettingsDown = false;
    private static boolean inWorldPhoneDown = false;
    private static boolean inWorldIdentityDown = false;
    private static boolean inWorldMuteDown = false;

    private static boolean screenTapArmed = false;
    private static long screenTapPressedAtMs = 0L;

    @Override
    public void onInitializeClient() {
        modConfig = ModConfig.loadOrCreate();
        hudConfig = HudConfig.loadOrCreate();
        settings = RealitySettings.loadOrCreate();
        hudState = new HudState();
        notifications = new NotificationManager();
        updatesStore = new ServerUpdatesStore(modConfig);
        phoneManager = new PhoneClientManager();
        hudRenderer = new RealityRPHudRenderer(hudConfig, hudState);
        hotbarRenderer = new FiveSlotHotbarRenderer(hudConfig, hudState);

        authManager = new DiscordAuthManager(modConfig);
        authManager.initialize();
        characterManager = new CharacterClientManager(modConfig);
        updatesStore.fetchFromBackendAsync();

        DiscordMenuController.register(authManager);
        RealityRPNetworking.register(hudState, hudConfig, hudRenderer, characterManager, phoneManager, settings, updatesStore);
        registerVanillaHudWrappers();
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), hudRenderer);
        registerScreenKeybinds();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (characterManager != null) {
                characterManager.enforceGateIfNeeded();
            }
            pollInWorldHotkeys(client);

            if (client.player != null) {
                // Track TAB presses even during short taps to keep the 5-second reveal timer active
                if (client.screen == null && RealityRPHudRenderer.isTabDown(client)) {
                    hudState.notifyTabPressed();
                }

                // Enforce 5-slot hotbar selection (0..4) & keep slots 6..9 unbound even after Reset Keys
                if (client.options != null && client.options.keyHotbarSlots != null) {
                    boolean reboundDisabled = false;
                    for (int i = FiveSlotHotbarRenderer.SLOT_COUNT; i < client.options.keyHotbarSlots.length; i++) {
                        KeyMapping km = client.options.keyHotbarSlots[i];
                        while (km.consumeClick()) {
                            // Consume accidental clicks
                        }
                        if (!km.isUnbound()) {
                            km.setKey(InputConstants.UNKNOWN);
                            reboundDisabled = true;
                        }
                    }
                    if (reboundDisabled) {
                        KeyMapping.resetMapping();
                    }
                }
                var inv = client.player.getInventory();
                if (inv.getSelectedSlot() >= FiveSlotHotbarRenderer.SLOT_COUNT) {
                    inv.setSelectedSlot(FiveSlotHotbarRenderer.SLOT_COUNT - 1);
                }
            }
        });

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (phoneManager != null) {
                phoneManager.voiceEngine().stopCallAudio();
            }
            if (authManager != null) {
                authManager.shutdown();
            }
        }, "realityrp-auth-shutdown"));

        LOGGER.info("RealityRP Client Mod initialized (backend={}, hudEnabled={})",
                modConfig.backendUrl(), hudConfig.enabled());
    }

    private static void registerScreenKeybinds() {
        ScreenEvents.BEFORE_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof GlobalSettingsScreen) {
                return;
            }
            ScreenKeyboardEvents.afterKeyPress(screen).register((scr, event) -> {
                if (settings == null) return;
                if (event.key() == settings.settingsKeyCode()) {
                    screenTapArmed = true;
                    screenTapPressedAtMs = System.currentTimeMillis();
                } else if (screenTapArmed) {
                    // User pressed a chord like RSHIFT + A while typing — do not open settings
                    screenTapArmed = false;
                }
            });
            ScreenKeyboardEvents.afterKeyRelease(screen).register((scr, event) -> {
                if (settings == null) return;
                if (event.key() == settings.settingsKeyCode() && screenTapArmed) {
                    screenTapArmed = false;
                    if (System.currentTimeMillis() - screenTapPressedAtMs <= 700L) {
                        openGlobalSettings(scr);
                    }
                }
            });
        });
    }

    private static void pollInWorldHotkeys(Minecraft client) {
        if (client == null || settings == null) return;
        long win = client.getWindow().handle();
        if (win == 0L) return;

        boolean settingsDown = isKeyDown(win, settings.settingsKeyCode());
        boolean phoneDown = isKeyDown(win, settings.phoneKeyCode());
        boolean identityDown = isKeyDown(win, settings.identityKeyCode());
        boolean muteDown = isKeyDown(win, settings.muteMicKeyCode());

        if (client.screen == null && client.player != null) {
            if (settingsDown && !inWorldSettingsDown) {
                openGlobalSettings(null);
            } else if (phoneDown && !inWorldPhoneDown && characterManager != null && characterManager.hasEnteredWorld()) {
                client.player.connection.sendCommand("phone");
            } else if (identityDown && !inWorldIdentityDown && characterManager != null && characterManager.hasEnteredWorld()) {
                client.player.connection.sendCommand("identity");
            } else if (muteDown && !inWorldMuteDown && characterManager != null && characterManager.hasEnteredWorld()) {
                settings.setMicMuted(!settings.micMuted());
                settings.save(true);
                if (notifications != null) {
                    notifications.push("Voice Call Microphone",
                            settings.micMuted() ? "Microphone muted" : "Microphone active",
                            settings.micMuted() ? ToastKind.WARNING : ToastKind.SUCCESS, 2400L);
                }
            }
        }

        inWorldSettingsDown = settingsDown;
        inWorldPhoneDown = phoneDown;
        inWorldIdentityDown = identityDown;
        inWorldMuteDown = muteDown;
    }

    private static boolean isKeyDown(long windowHandle, int glfwKey) {
        return glfwKey > 0 && GLFW.glfwGetKey(windowHandle, glfwKey) == GLFW.GLFW_PRESS;
    }

    public static void openGlobalSettings(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof GlobalSettingsScreen) {
            return;
        }
        Screen safeParent = (parent != null) ? parent : mc.screen;
        if (safeParent instanceof GlobalSettingsScreen) {
            return;
        }
        mc.setScreen(new GlobalSettingsScreen(safeParent));
    }

    private static void registerVanillaHudWrappers() {
        // Always hide vanilla hearts, hunger, and bottom XP bar/level (replaced by RealityRP Vitals & Player Level HUD)
        HudElementRegistry.replaceElement(VanillaHudElements.HEALTH_BAR, original -> (graphics, tickCounter) -> {});
        HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, original -> (graphics, tickCounter) -> {});
        HudElementRegistry.replaceElement(VanillaHudElements.EXPERIENCE_LEVEL, original -> (graphics, tickCounter) -> {});
        HudElementRegistry.replaceElement(VanillaHudElements.INFO_BAR, original -> (graphics, tickCounter) -> {});

        // Replace vanilla 9-slot hotbar with animated & scalable bottom-center 5-slot hotbar
        HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, original -> hotbarRenderer);

        // Completely disable vanilla HUD chat element when HUD & custom chat are active
        HudElementRegistry.replaceElement(VanillaHudElements.CHAT, original -> (graphics, tickCounter) -> {
            if (!(hudConfig.enabled() && hudConfig.showChat())) {
                original.extractRenderState(graphics, tickCounter);
            }
        });

        // Slide accompanying hotbar bars/labels smoothly with the 5-second TAB reveal animation
        Identifier[] tabControlledHotbar = {
                VanillaHudElements.HELD_ITEM_TOOLTIP,
                VanillaHudElements.ARMOR_BAR,
                VanillaHudElements.AIR_BAR
        };
        for (Identifier elementId : tabControlledHotbar) {
            HudElementRegistry.replaceElement(elementId, RealityRPClientMod::wrapAnimatedHotbarElement);
        }
    }

    private static HudElement wrapAnimatedHotbarElement(HudElement original) {
        return (graphics, tickCounter) -> {
            float progress = hudState.hotbarEasedProgress();
            if (hudConfig.hotbarTabOnly() && progress <= 0.01f) {
                return;
            }
            float fit = RealityRPHudRenderer.computeUiFitScale(graphics.guiWidth(), graphics.guiHeight());
            float hotbarScale = hudConfig.hotbarScale() * fit;
            float scaleLift = Math.max(0.0f, (hotbarScale - 1.0f) * 22.0f);
            float slideDown = hudConfig.hotbarTabOnly() ? (1.0f - progress) * (22.0f * hotbarScale + 16.0f) : 0.0f;
            float offsetY = slideDown - scaleLift;
            if (Math.abs(offsetY) > 0.05f) {
                graphics.pose().pushMatrix();
                graphics.pose().translate(0.0f, offsetY);
                original.extractRenderState(graphics, tickCounter);
                graphics.pose().popMatrix();
            } else {
                original.extractRenderState(graphics, tickCounter);
            }
        };
    }

    public static ModConfig modConfig() {
        return modConfig;
    }

    public static DiscordAuthManager authManager() {
        return authManager;
    }

    public static CharacterClientManager characterManager() {
        return characterManager;
    }

    public static HudConfig hudConfig() {
        return hudConfig;
    }

    public static HudState hudState() {
        return hudState;
    }

    public static RealitySettings settings() {
        return settings;
    }

    public static NotificationManager notifications() {
        return notifications;
    }

    public static ServerUpdatesStore updatesStore() {
        return updatesStore;
    }

    public static PhoneClientManager phoneManager() {
        return phoneManager;
    }

    public static RealityRPHudRenderer hudRenderer() {
        return hudRenderer;
    }
}
