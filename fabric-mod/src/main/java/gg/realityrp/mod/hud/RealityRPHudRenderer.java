package gg.realityrp.mod.hud;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.CharacterModels.CharacterProfile;
import gg.realityrp.mod.character.ui.CharacterScreenBase;
import gg.realityrp.mod.chat.RealityRPChatScreen;
import gg.realityrp.mod.config.HudConfig;
import gg.realityrp.mod.config.HudConfig.EconomyBoxStyle;
import gg.realityrp.mod.config.HudConfig.GaugeStyle;
import gg.realityrp.mod.config.RealitySettings;
import gg.realityrp.mod.ui.GlobalSettingsScreen;
import gg.realityrp.mod.ui.IdentityCardScreen;
import gg.realityrp.mod.ui.SmartphoneScreen;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

public final class RealityRPHudRenderer implements HudElement {

    public enum HudSection {
        LEVEL("Player Level"),
        LOCATION("Location & Compass"),
        WALLET("Money (Wallet)"),
        BANK("Bank"),
        HEALTH("Health"),
        HUNGER("Hunger"),
        THIRST("Thirst"),
        CHAT("Chat HUD");

        private final String label;

        HudSection(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record ElemBounds(int x, int y, int width, int height, int unscaledW, int unscaledH, float scale) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx <= x + width && my >= y && my <= y + height;
        }

        public boolean isResizeHandle(double mx, double my) {
            int hx1 = x + width - 9;
            int hy1 = y + height - 9;
            int hx2 = x + width + 3;
            int hy2 = y + height + 3;
            return mx >= hx1 && mx <= hx2 && my >= hy1 && my <= hy2;
        }
    }

