package pocketinv;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;

public class PocketInv implements ClientModInitializer {
    /** Ванильный экран, открытый кнопкой-сундуком: его не подменяем. */
    static Screen allowed;

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof CreativeModeInventoryScreen && screen != allowed) {
                client.execute(() -> client.gui.setScreen(new PocketScreen()));
            }
        });
    }
}
