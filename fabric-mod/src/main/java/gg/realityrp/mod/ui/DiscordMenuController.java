package gg.realityrp.mod.ui;

import gg.realityrp.mod.auth.DiscordAuthManager;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;

public final class DiscordMenuController {

    private DiscordMenuController() {}

    public static void register(DiscordAuthManager authManager) {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof TitleScreen) && !(screen instanceof JoinMultiplayerScreen)) {
                return;
            }

            DiscordAccountWidget widget = new DiscordAccountWidget(screen, authManager, scaledWidth);
            Screens.getWidgets(screen).add(widget);

            ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) ->
                    widget.renderOverlay(graphics, mouseX, mouseY)
            );

            ScreenMouseEvents.allowMouseClick(screen).register((s, event) ->
                    !widget.handleOverlayMouseClick(event.x(), event.y(), event.button())
            );
        });
    }
}