    private static final Identifier ICON_WALLET = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "textures/gui/hud/wallet_coins.png");
    private static final Identifier ICON_BANK = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "textures/gui/hud/bank_landmark.png");
    private static final Identifier ICON_HEALTH = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "textures/gui/hud/health_heart.png");
    private static final Identifier ICON_HUNGER = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "textures/gui/hud/hunger_drumstick.png");
    private static final Identifier ICON_THIRST = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "textures/gui/hud/thirst_droplet.png");

    private static final int RIGHT_PADDING = 14;
    private static final int LEFT_CORNER_PADDING = 12;
    private static final int BOTTOM_CORNER_PADDING = 12;
    private static final int STACK_GAP = 6;

    private static final int SHAPE_SIZE = 40;
    private static final int BAR_ICON_BOX_SIZE = 24;
    private static final int BAR_METER_WIDTH = 118;
    private static final int BAR_GAP = 4;
    private static final int BAR_TOTAL_WIDTH = BAR_ICON_BOX_SIZE + BAR_GAP + BAR_METER_WIDTH;
    private static final int BAR_HEIGHT = 24;

    private static final int LEVEL_UNSCALED_W = 176;
    private static final int LEVEL_UNSCALED_H = 38;
    private static final int LOCATION_UNSCALED_W = 204;
    private static final int LOCATION_UNSCALED_H = 22;

    private final HudConfig config;
    private final HudState state;
    private final ShapeRingRenderer healthShape = new ShapeRingRenderer("hud_health_shape");
    private final ShapeRingRenderer hungerShape = new ShapeRingRenderer("hud_hunger_shape");
    private final ShapeRingRenderer thirstShape = new ShapeRingRenderer("hud_thirst_shape");

    public RealityRPHudRenderer(HudConfig config, HudState state) {
        this.config = config;
        this.state = state;
    }

    public static boolean isTabDown(Minecraft mc) {
        return mc != null && mc.options != null && mc.options.keyPlayerList.isDown();
    }

    public static float computeUiFitScale(int screenW, int screenH) {
        float sx = screenW / 480.0f;
        float sy = screenH / 260.0f;
        return Math.max(0.45f, Math.min(1.0f, Math.min(sx, sy)));
    }

    private boolean computeChatShouldShow(boolean previewMode) {
        if (!config.showChat()) return false;
        if (previewMode) return true;
        if (config.chatAlwaysVisible()) return true;
        return HudChatTracker.hasActiveMessages(config.chatAutoHideMessages());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        boolean suppressed = mc.screen instanceof HudLayoutEditorScreen
                || mc.screen instanceof CharacterScreenBase
                || mc.screen instanceof GlobalSettingsScreen
                || mc.screen instanceof IdentityCardScreen
                || mc.screen instanceof SmartphoneScreen;
        if (suppressed || mc.options.hideGui || mc.level == null) {
            return;
        }

        RealitySettings settings = RealityRPClientMod.settings();
        boolean levelTabOnly = settings != null && settings.levelHudTabOnly();
        boolean chatActive = computeChatShouldShow(false) && !(mc.screen instanceof RealityRPChatScreen);
        state.tickAnimations(false, config.hotbarTabOnly(), config.economyTabOnly(),
                config.xpBarTabOnly() || levelTabOnly, chatActive, isTabDown(mc));

        if (config.enabled() && state.isServerSynced()) {
            renderHud(graphics, mc, false);
        }

        // Notifications remain active whenever player is in-world
        if (RealityRPClientMod.notifications() != null) {
            RealityRPClientMod.notifications().render(graphics, mc.font, graphics.guiWidth(), graphics.guiHeight());
        }
    }

    public void renderHud(GuiGraphicsExtractor graphics, Minecraft mc, boolean previewMode) {
        if (!config.enabled() && !previewMode) return;
        RealitySettings settings = RealityRPClientMod.settings();
        boolean levelTabOnly = settings != null && settings.levelHudTabOnly();

        if (previewMode) {
            state.tickAnimations(true, config.hotbarTabOnly(), config.economyTabOnly(),
                    config.xpBarTabOnly() || levelTabOnly, true, isTabDown(mc));
        }

        boolean inLayoutEditor = mc.screen instanceof HudLayoutEditorScreen;
        Font font = mc.font;
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        float hudOpacity = config.hudOpacity();

        // 1. Player Level HUD (portrait + name + level + animated XP bar)
        boolean showLevel = (settings == null || settings.showPlayerLevelHud()) && config.showXpBar();
        if (showLevel || previewMode) {
            ElemBounds lb = computeLevelBounds(screenW, screenH);
            renderPlayerLevelHud(graphics, mc, font, lb, hudOpacity, previewMode);
        }

        // 2. Location & Compass HUD
        boolean showLoc = (settings == null || settings.showLocationHud()) && config.showLocation();
        if ((showLoc || previewMode) && !inLayoutEditor) {
            ElemBounds locB = computeLocationBounds(screenW, screenH);
            renderLocationHud(graphics, mc, font, locB, hudOpacity, settings);
        } else if (inLayoutEditor) {
            ElemBounds locB = computeLocationBounds(screenW, screenH);
            renderLocationHud(graphics, mc, font, locB, hudOpacity, settings);
        }

        // 3. Economy HUD (Wallet & Bank)
        float econAlpha = previewMode ? 1.0f : state.economyEasedProgress();
        if (econAlpha > 0.02f) {
            float slideX = (1.0f - econAlpha) * 10.0f;
            if (config.showWallet() || previewMode) {
                ElemBounds wb = computeWalletBounds(font, screenW, screenH);
                renderEconomyCard(
                        graphics, font, wb, econAlpha * hudOpacity, econAlpha, slideX,
                        ICON_WALLET, "WALLET",
                        state.currencySymbol() + HudState.formatAmount(state.displayedWalletCents()),
                        0xF8FAFC,
                        state.activeWalletDeltaText(),
                        state.isWalletDeltaPositive(),
                        0x38BDF8
                );
            }
            if (config.showBank() || previewMode) {
                ElemBounds bb = computeBankBounds(font, screenW, screenH);
                renderEconomyCard(
                        graphics, font, bb, econAlpha * hudOpacity, econAlpha, slideX,
                        ICON_BANK, "BANK",
                        state.currencySymbol() + HudState.formatAmount(state.displayedBankCents()),
                        0x93C5FD,
                        state.activeBankDeltaText(),
                        state.isBankDeltaPositive(),
                        0x2563EB
                );
            }
        }

        // 4. Vitals (Health, Hunger, Thirst)
        if (config.showThirst() || previewMode) {
            ElemBounds tb = computeThirstBounds(screenW, screenH);
            renderVitalElement(graphics, tb, config.vitalsStyle(), config.vitalsShowBackground(),
                    thirstShape, ICON_THIRST, state.displayedThirstPercent(), 0x38BDF8, 0x0EA5E9, hudOpacity);
        }
        if (config.showHunger() || previewMode) {
            ElemBounds hub = computeHungerBounds(screenW, screenH);
            renderVitalElement(graphics, hub, config.vitalsStyle(), config.vitalsShowBackground(),
                    hungerShape, ICON_HUNGER, state.displayedHungerPercent(), 0x60A5FA, 0xF59E0B, hudOpacity);
        }
        if (config.showHealth() || previewMode) {
            ElemBounds hb = computeHealthBounds(screenW, screenH);
            renderVitalElement(graphics, hb, config.vitalsStyle(), config.vitalsShowBackground(),
                    healthShape, ICON_HEALTH, state.displayedHealthPercent(), 0x3B82F6, 0xF43F5E, hudOpacity);
        }

        // 5. Custom Chat HUD (hidden while RealityRPChatScreen is open)
        boolean canRenderChat = (config.showChat() || inLayoutEditor) && !(mc.screen instanceof RealityRPChatScreen);
        float chatAlpha = previewMode ? 1.0f : state.chatEasedProgress();
        if (canRenderChat && chatAlpha > 0.02f) {
            ElemBounds cb = computeChatBounds(screenW, screenH);
            renderChatHud(graphics, font, cb, chatAlpha, previewMode);
        }

        if (previewMode && !inLayoutEditor) {
            FiveSlotHotbarRenderer.renderPreview(graphics, mc, config);
        }
    }

    private void renderPlayerLevelHud(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            Font font,
            ElemBounds bounds,
            float hudOpacity,
            boolean previewMode
    ) {
        float xpAlpha = previewMode ? 1.0f : state.xpBarEasedProgress();
        if (xpAlpha <= 0.02f) return;

        int level;
        int currentXp;
        int totalNeeded;
        float rawProgress;
        String displayName = "Citizen";

        CharacterProfile activeChar = RealityRPClientMod.characterManager() != null
                ? RealityRPClientMod.characterManager().activeCharacter()
                : null;
        if (activeChar != null && !activeChar.fullName().isBlank()) {
            displayName = activeChar.fullName();
        } else if (mc.getUser() != null) {
            displayName = mc.getUser().getName();
        }

        if (mc.player != null) {
            if (mc.player.isSpectator() && !previewMode) return;
            level = Math.max(0, mc.player.experienceLevel);
            totalNeeded = Math.max(1, mc.player.getXpNeededForNextLevel());
            rawProgress = Math.max(0.0f, Math.min(1.0f, mc.player.experienceProgress));
            currentXp = Math.max(0, Math.min(totalNeeded, Math.round(rawProgress * totalNeeded)));
        } else {
            level = 12;
            totalNeeded = 100;
            rawProgress = 0.68f;
            currentXp = 68;
        }

        float displayProgress = state.smoothXpProgress(rawProgress);
        float combinedOpacity = hudOpacity * xpAlpha;
        int w = bounds.unscaledW();
        int h = bounds.unscaledH();

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) bounds.x(), (float) bounds.y());
        graphics.pose().scale(bounds.scale(), bounds.scale());

        RealityTheme.drawPanel(graphics, 0, 0, w, h, combinedOpacity, RealityTheme.BORDER_BLUE, RealityTheme.CYAN_ACCENT);

        // Framed 28x28 Character Skin Portrait
        int portSize = 28;
        int px = 5;
        int py = 5;
        graphics.fill(px - 1, py - 1, px + portSize + 1, py + portSize + 1, RealityTheme.withAlpha(0xFF060E1C, xpAlpha));
        graphics.outline(px - 1, py - 1, portSize + 2, portSize + 2, RealityTheme.withAlpha(RealityTheme.CYAN_ACCENT, xpAlpha));

        Identifier skinTex = null;
        if (activeChar != null && activeChar.appearance() != null && RealityRPClientMod.characterManager() != null) {
            skinTex = RealityRPClientMod.characterManager().skinComposer().getOrComposeSkin(activeChar.appearance());
        } else if (mc.player != null) {
            skinTex = mc.player.getSkin().body().texturePath();
        }
        RealityTheme.drawPlayerPortrait(graphics, skinTex, px, py, portSize);

        // Name + Level Pill
        int infoX = px + portSize + 8;
        int infoW = w - infoX - 7;
        String lvlTag = "LVL " + level;
        int lvlW = font.width(lvlTag) + 8;
        int nameMaxW = Math.max(24, infoW - lvlW - 4);
        String clippedName = font.plainSubstrByWidth(displayName, nameMaxW);

        int textAlpha = Math.max(8, Math.round(255 * xpAlpha));
        graphics.text(font, clippedName, infoX, 6, (textAlpha << 24) | 0xF8FAFC);

        int lvlX = infoX + infoW - lvlW;
        graphics.fill(lvlX, 5, lvlX + lvlW, 16, RealityTheme.withAlpha(0xFF16376B, combinedOpacity));
        graphics.outline(lvlX, 5, lvlW, 11, RealityTheme.withAlpha(RealityTheme.CYAN_ACCENT, xpAlpha));
        graphics.text(font, lvlTag, lvlX + 4, 7, (textAlpha << 24) | 0x7DD3FC);

        // XP Progress Bar underneath username
        int barX = infoX;
        int barY = 19;
        int barW = infoW;
        int barH = 6;
        graphics.fill(barX, barY, barX + barW, barY + barH, RealityTheme.withAlpha(0xFF0A172B, combinedOpacity));
        graphics.outline(barX, barY, barW, barH, RealityTheme.withAlpha(RealityTheme.BORDER_SUBTLE, xpAlpha));
        int fillW = Math.round((barW - 2) * displayProgress);
        if (fillW > 0) {
            graphics.fillGradient(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1,
                    (textAlpha << 24) | 0x2563EB, (textAlpha << 24) | 0x38BDF8);
        }

        // Current XP / Required XP
        String xpLabel = currentXp + " / " + totalNeeded + " XP";
        graphics.text(font, xpLabel, infoX, 27, (textAlpha << 24) | 0x94A3B8);
        String pctText = Math.round(displayProgress * 100.0f) + "%";
        int pw = font.width(pctText);
        graphics.text(font, pctText, infoX + infoW - pw, 27, (textAlpha << 24) | 0x38BDF8);

        graphics.pose().popMatrix();
    }

    private void renderLocationHud(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            Font font,
            ElemBounds bounds,
            float hudOpacity,
            RealitySettings settings
    ) {
        int w = bounds.unscaledW();
        int h = bounds.unscaledH();

        String heading = "N";
        String zone = "Los Santos";
        String coords = "0, 0";
        if (mc.player != null && mc.level != null) {
            float yaw = ((mc.player.getYRot() % 360.0f) + 360.0f) % 360.0f;
            String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
            heading = dirs[Math.round(yaw / 45.0f) % 8];

            var pos = mc.player.blockPosition();
            coords = pos.getX() + ", " + pos.getZ();
            String biomeRaw = mc.level.getBiome(pos).unwrapKey()
                    .map(k -> k.identifier().getPath())
                    .orElse(mc.level.dimension().identifier().getPath());
            zone = formatBiomeName(biomeRaw);
        }

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) bounds.x(), (float) bounds.y());
        graphics.pose().scale(bounds.scale(), bounds.scale());

        RealityTheme.drawPanel(graphics, 0, 0, w, h, hudOpacity, RealityTheme.BORDER_SUBTLE, RealityTheme.BLUE_PRIMARY);
        RealityTheme.drawPinIcon(graphics, 11, h / 2, RealityTheme.CYAN_ACCENT);

        // Compass Direction Pill
        int dirW = 24;
        graphics.fill(20, 4, 20 + dirW, h - 4, RealityTheme.withAlpha(0xFF15315B, hudOpacity));
        graphics.outline(20, 4, dirW, h - 8, RealityTheme.BORDER_BLUE);
        graphics.centeredText(font, heading, 20 + dirW / 2, (h - font.lineHeight) / 2 + 1, RealityTheme.ICE_BLUE);

        boolean showCoords = settings == null || settings.showCoordinatesCompass();
        String coordStr = showCoords ? coords : "";
        int coordW = showCoords ? font.width(coordStr) + 6 : 0;
        int zoneMaxW = Math.max(40, w - 52 - coordW);
        graphics.text(font, font.plainSubstrByWidth(zone, zoneMaxW), 50, (h - font.lineHeight) / 2 + 1, RealityTheme.TEXT_PRIMARY);
        if (showCoords) {
            graphics.text(font, coordStr, w - coordW - 2, (h - font.lineHeight) / 2 + 1, RealityTheme.TEXT_SECONDARY);
        }

        graphics.pose().popMatrix();
    }

    private void renderChatHud(
            GuiGraphicsExtractor graphics,
            Font font,
            ElemBounds bounds,
            float panelAlpha,
            boolean previewMode
    ) {
        int w = bounds.unscaledW();
        int h = bounds.unscaledH();
        float bgOpacity = config.chatOpacity() * panelAlpha;

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) bounds.x(), (float) bounds.y());
        graphics.pose().scale(bounds.scale(), bounds.scale());

        if (config.chatShowBackground()) {
            RealityTheme.drawPanel(graphics, 0, 0, w, h, bgOpacity, RealityTheme.BORDER_SUBTLE, 0);
            graphics.fill(2, 4, 4, h - 4, RealityTheme.withAlpha(RealityTheme.CYAN_ACCENT, panelAlpha));
        }

        List<HudChatTracker.ChatEntry> entries;
        if (previewMode) {
            long now = System.currentTimeMillis();
            entries = List.of(
                    new HudChatTracker.ChatEntry(null, HudChatTracker.ChatChannel.SYSTEM, "System",
                            "Welcome to RealityRP!", Component.empty(), now, "18:00"),
                    new HudChatTracker.ChatEntry(null, HudChatTracker.ChatChannel.GLOBAL, "Elena Vance",
                            "Anyone near City Hall?", Component.empty(), now, "18:01"),
                    new HudChatTracker.ChatEntry(null, HudChatTracker.ChatChannel.LOCAL, "Marcus Cole",
                            "Pulling up in the cruiser now.", Component.empty(), now, "18:01")
            );
        } else {
            entries = HudChatTracker.snapshotVisible(config.chatAutoHideMessages(), 14);
        }

        int padLeft = config.chatShowBackground() ? 8 : 3;
        int wrapW = w - padLeft - 6;
        int lineStep = font.lineHeight + 2;
        int maxLines = Math.max(1, (h - 10) / lineStep);

        record RenderedLine(FormattedCharSequence seq, float alpha, int rgb) {}
        List<RenderedLine> lines = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (HudChatTracker.ChatEntry entry : entries) {
            float msgAlpha = 1.0f;
            if (!previewMode && config.chatAutoHideMessages()) {
                long age = Math.max(0L, now - entry.receivedAtMs());
                if (age > HudChatTracker.MESSAGE_VISIBLE_MS) continue;
                long remaining = HudChatTracker.MESSAGE_VISIBLE_MS - age;
                if (remaining < 500L) {
                    msgAlpha = Math.max(0.0f, remaining / 500.0f);
                }
            }
            String full = "[" + entry.timeLabel() + "] [" + entry.channel().tag + "] "
                    + (entry.channel() == HudChatTracker.ChatChannel.SYSTEM
                    ? entry.message()
                    : (entry.senderDisplay() + ": " + entry.message()));
            List<FormattedCharSequence> split = font.split(Component.literal(full), wrapW);
            for (int i = 0; i < split.size(); i++) {
                int rgb = (i == 0) ? (entry.channel().color & 0xFFFFFF) : 0xF8FAFC;
                lines.add(new RenderedLine(split.get(i), msgAlpha, rgb));
            }
        }

        int startIdx = Math.max(0, lines.size() - maxLines);
        int visibleCount = lines.size() - startIdx;
        int bottomY = h - 6 - font.lineHeight;
        for (int idx = lines.size() - 1, row = 0; idx >= startIdx; idx--, row++) {
            RenderedLine line = lines.get(idx);
            float combined = panelAlpha * line.alpha();
            int a = Math.max(8, Math.round(255 * combined));
            int ly = bottomY - row * lineStep;
            graphics.text(font, line.seq(), padLeft, ly, (a << 24) | line.rgb());
        }

        if (visibleCount == 0 && (previewMode || config.chatAlwaysVisible())) {
            int a = Math.max(8, Math.round(145 * panelAlpha));
            graphics.text(font, "Chat (Press T to talk)", padLeft, h - 6 - font.lineHeight, (a << 24) | 0x94A3B8);
        }

        graphics.pose().popMatrix();
    }

    public ElemBounds computeBounds(HudSection section, Font font, int screenW, int screenH) {
        return switch (section) {
            case LEVEL -> computeLevelBounds(screenW, screenH);
            case LOCATION -> computeLocationBounds(screenW, screenH);
            case WALLET -> computeWalletBounds(font, screenW, screenH);
            case BANK -> computeBankBounds(font, screenW, screenH);
            case HEALTH -> computeHealthBounds(screenW, screenH);
            case HUNGER -> computeHungerBounds(screenW, screenH);
            case THIRST -> computeThirstBounds(screenW, screenH);
            case CHAT -> computeChatBounds(screenW, screenH);
        };
    }

    public int defaultOffsetBaseX(HudSection section, Font font, int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        return switch (section) {
            case LEVEL -> Math.round(LEFT_CORNER_PADDING * fit);
            case LOCATION -> (screenW - Math.round(LOCATION_UNSCALED_W * config.locationScale() * fit)) / 2;
            case WALLET -> {
                String text = state.currencySymbol() + HudState.formatAmount(state.displayedWalletCents());
                int[] dims = econUnscaledDims(font, text, state.activeWalletDeltaText(), config.economyBoxStyle());
                int scaledW = Math.round(dims[0] * config.walletScale() * fit);
                yield screenW - scaledW - Math.round(RIGHT_PADDING * fit);
            }
            case BANK -> {
                String text = state.currencySymbol() + HudState.formatAmount(state.displayedBankCents());
                int[] dims = econUnscaledDims(font, text, state.activeBankDeltaText(), config.economyBoxStyle());
                int scaledW = Math.round(dims[0] * config.bankScale() * fit);
                yield screenW - scaledW - Math.round(RIGHT_PADDING * fit);
            }
            case HEALTH, HUNGER, THIRST, CHAT -> Math.round(LEFT_CORNER_PADDING * fit);
        };
    }

    public int defaultOffsetBaseY(HudSection section, Font font, int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        int[] vDims = vitalUnscaledDims(config.vitalsStyle());
        return switch (section) {
            case LEVEL, LOCATION -> Math.round(10 * fit);
            case WALLET -> {
                String text = state.currencySymbol() + HudState.formatAmount(state.displayedWalletCents());
                int[] dims = econUnscaledDims(font, text, state.activeWalletDeltaText(), config.economyBoxStyle());
                int scaledH = Math.round(dims[1] * config.walletScale() * fit);
                yield Math.round(screenH * 0.34f) - scaledH - Math.round(3 * fit);
            }
            case BANK -> Math.round(screenH * 0.34f) + Math.round(3 * fit);
            case THIRST -> {
                int scaledH = Math.round(vDims[1] * config.thirstScale() * fit);
                yield screenH - Math.round(BOTTOM_CORNER_PADDING * fit) - scaledH;
            }
            case HUNGER -> {
                int scaledH = Math.round(vDims[1] * config.hungerScale() * fit);
                int belowHeight = config.showThirst()
                        ? (Math.round(vDims[1] * config.thirstScale() * fit) + Math.round(STACK_GAP * fit))
                        : 0;
                yield screenH - Math.round(BOTTOM_CORNER_PADDING * fit) - belowHeight - scaledH;
            }
            case HEALTH -> {
                int scaledH = Math.round(vDims[1] * config.healthScale() * fit);
                int belowHeight = 0;
                if (config.showThirst()) {
                    belowHeight += Math.round(vDims[1] * config.thirstScale() * fit) + Math.round(STACK_GAP * fit);
                }
                if (config.showHunger()) {
                    belowHeight += Math.round(vDims[1] * config.hungerScale() * fit) + Math.round(STACK_GAP * fit);
                }
                yield screenH - Math.round(BOTTOM_CORNER_PADDING * fit) - belowHeight - scaledH;
            }
            case CHAT -> {
                int scaledH = Math.round(config.chatHeight() * config.chatScale() * fit);
                int vitalsTop = defaultOffsetBaseY(HudSection.HEALTH, font, screenW, screenH);
                yield Math.max(Math.round(56 * fit), vitalsTop - Math.round(10 * fit) - scaledH);
            }
        };
    }

    public ElemBounds computeLevelBounds(int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        float scale = config.levelScale() * fit;
        int scaledW = Math.round(LEVEL_UNSCALED_W * scale);
        int scaledH = Math.round(LEVEL_UNSCALED_H * scale);
        int defaultX = Math.round(LEFT_CORNER_PADDING * fit);
        int defaultY = Math.round(10 * fit);
        int x = clampCoord(defaultX + Math.round(config.levelOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.levelOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, LEVEL_UNSCALED_W, LEVEL_UNSCALED_H, scale);
    }

    public ElemBounds computeLocationBounds(int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        float scale = config.locationScale() * fit;
        int scaledW = Math.round(LOCATION_UNSCALED_W * scale);
        int scaledH = Math.round(LOCATION_UNSCALED_H * scale);
        int defaultX = (screenW - scaledW) / 2;
        int defaultY = Math.round(10 * fit);
        int x = clampCoord(defaultX + Math.round(config.locationOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.locationOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, LOCATION_UNSCALED_W, LOCATION_UNSCALED_H, scale);
    }

    public ElemBounds computeWalletBounds(Font font, int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        String text = state.currencySymbol() + HudState.formatAmount(state.displayedWalletCents());
        String delta = state.activeWalletDeltaText();
        int[] dims = econUnscaledDims(font, text, delta, config.economyBoxStyle());
        float scale = config.walletScale() * fit;
        int scaledW = Math.round(dims[0] * scale);
        int scaledH = Math.round(dims[1] * scale);
        int defaultX = defaultOffsetBaseX(HudSection.WALLET, font, screenW, screenH);
        int defaultY = defaultOffsetBaseY(HudSection.WALLET, font, screenW, screenH);
        int x = clampCoord(defaultX + Math.round(config.walletOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.walletOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, dims[0], dims[1], scale);
    }

    public ElemBounds computeBankBounds(Font font, int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        String text = state.currencySymbol() + HudState.formatAmount(state.displayedBankCents());
        String delta = state.activeBankDeltaText();
        int[] dims = econUnscaledDims(font, text, delta, config.economyBoxStyle());
        float scale = config.bankScale() * fit;
        int scaledW = Math.round(dims[0] * scale);
        int scaledH = Math.round(dims[1] * scale);
        int defaultX = defaultOffsetBaseX(HudSection.BANK, font, screenW, screenH);
        int defaultY = defaultOffsetBaseY(HudSection.BANK, font, screenW, screenH);
        int x = clampCoord(defaultX + Math.round(config.bankOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.bankOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, dims[0], dims[1], scale);
    }

    private static int[] econUnscaledDims(Font font, String value, String delta, EconomyBoxStyle style) {
        int contentW = 24 + font.width(value) + (delta != null ? 6 + font.width(delta) : 0);
        int padX = style == EconomyBoxStyle.MINIMAL ? 4 : 9;
        int w = Math.max(106, contentW) + padX * 2;
        int h = style == EconomyBoxStyle.MINIMAL ? 18 : 24;
        return new int[]{w, h};
    }

    public ElemBounds computeThirstBounds(int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        int[] dims = vitalUnscaledDims(config.vitalsStyle());
        float scale = config.thirstScale() * fit;
        int scaledW = Math.round(dims[0] * scale);
        int scaledH = Math.round(dims[1] * scale);
        int defaultX = Math.round(LEFT_CORNER_PADDING * fit);
        int defaultY = screenH - Math.round(BOTTOM_CORNER_PADDING * fit) - scaledH;
        int x = clampCoord(defaultX + Math.round(config.thirstOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.thirstOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, dims[0], dims[1], scale);
    }

    public ElemBounds computeHungerBounds(int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        int[] dims = vitalUnscaledDims(config.vitalsStyle());
        float scale = config.hungerScale() * fit;
        int scaledW = Math.round(dims[0] * scale);
        int scaledH = Math.round(dims[1] * scale);
        int belowHeight = config.showThirst()
                ? (Math.round(dims[1] * config.thirstScale() * fit) + Math.round(STACK_GAP * fit))
                : 0;
        int defaultX = Math.round(LEFT_CORNER_PADDING * fit);
        int defaultY = screenH - Math.round(BOTTOM_CORNER_PADDING * fit) - belowHeight - scaledH;
        int x = clampCoord(defaultX + Math.round(config.hungerOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.hungerOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, dims[0], dims[1], scale);
    }

    public ElemBounds computeHealthBounds(int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        int[] dims = vitalUnscaledDims(config.vitalsStyle());
        float scale = config.healthScale() * fit;
        int scaledW = Math.round(dims[0] * scale);
        int scaledH = Math.round(dims[1] * scale);
        int belowHeight = 0;
        if (config.showThirst()) belowHeight += Math.round(dims[1] * config.thirstScale() * fit) + Math.round(STACK_GAP * fit);
        if (config.showHunger()) belowHeight += Math.round(dims[1] * config.hungerScale() * fit) + Math.round(STACK_GAP * fit);
        int defaultX = Math.round(LEFT_CORNER_PADDING * fit);
        int defaultY = screenH - Math.round(BOTTOM_CORNER_PADDING * fit) - belowHeight - scaledH;
        int x = clampCoord(defaultX + Math.round(config.healthOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.healthOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, dims[0], dims[1], scale);
    }

    public ElemBounds computeChatBounds(int screenW, int screenH) {
        float fit = computeUiFitScale(screenW, screenH);
        float scale = config.chatScale() * fit;
        int cw = config.chatWidth();
        int ch = config.chatHeight();
        int scaledW = Math.round(cw * scale);
        int scaledH = Math.round(ch * scale);

        int defaultX = Math.round(LEFT_CORNER_PADDING * fit);
        int[] vDims = vitalUnscaledDims(config.vitalsStyle());
        int belowVitals = 0;
        if (config.showThirst()) belowVitals += Math.round(vDims[1] * config.thirstScale() * fit) + Math.round(STACK_GAP * fit);
        if (config.showHunger()) belowVitals += Math.round(vDims[1] * config.hungerScale() * fit) + Math.round(STACK_GAP * fit);
        if (config.showHealth()) belowVitals += Math.round(vDims[1] * config.healthScale() * fit);
        int vitalsTop = screenH - Math.round(BOTTOM_CORNER_PADDING * fit) - belowVitals;
        int defaultY = Math.max(Math.round(56 * fit), vitalsTop - Math.round(10 * fit) - scaledH);

        int x = clampCoord(defaultX + Math.round(config.chatOffsetX() * fit), screenW, scaledW);
        int y = clampCoord(defaultY + Math.round(config.chatOffsetY() * fit), screenH, scaledH);
        return new ElemBounds(x, y, scaledW, scaledH, cw, ch, scale);
    }

    private static int[] vitalUnscaledDims(GaugeStyle style) {
        if (style == GaugeStyle.BAR) {
            return new int[]{BAR_TOTAL_WIDTH, BAR_HEIGHT};
        }
        return new int[]{SHAPE_SIZE, SHAPE_SIZE};
    }

    private static int clampCoord(int value, int screenDim, int elemDim) {
        return Math.max(4, Math.min(Math.max(4, screenDim - elemDim - 4), value));
    }

    private void renderEconomyCard(
            GuiGraphicsExtractor graphics,
            Font font,
            ElemBounds bounds,
            float opacity,
            float alpha,
            float slideX,
            Identifier icon,
            String tag,
            String value,
            int valueRgb,
            String deltaText,
            boolean deltaPositive,
            int accentRgb
    ) {
        EconomyBoxStyle boxStyle = config.economyBoxStyle();
        int w = bounds.unscaledW();
        int h = bounds.unscaledH();

        graphics.pose().pushMatrix();
        graphics.pose().translate(bounds.x() + slideX, (float) bounds.y());
        graphics.pose().scale(bounds.scale(), bounds.scale());

        int textAlpha = Math.max(8, Math.round(255 * alpha));

        if (boxStyle != EconomyBoxStyle.MINIMAL) {
            RealityTheme.drawPanel(graphics, 0, 0, w, h, opacity, RealityTheme.BORDER_SUBTLE, accentRgb);
            graphics.fill(2, 4, 4, h - 4, RealityTheme.withAlpha(accentRgb, alpha));
        }

        int padX = boxStyle == EconomyBoxStyle.MINIMAL ? 4 : 9;
        int iconSize = 14;
        int iconY = (h - iconSize) / 2;
        int iconColor = (textAlpha << 24) | 0xFFFFFF;
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                icon,
                padX, iconY,
                0.0f, 0.0f,
                iconSize, iconSize,
                iconSize, iconSize,
                iconColor
        );

        int valX = padX + iconSize + 6;
        int valY = (h - font.lineHeight) / 2 + 1;
        graphics.text(font, value, valX, valY, (textAlpha << 24) | (valueRgb & 0xFFFFFF));

        if (deltaText != null) {
            int deltaRgb = deltaPositive ? 0x34D399 : 0xF43F5E;
            int dw = font.width(deltaText);
            graphics.text(font, deltaText, w - padX - dw, valY, (textAlpha << 24) | deltaRgb);
        }

        graphics.pose().popMatrix();
    }

    private void renderVitalElement(
            GuiGraphicsExtractor graphics,
            ElemBounds bounds,
            GaugeStyle style,
            boolean showBg,
            ShapeRingRenderer shapeRenderer,
            Identifier iconTex,
            float percent,
            int normalRgb,
            int lowRgb,
            float hudOpacity
    ) {
        float pct = Math.max(0.0f, Math.min(100.0f, percent));
        int accentRgb = pct <= 25.0f ? 0xF43F5E : (pct <= 50.0f ? lowRgb : normalRgb);

        graphics.pose().pushMatrix();
        graphics.pose().translate((float) bounds.x(), (float) bounds.y());
        graphics.pose().scale(bounds.scale(), bounds.scale());

        if (style == GaugeStyle.BAR) {
            renderLongBarGauge(graphics, iconTex, pct, accentRgb, showBg, hudOpacity);
        } else {
            Identifier shapeTex = shapeRenderer.ensureUpdated(style, pct, accentRgb, showBg);
            graphics.blit(RenderPipelines.GUI_TEXTURED, shapeTex, 0, 0, 0.0f, 0.0f, SHAPE_SIZE, SHAPE_SIZE, SHAPE_SIZE, SHAPE_SIZE);
            int iconSize = 15;
            int ix = (SHAPE_SIZE - iconSize) / 2;
            int iy = (SHAPE_SIZE - iconSize) / 2;
            graphics.blit(RenderPipelines.GUI_TEXTURED, iconTex, ix, iy, 0.0f, 0.0f, iconSize, iconSize, iconSize, iconSize);
        }

        graphics.pose().popMatrix();
    }

    private void renderLongBarGauge(
            GuiGraphicsExtractor graphics,
            Identifier iconTex,
            float pct,
            int accentRgb,
            boolean showBg,
            float hudOpacity
    ) {
        if (showBg) {
            RealityTheme.drawPanel(graphics, 0, 0, BAR_ICON_BOX_SIZE, BAR_HEIGHT, hudOpacity, RealityTheme.BORDER_SUBTLE, accentRgb);
        } else {
            graphics.outline(0, 0, BAR_ICON_BOX_SIZE, BAR_HEIGHT, RealityTheme.withAlpha(accentRgb, 0.65f));
        }
        int iconSize = 14;
        graphics.blit(RenderPipelines.GUI_TEXTURED, iconTex,
                (BAR_ICON_BOX_SIZE - iconSize) / 2, (BAR_HEIGHT - iconSize) / 2,
                0.0f, 0.0f, iconSize, iconSize, iconSize, iconSize);

        int barX = BAR_ICON_BOX_SIZE + BAR_GAP;
        if (showBg) {
            RealityTheme.drawPanel(graphics, barX, 0, BAR_METER_WIDTH, BAR_HEIGHT, hudOpacity, RealityTheme.BORDER_SUBTLE, 0);
        } else {
            graphics.fill(barX, 2, barX + BAR_METER_WIDTH, BAR_HEIGHT - 2, 0x5508101E);
            graphics.outline(barX, 2, BAR_METER_WIDTH, BAR_HEIGHT - 4, RealityTheme.BORDER_SUBTLE);
        }

        int pad = 4;
        int trackX = barX + pad;
        int trackY = 6;
        int trackW = BAR_METER_WIDTH - pad * 2;
        int trackH = BAR_HEIGHT - trackY * 2;
        graphics.fill(trackX, trackY, trackX + trackW, trackY + trackH, 0xCC0D1A2E);
        int fillW = Math.round(trackW * (pct / 100.0f));
        if (fillW > 0) {
            graphics.fillGradient(trackX, trackY, trackX + fillW, trackY + trackH,
                    0xFF000000 | (accentRgb & 0xFFFFFF), 0xFF38BDF8);
        }
    }

    private static String formatBiomeName(String raw) {
        if (raw == null || raw.isBlank()) return "RealityRP";
        String clean = raw.replace('_', ' ');
        StringBuilder out = new StringBuilder();
        for (String p : clean.split(" ")) {
            if (p.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return out.toString();
    }
}
