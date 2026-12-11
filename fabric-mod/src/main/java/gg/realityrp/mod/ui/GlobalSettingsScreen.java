package gg.realityrp.mod.ui;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.CharacterModels.CharacterProfile;
import gg.realityrp.mod.config.HudConfig;
import gg.realityrp.mod.config.ModConfig;
import gg.realityrp.mod.config.RealitySettings;
import gg.realityrp.mod.hud.HudLayoutEditorScreen;
import gg.realityrp.mod.phone.PhoneVoiceEngine;
import gg.realityrp.mod.ui.theme.RealityButton;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class GlobalSettingsScreen extends Screen {

    public enum Section {
        INTERFACE("Interface", "HUD, Chat, Scale & Opacity"),
        GAMEPLAY("Gameplay", "Visibility & RP Preferences"),
        AUDIO("Audio", "Master Volume, Voice & Mic"),
        SERVER("Server", "Connection & Account Status"),
        CONTROLS("Controls", "Custom Keybind Mapping");

        public final String title;
        public final String subtitle;

        Section(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private final Screen parent;
    private final RealitySettings settings;
    private final HudConfig hudConfig;
    private Section activeSection = Section.INTERFACE;
    private String listeningKeybind = null; // "settings" | "phone" | "identity" | "mute"
    private String micTestStatus = null;

    private int modalX, modalY, modalW, modalH;
    private int navW, bodyX, bodyY, bodyW, bodyH;

    public GlobalSettingsScreen(Screen parent) {
        super(Component.literal("RealityRP — Global Settings"));
        this.parent = parent;
        this.settings = RealityRPClientMod.settings();
        this.hudConfig = RealityRPClientMod.hudConfig();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();

        // Left Sidebar Navigation
        int navX = modalX + 12;
        int navY = modalY + 46;
        for (int i = 0; i < Section.values().length; i++) {
            Section sec = Section.values()[i];
            boolean sel = sec == activeSection;
            addRenderableWidget(new RealityButton(
                    navX, navY + i * 28, navW, 24,
                    Component.literal(sec.title),
                    sel ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                    () -> {
                        this.activeSection = sec;
                        this.listeningKeybind = null;
                        rebuildWidgets();
                    }
            ));
        }

        // Bottom Close & Reset Defaults buttons
        addRenderableWidget(RealityButton.secondary(navX, modalY + modalH - 58, navW, 20, "Reset All", () -> {
            settings.resetDefaults();
            hudConfig.resetDefaults();
            saveAll();
            rebuildWidgets();
        }));
        addRenderableWidget(RealityButton.primary(navX, modalY + modalH - 32, navW, 22, "Save & Close", this::onClose));

        int bx = bodyX + 12;
        int by = bodyY + 34;
        int bw = bodyW - 24;
        switch (activeSection) {
            case INTERFACE -> buildInterfaceControls(bx, by, bw);
            case GAMEPLAY -> buildGameplayControls(bx, by, bw);
            case AUDIO -> buildAudioControls(bx, by, bw);
            case SERVER -> buildServerControls(bx, by, bw);
            case CONTROLS -> buildKeybindControls(bx, by, bw);
        }
    }

    private void computeLayout() {
        this.modalW = Math.min(540, this.width - 28);
        this.modalH = Math.min(312, this.height - 28);
        this.modalX = (this.width - modalW) / 2;
        this.modalY = (this.height - modalH) / 2;

        this.navW = 108;
        this.bodyX = modalX + 12 + navW + 12;
        this.bodyY = modalY + 44;
        this.bodyW = modalX + modalW - 12 - bodyX;
        this.bodyH = modalH - 56;
    }

    private void buildInterfaceControls(int x, int y, int w) {
        int half = (w - 6) / 2;
        int r = 24;

        addRenderableWidget(toggleBtn(x, y, half, 20, "Master HUD: " + onOff(hudConfig.enabled()),
                () -> hudConfig.setEnabled(!hudConfig.enabled())));
        addRenderableWidget(toggleBtn(x + half + 6, y, half, 20, "UI Animations: " + onOff(settings.animationsEnabled()),
                () -> settings.setAnimationsEnabled(!settings.animationsEnabled())));

        addStepperRow(x, y + r, w, 20,
                String.format("HUD Opacity: %d%%", Math.round(hudConfig.hudOpacity() * 100)),
                () -> hudConfig.setHudOpacity(hudConfig.hudOpacity() - 0.05f),
                () -> hudConfig.setHudOpacity(hudConfig.hudOpacity() + 0.05f));

        addStepperRow(x, y + r * 2, w, 20,
                String.format("Chat Opacity: %d%%", Math.round(hudConfig.chatOpacity() * 100)),
                () -> hudConfig.setChatOpacity(hudConfig.chatOpacity() - 0.05f),
                () -> hudConfig.setChatOpacity(hudConfig.chatOpacity() + 0.05f));

        addStepperRow(x, y + r * 3, half, 20,
                String.format("Chat Scale: %.2fx", hudConfig.chatScale()),
                () -> hudConfig.setChatScale(hudConfig.chatScale() - 0.05f),
                () -> hudConfig.setChatScale(hudConfig.chatScale() + 0.05f));

        addStepperRow(x + half + 6, y + r * 3, half, 20,
                "Chat W: " + hudConfig.chatWidth(),
                () -> hudConfig.setChatWidth(hudConfig.chatWidth() - 16),
                () -> hudConfig.setChatWidth(hudConfig.chatWidth() + 16));

        addStepperRow(x, y + r * 4, half, 20,
                "Chat H: " + hudConfig.chatHeight(),
                () -> hudConfig.setChatHeight(hudConfig.chatHeight() - 12),
                () -> hudConfig.setChatHeight(hudConfig.chatHeight() + 12));

        addRenderableWidget(toggleBtn(x + half + 6, y + r * 4, half, 20, "Chat HUD: " + onOff(hudConfig.showChat()),
                () -> hudConfig.setShowChat(!hudConfig.showChat())));

        addRenderableWidget(toggleBtn(x, y + r * 5, half, 20, "Chat Always On: " + onOff(hudConfig.chatAlwaysVisible()),
                () -> hudConfig.setChatAlwaysVisible(!hudConfig.chatAlwaysVisible())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r * 5, half, 20, "Reset Chat Layout",
                hudConfig::resetChatTransform));

        addRenderableWidget(RealityButton.primary(x, y + r * 6, half, 22, "Edit HUD & Chat Positions", () -> {
            saveAll();
            Minecraft.getInstance().setScreen(new HudLayoutEditorScreen(this, hudConfig, RealityRPClientMod.hudRenderer()));
        }));
        addRenderableWidget(RealityButton.secondary(x + half + 6, y + r * 6, half, 22, "Restore HUD Defaults", () -> {
            hudConfig.resetDefaults();
            saveAll();
            rebuildWidgets();
        }));
    }

    private void buildGameplayControls(int x, int y, int w) {
        int half = (w - 6) / 2;
        int r = 24;

        addRenderableWidget(toggleBtn(x, y, half, 20, "Level HUD: " + onOff(settings.showPlayerLevelHud()),
                () -> settings.setShowPlayerLevelHud(!settings.showPlayerLevelHud())));
        addRenderableWidget(toggleBtn(x + half + 6, y, half, 20, "Location HUD: " + onOff(settings.showLocationHud()),
                () -> settings.setShowLocationHud(!settings.showLocationHud())));

        addRenderableWidget(toggleBtn(x, y + r, half, 20, "Compass Coords: " + onOff(settings.showCoordinatesCompass()),
                () -> settings.setShowCoordinatesCompass(!settings.showCoordinatesCompass())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r, half, 20, "Notifications: " + onOff(settings.showNotifications()),
                () -> settings.setShowNotifications(!settings.showNotifications())));

        addRenderableWidget(toggleBtn(x, y + r * 2, half, 20, "Wallet HUD: " + onOff(hudConfig.showWallet()),
                () -> hudConfig.setShowWallet(!hudConfig.showWallet())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r * 2, half, 20, "Bank HUD: " + onOff(hudConfig.showBank()),
                () -> hudConfig.setShowBank(!hudConfig.showBank())));

        addRenderableWidget(toggleBtn(x, y + r * 3, half, 20, "Health HUD: " + onOff(hudConfig.showHealth()),
                () -> hudConfig.setShowHealth(!hudConfig.showHealth())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r * 3, half, 20, "Hunger HUD: " + onOff(hudConfig.showHunger()),
                () -> hudConfig.setShowHunger(!hudConfig.showHunger())));

        addRenderableWidget(toggleBtn(x, y + r * 4, half, 20, "Thirst HUD: " + onOff(hudConfig.showThirst()),
                () -> hudConfig.setShowThirst(!hudConfig.showThirst())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r * 4, half, 20, "Vitals Style: " + hudConfig.vitalsStyle().displayName(),
                () -> hudConfig.setVitalsStyle(hudConfig.vitalsStyle().next())));

        addRenderableWidget(toggleBtn(x, y + r * 5, half, 20, "Hotbar TAB-Only: " + onOff(hudConfig.hotbarTabOnly()),
                () -> hudConfig.setHotbarTabOnly(!hudConfig.hotbarTabOnly())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r * 5, half, 20, "Economy TAB-Only: " + onOff(hudConfig.economyTabOnly()),
                () -> hudConfig.setEconomyTabOnly(!hudConfig.economyTabOnly())));

        addRenderableWidget(toggleBtn(x, y + r * 6, half, 20, "Level TAB-Only: " + onOff(settings.levelHudTabOnly()),
                () -> settings.setLevelHudTabOnly(!settings.levelHudTabOnly())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r * 6, half, 20, "Chat Auto-Hide: " + onOff(hudConfig.chatAutoHideMessages()),
                () -> hudConfig.setChatAutoHideMessages(!hudConfig.chatAutoHideMessages())));
    }

    private void buildAudioControls(int x, int y, int w) {
        int r = 26;
        int half = (w - 6) / 2;

        addStepperRow(x, y, w, 20,
                String.format("Master Audio Volume: %d%%", Math.round(settings.masterVolume() * 100)),
                () -> settings.setMasterVolume(settings.masterVolume() - 0.05f),
                () -> settings.setMasterVolume(settings.masterVolume() + 0.05f));

        addStepperRow(x, y + r, w, 20,
                String.format("Voice Call Volume: %d%%", Math.round(settings.voiceCallVolume() * 100)),
                () -> settings.setVoiceCallVolume(settings.voiceCallVolume() - 0.10f),
                () -> settings.setVoiceCallVolume(settings.voiceCallVolume() + 0.10f));

        addRenderableWidget(toggleBtn(x, y + r * 2, half, 20, "Notification Sounds: " + onOff(settings.notificationSounds()),
                () -> settings.setNotificationSounds(!settings.notificationSounds())));
        addRenderableWidget(toggleBtn(x + half + 6, y + r * 2, half, 20, "Interface Sounds: " + onOff(settings.interfaceSounds()),
                () -> settings.setInterfaceSounds(!settings.interfaceSounds())));

        addRenderableWidget(toggleBtn(x, y + r * 3, half, 20, "Microphone Muted: " + onOff(settings.micMuted()),
                () -> settings.setMicMuted(!settings.micMuted())));
        addRenderableWidget(RealityButton.primary(x + half + 6, y + r * 3, half, 20, "Test Microphone Input", () -> {
            micTestStatus = PhoneVoiceEngine.probeMicrophoneAvailability();
        }));
    }

    private void buildServerControls(int x, int y, int w) {
        int half = (w - 6) / 2;
        addRenderableWidget(toggleBtn(x, y + 126, half, 20, "Sync Settings Now", () -> {
            saveAll();
            micTestStatus = "Settings synchronized with RealityRP server.";
        }));
        addRenderableWidget(RealityButton.secondary(x + half + 6, y + 126, half, 20, "Open Updates", () -> {
            Minecraft.getInstance().setScreen(new UpdatesModalScreen(this, RealityRPClientMod.updatesStore()));
        }));
    }

    private void buildKeybindControls(int x, int y, int w) {
        int r = 28;
        addKeybindRow(x, y, w, "Global Settings Key", "settings", RealitySettings.keyName(settings.settingsKeyCode()));
        addKeybindRow(x, y + r, w, "Open Smartphone Key", "phone", RealitySettings.keyName(settings.phoneKeyCode()));
        addKeybindRow(x, y + r * 2, w, "Open Identity Card Key", "identity", RealitySettings.keyName(settings.identityKeyCode()));
        addKeybindRow(x, y + r * 3, w, "Mute Call Microphone Key", "mute", RealitySettings.keyName(settings.muteMicKeyCode()));

        addRenderableWidget(RealityButton.secondary(x, y + r * 4 + 8, w, 20, "Reset Default Keybinds", () -> {
            settings.setSettingsKeyCode(GLFW.GLFW_KEY_RIGHT_SHIFT);
            settings.setPhoneKeyCode(GLFW.GLFW_KEY_P);
            settings.setIdentityKeyCode(GLFW.GLFW_KEY_I);
            settings.setMuteMicKeyCode(GLFW.GLFW_KEY_M);
            listeningKeybind = null;
            saveAll();
            rebuildWidgets();
        }));
    }

    private void addKeybindRow(int x, int y, int w, String label, String id, String currentKey) {
        boolean listening = id.equals(listeningKeybind);
        String btnText = listening ? "Press any key..." : (label + ": [" + currentKey + "]");
        addRenderableWidget(new RealityButton(
                x, y, w, 22,
                Component.literal(btnText),
                listening ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                () -> {
                    listeningKeybind = listening ? null : id;
                    rebuildWidgets();
                }
        ));
    }

    private RealityButton toggleBtn(int x, int y, int w, int h, String label, Runnable action) {
        return RealityButton.secondary(x, y, w, h, label, () -> {
            action.run();
            saveAll();
            rebuildWidgets();
        });
    }

    private void addStepperRow(int x, int y, int w, int h, String label, Runnable dec, Runnable inc) {
        int sw = 24;
        int midW = Math.max(40, w - sw * 2 - 8);
        addRenderableWidget(RealityButton.secondary(x, y, sw, h, "-", () -> {
            dec.run();
            saveAll();
            rebuildWidgets();
        }));
        addRenderableWidget(RealityButton.ghost(x + sw + 4, y, midW, h, label, () -> {}));
        addRenderableWidget(RealityButton.secondary(x + sw + 4 + midW + 4, y, sw, h, "+", () -> {
            inc.run();
            saveAll();
            rebuildWidgets();
        }));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, 0xA8030711);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeLayout();
        float opacity = settings != null ? settings.uiOpacity() : 0.94f;
        RealityTheme.drawPanel(graphics, modalX, modalY, modalW, modalH, opacity, RealityTheme.BORDER_BLUE, RealityTheme.CYAN_ACCENT);

        RealityTheme.drawGearIcon(graphics, modalX + 20, modalY + 20, RealityTheme.CYAN_ACCENT);
        graphics.text(this.font, "REALITYRP SETTINGS", modalX + 32, modalY + 15, RealityTheme.TEXT_PRIMARY);
        String keyHint = "Shortcut: " + RealitySettings.keyName(settings.settingsKeyCode());
        int khw = this.font.width(keyHint);
        graphics.text(this.font, keyHint, modalX + modalW - 14 - khw, modalY + 15, RealityTheme.TEXT_MUTED);

        RealityTheme.drawPanel(graphics, bodyX, bodyY, bodyW, bodyH, 0.85f, RealityTheme.BORDER_SUBTLE, 0);
        graphics.text(this.font, activeSection.title.toUpperCase(), bodyX + 12, bodyY + 10, RealityTheme.CYAN_ACCENT);
        graphics.text(this.font, activeSection.subtitle, bodyX + 12, bodyY + 21, RealityTheme.TEXT_MUTED);
        graphics.fill(bodyX + 12, bodyY + 30, bodyX + bodyW - 12, bodyY + 31, RealityTheme.BORDER_SUBTLE);

        if (activeSection == Section.SERVER) {
            renderServerInfoRows(graphics, bodyX + 12, bodyY + 38, bodyW - 24);
        } else if (activeSection == Section.AUDIO && micTestStatus != null) {
            graphics.text(this.font, this.font.plainSubstrByWidth(micTestStatus, bodyW - 24),
                    bodyX + 12, bodyY + bodyH - 20, RealityTheme.ICE_BLUE);
        } else if (activeSection == Section.CONTROLS) {
            graphics.text(this.font, "Press T for RealityRP Chat  |  Click a keybind to rebind",
                    bodyX + 12, bodyY + bodyH - 20, RealityTheme.TEXT_MUTED);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void renderServerInfoRows(GuiGraphicsExtractor g, int x, int y, int w) {
        Minecraft mc = Minecraft.getInstance();
        ModConfig modCfg = RealityRPClientMod.modConfig();
        CharacterProfile activeChar = RealityRPClientMod.characterManager() != null
                ? RealityRPClientMod.characterManager().activeCharacter()
                : null;
        var acc = RealityRPClientMod.authManager() != null ? RealityRPClientMod.authManager().account() : null;

        drawInfoRow(g, x, y, w, "Server Status", mc.level != null ? "Connected (In World)" : "Character / Lobby", RealityTheme.GREEN);
        drawInfoRow(g, x, y + 18, w, "Backend API", modCfg != null ? modCfg.backendUrl() : "Configured", RealityTheme.TEXT_SECONDARY);
        drawInfoRow(g, x, y + 36, w, "Discord Auth", acc != null ? ("@" + acc.discordUsername()) : "Not Signed In", RealityTheme.ICE_BLUE);
        drawInfoRow(g, x, y + 54, w, "Active Character", activeChar != null ? activeChar.fullName() : "None Selected", RealityTheme.TEXT_PRIMARY);
        drawInfoRow(g, x, y + 72, w, "Phone Number", activeChar != null && activeChar.phoneNumber() != null ? activeChar.phoneNumber() : "-", RealityTheme.CYAN_ACCENT);
        drawInfoRow(g, x, y + 90, w, "Identity Number", activeChar != null && activeChar.identityNumber() != null ? activeChar.identityNumber() : "-", RealityTheme.TEXT_SECONDARY);

        if (micTestStatus != null) {
            g.text(this.font, this.font.plainSubstrByWidth(micTestStatus, w), x, y + 158, RealityTheme.GREEN);
        }
    }

    private void drawInfoRow(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int valCol) {
        g.fill(x, y + 12, x + w, y + 13, 0x2238BDF8);
        g.text(this.font, label, x, y, RealityTheme.TEXT_MUTED);
        String clipped = this.font.plainSubstrByWidth(value, (w * 58) / 100);
        int vw = this.font.width(clipped);
        g.text(this.font, clipped, x + w - vw, y, valCol);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (listeningKeybind != null) {
            int key = event.key();
            if (key != GLFW.GLFW_KEY_ESCAPE) {
                switch (listeningKeybind) {
                    case "settings" -> settings.setSettingsKeyCode(key);
                    case "phone" -> settings.setPhoneKeyCode(key);
                    case "identity" -> settings.setIdentityKeyCode(key);
                    case "mute" -> settings.setMuteMicKeyCode(key);
                }
                saveAll();
            }
            listeningKeybind = null;
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(event);
    }

    private void saveAll() {
        hudConfig.save();
        settings.save(true);
    }

    @Override
    public void onClose() {
        saveAll();
        Minecraft.getInstance().setScreen(parent);
    }

    private static String onOff(boolean v) {
        return v ? "ON" : "OFF";
    }
}
