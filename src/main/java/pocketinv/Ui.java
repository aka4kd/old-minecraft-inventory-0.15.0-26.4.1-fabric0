package pocketinv;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Общая отрисовка и мелочи для обоих экранов. */
final class Ui {
    static void bevel(GuiGraphicsExtractor g, int x, int y, int w, int h, int topLeft, int bottomRight, int fill) {
        g.fill(x, y, x + w, y + h, bottomRight);
        g.fill(x, y, x + w - 1, y + h - 1, topLeft);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    static void slot(GuiGraphicsExtractor g, int x, int y, int size) {
        bevel(g, x, y, size, size, 0xFF1F1D1D, 0xFF6E6667, 0xFF484344);
    }

    static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean pressed, boolean enabled) {
        bevel(g, x, y, w, h, pressed ? 0xFF2E2A2B : 0xFFBDAEA9, pressed ? 0xFFBDAEA9 : 0xFF2E2A2B,
                pressed || !enabled ? 0xFF6A605E : 0xFF948681);
    }

    static void sound() {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    /** Номер ячейки для клавиш 1-9 (0..8) и F (40), иначе -1. */
    static int swapKey(KeyEvent event) {
        var options = Minecraft.getInstance().options;
        if (options.keySwapOffhand.matches(event)) return 40;
        for (int i = 0; i < 9; i++) {
            if (options.keyHotbarSlots[i].matches(event)) return i;
        }
        return -1;
    }

    /** Название предмета, а под ним только его зачарования. */
    static void describe(GuiGraphicsExtractor g, Font font, ItemStack stack, int centerX, int bottom) {
        if (stack.isEmpty()) return;
        List<Component> lines = new ArrayList<>();
        lines.add(stack.getHoverName());
        for (var type : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) {
            ItemEnchantments enchants = stack.getOrDefault(type, ItemEnchantments.EMPTY);
            for (var e : enchants.entrySet()) {
                lines.add(Enchantment.getFullname(e.getKey(), e.getIntValue()));
            }
        }
        int w = 0;
        for (Component line : lines) w = Math.max(w, font.width(line));
        int y = bottom - lines.size() * 10;
        g.nextStratum();
        g.fill(centerX - w / 2 - 3, y - 2, centerX + w / 2 + 4, bottom, 0xE0100010);
        for (int i = 0; i < lines.size(); i++) {
            g.centeredText(font, lines.get(i), centerX, y + i * 10, i == 0 ? 0xFFFFFFFF : 0xFFAAAAAA);
        }
    }

    record Recipe(RecipeDisplayEntry entry, ItemStack result, boolean craftable) {}

    /** Открытые в книге рецепты, помещающиеся в сетку grid x grid. */
    static List<Recipe> recipes(int grid) {
        var mc = Minecraft.getInstance();
        var contents = new StackedItemContents();
        mc.player.getInventory().fillStackedContents(contents);
        var context = SlotDisplayContext.fromLevel(mc.level);
        List<Recipe> found = new ArrayList<>();
        for (RecipeCollection collection : mc.player.getRecipeBook().getCollections()) {
            for (RecipeDisplayEntry entry : collection.getRecipes()) {
                boolean fits = switch (entry.display()) {
                    case ShapedCraftingRecipeDisplay d -> d.width() <= grid && d.height() <= grid;
                    case ShapelessCraftingRecipeDisplay d -> d.ingredients().size() <= grid * grid;
                    default -> false;
                };
                if (!fits) continue;
                var results = entry.resultItems(context);
                if (!results.isEmpty()) found.add(new Recipe(entry, results.get(0), entry.canCraft(contents)));
            }
        }
        found.sort((p, q) -> Boolean.compare(q.craftable, p.craftable));
        return found;
    }
}
