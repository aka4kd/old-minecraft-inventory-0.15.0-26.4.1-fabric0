package pocketinv;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

public class PocketInv implements ClientModInitializer {
    /** true = показывать стандартный инвентарь. */
    static boolean vanillaMode;
    static KeyMapping toggle;

    @Override
    public void onInitializeClient() {
        toggle = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.pocketinv.vanilla", InputConstants.KEY_V, KeyMapping.Category.INVENTORY));

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            boolean creative = screen instanceof CreativeModeInventoryScreen;
            boolean survival = screen instanceof InventoryScreen
                    && client.player != null && !client.player.hasInfiniteMaterials();
            if (!creative && !survival) {
                if (!vanillaMode && screen instanceof AbstractContainerScreen<?> container
                        && !(screen instanceof InventoryScreen)
                        && PocketContainer.supports(container.getMenu())) {
                    client.execute(() -> client.gui.setScreen(
                            new PocketContainer(container.getMenu(), container.getTitle())));
                }
                return;
            }

            if (!vanillaMode) {
                client.execute(() -> client.gui.setScreen(new PocketScreen()));
                return;
            }
            ScreenKeyboardEvents.afterKeyPress(screen).register((s, event) -> {
                if (toggle.matches(event) && !(s.getFocused() instanceof EditBox)) {
                    vanillaMode = false;
                    client.execute(() -> client.gui.setScreen(new PocketScreen()));
                }
            });
        });
    }
}
