package pocketinv;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.enchantment.Enchantment;

/** Все блоки и мобы с инвентарём: слева ваши вещи, справа содержимое. */
public class PocketContainer extends Screen {
    private static final int W = 480, H = 270;
    private static final Identifier DIRT = Identifier.withDefaultNamespace("textures/block/dirt.png");

    private record Cell(int slot, int x, int y) {}

    private final AbstractContainerMenu menu;
    private float scale = 1, left, top;
    private int scroll, pressed, takeTicks;
    private EditBox nameBox;
    private ItemStack named = ItemStack.EMPTY;
    private List<Ui.Recipe> recipes = new ArrayList<>();
    private Ui.Recipe chosen;

    static boolean supports(AbstractContainerMenu m) {
        return m instanceof ChestMenu || m instanceof ShulkerBoxMenu || m instanceof HopperMenu
                || m instanceof DispenserMenu || m instanceof CrafterMenu || m instanceof CraftingMenu
                || m instanceof AbstractFurnaceMenu || m instanceof BrewingStandMenu || m instanceof AnvilMenu
                || m instanceof EnchantmentMenu || m instanceof GrindstoneMenu || m instanceof CartographyTableMenu
                || m instanceof SmithingMenu || m instanceof LoomMenu || m instanceof StonecutterMenu
                || m instanceof MerchantMenu || isMount(m);
    }

    private static boolean isMount(AbstractContainerMenu m) {
        String name = m.getClass().getSimpleName();
        return name.contains("Horse") || name.contains("Nautilus");
    }

    public PocketContainer(AbstractContainerMenu menu, Component title) {
        super(title);
        this.menu = menu;
    }

    @Override
    protected void init() {
        scale = Math.min(width / (float) W, height / (float) H);
        left = (width - W * scale) / 2;
        top = (height - H * scale) / 2;
        if (menu instanceof AnvilMenu) {
            nameBox = new EditBox(font, sx(262), sy(90), (int) (150 * scale), 20, Component.literal("Название"));
            nameBox.setMaxLength(50);
            named = ItemStack.EMPTY;
            nameBox.setResponder(text -> {
                if (((AnvilMenu) menu).setItemName(text)) {
                    minecraft.player.connection.send(new ServerboundRenameItemPacket(text));
                }
            });
            addRenderableWidget(nameBox);
        }
        if (menu instanceof CraftingMenu) recipes = Ui.recipes(3);
    }

    private int sx(int x) { return (int) (left + x * scale); }
    private int sy(int y) { return (int) (top + y * scale); }

    private List<Cell> cells() {
        List<Cell> list = new ArrayList<>();
        List<Integer> own = new ArrayList<>();
        for (int i = 0; i < menu.slots.size(); i++) {
            var slot = menu.slots.get(i);
            if (slot.container != minecraft.player.getInventory()) {
                own.add(i);
            } else if (!(menu instanceof CraftingMenu)) {
                int n = slot.getContainerSlot();
                if (n < 9) list.add(new Cell(i, 4 + n * 26, 32));
                else if (n < 36) list.add(new Cell(i, 4 + (n - 9) % 9 * 26, 58 + (n - 9) / 9 * 26));
            }
        }
        if (menu instanceof CraftingMenu) return list;

        int[][] p = null;
        if (menu instanceof AbstractFurnaceMenu) p = new int[][] {{300, 80}, {300, 140}, {390, 110}};
        else if (menu instanceof BrewingStandMenu) p = new int[][] {{300, 130}, {347, 140}, {394, 130}, {347, 72}, {260, 72}};
        else if (menu instanceof AnvilMenu) p = new int[][] {{262, 124}, {312, 124}, {386, 124}};
        else if (menu instanceof GrindstoneMenu || menu instanceof CartographyTableMenu) p = new int[][] {{290, 80}, {290, 120}, {390, 100}};
        else if (menu instanceof SmithingMenu) p = new int[][] {{260, 110}, {286, 110}, {312, 110}, {400, 110}};
        else if (menu instanceof EnchantmentMenu) p = new int[][] {{250, 40}, {250, 72}};
        else if (menu instanceof LoomMenu) p = new int[][] {{250, 40}, {276, 40}, {302, 40}, {430, 40}};
        else if (menu instanceof StonecutterMenu) p = new int[][] {{260, 40}, {430, 40}};
        else if (menu instanceof MerchantMenu) p = new int[][] {{300, 40}, {330, 40}, {420, 40}};

        int count = own.size();
        for (int n = 0; n < count; n++) {
            int x, y;
            if (p != null) {
                x = p[n][0];
                y = p[n][1];
            } else if (menu instanceof HopperMenu) {
                x = 295 + n * 26;
                y = 32;
            } else if (menu instanceof DispenserMenu || menu instanceof CrafterMenu) {
                x = n < 9 ? 300 + n % 3 * 26 : 420;
                y = n < 9 ? 70 + n / 3 * 26 : 96;
            } else if (isMount(menu)) { // седло, броня, затем сумки осла
                x = n < 2 ? 247 : 247 + (n - 2) % 5 * 26;
                y = n < 2 ? 50 + n * 30 : 180 + (n - 2) / 5 * 26;
            } else { // сундуки, бочки, шалкеры и прочее: по 9 в ряд
                x = 243 + n % 9 * 26;
                y = 32 + n / 9 * 26;
            }
            list.add(new Cell(own.get(n), x, y));
        }
        return list;
    }

    private static boolean in(double x, double y, int rx, int ry, int w, int h) {
        return x >= rx && x < rx + w && y >= ry && y < ry + h;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        for (int x = 0; x < width; x += 32) {
            for (int y = 0; y < height; y += 32) {
                g.blit(GuiPipeline.TEXTURED, DIRT, x, y, 0, 0, 32, 32, 32, 32);
            }
        }
        g.fill(0, 0, width, height, 0x99000000);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);
        Ui.bevel(g, 0, 0, 480, 25, 0xFF8F8588, 0xFF3C383A, 0xFF71686F);
        Ui.bevel(g, 0, 26, 480, 244, 0xFFBDAEA9, 0xFF4F474A, 0xFF948681);
        g.fill(3, 30, 239, 267, 0xFF333333);
        Ui.button(g, 459, 2, 19, 19, false, true);
        g.centeredText(font, "✕", 469, 8, 0xFFFFFFFF);
        if (menu instanceof CraftingMenu) {
            g.centeredText(font, title, 240, 8, 0xFFFFFFFF);
        } else {
            g.centeredText(font, Component.translatable("container.inventory"), 120, 8, 0xFFFFFFFF);
            g.centeredText(font, title, 350, 8, 0xFFFFFFFF);
        }
        g.pose().popMatrix();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        double mx = (g.mouseX() - left) / scale, my = (g.mouseY() - top) / scale;
        ItemStack hovered = ItemStack.EMPTY;

        if (isMount(menu)) {
            Entity mount = minecraft.player.getVehicle() != null ? minecraft.player.getVehicle() : minecraft.crosshairPickEntity;
            if (mount instanceof LivingEntity) {
                EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g, sx(290), sy(40), sx(470), sy(175),
                        45 * scale, 0.25F, mount);
            }
        }

        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);
        drawExtras(g, mx, my);

        for (Cell c : cells()) {
            Ui.slot(g, c.x, c.y, 26);
            ItemStack stack = menu.getSlot(c.slot).getItem();
            g.item(stack, c.x + 5, c.y + 5);
            g.itemDecorations(font, stack, c.x + 5, c.y + 5);
            if (menu instanceof CrafterMenu crafter && c.slot < 9 && crafter.isSlotDisabled(c.slot)) {
                g.centeredText(font, "✕", c.x + 13, c.y + 9, 0xFFFF5555);
            }
            if (in(mx, my, c.x, c.y, 26, 26)) {
                hovered = stack;
                g.fill(c.x + 1, c.y + 1, c.x + 25, c.y + 25, 0x40FFFFFF);
            }
        }
        g.pose().popMatrix();
        super.extractRenderState(g); // поле ввода наковальни

        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);
        Ui.describe(g, font, hovered, 120, 264);
        ItemStack cursor = menu.getCarried();
        if (!cursor.isEmpty()) {
            g.nextStratum();
            g.item(cursor, (int) mx - 8, (int) my - 8);
            g.itemDecorations(font, cursor, (int) mx - 8, (int) my - 8);
        }
        g.pose().popMatrix();
    }

    private void bar(GuiGraphicsExtractor g, int x, int y, int w, float part, int color) {
        g.fill(x, y, x + w, y + 4, 0xFF4F474A);
        g.fill(x, y, x + (int) (w * Math.max(0, Math.min(1, part))), y + 4, color);
    }

    private void drawExtras(GuiGraphicsExtractor g, double mx, double my) {
        var context = SlotDisplayContext.fromLevel(minecraft.level);
        if (menu instanceof AbstractFurnaceMenu furnace) {
            bar(g, 340, 122, 36, furnace.getBurnProgress(), 0xFFFFFFFF);
            bar(g, 300, 120, 26, furnace.getLitProgress(), 0xFFFF9933);
        } else if (menu instanceof BrewingStandMenu brewing) {
            int ticks = brewing.getBrewingTicks();
            bar(g, 385, 84, 40, ticks > 0 ? 1 - ticks / 400F : 0, 0xFFFFFFFF);
            bar(g, 260, 102, 26, brewing.getFuel() / 20F, 0xFFFFCC33);
        } else if (menu instanceof AnvilMenu anvil) {
            g.text(font, "Ремонт и смена названия", 262, 76, 0xFFFFFFFF);
            g.text(font, "+", 297, 133, 0xFFFFFFFF);
            g.text(font, "->", 355, 133, 0xFFFFFFFF);
            if (anvil.getCost() > 0) g.text(font, "Стоимость: " + anvil.getCost(), 262, 160, 0xFF80FF20);
            ItemStack input = menu.getSlot(0).getItem();
            if (!ItemStack.matches(input, named)) {
                named = input.copy();
                nameBox.setValue(input.isEmpty() ? "" : input.getHoverName().getString());
            }
        } else if (menu instanceof EnchantmentMenu table) {
            var ids = minecraft.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap();
            for (int i = 0; i < 3; i++) {
                int y = 40 + i * 28;
                Ui.bevel(g, 282, y, 190, 26, 0xFFD8C8A0, 0xFF4F474A, 0xFFA09070);
                if (table.costs[i] <= 0) continue;
                var holder = ids.byId(table.enchantClue[i]);
                if (holder != null) {
                    g.text(font, Enchantment.getFullname(holder, table.levelClue[i]), 288, y + 9, 0xFFFFFFFF);
                }
                g.text(font, String.valueOf(table.costs[i]), 456, y + 15, 0xFF80FF20);
            }
        } else if (menu instanceof StonecutterMenu cutter) {
            var list = cutter.getVisibleRecipes().entries();
            for (int i = 0; i < list.size() && i < 32; i++) {
                int x = 252 + i % 8 * 26, y = 80 + i / 8 * 26;
                Ui.button(g, x, y, 26, 26, i == cutter.getSelectedRecipeIndex(), true);
                g.item(list.get(i).recipe().optionDisplay().resolveForFirstStack(context), x + 5, y + 5);
            }
        } else if (menu instanceof LoomMenu loom) {
            var list = loom.getSelectablePatterns();
            for (int i = scroll; i < list.size() && i < scroll + 16; i++) {
                int x = 248 + (i - scroll) % 2 * 114, y = 76 + (i - scroll) / 2 * 20;
                Ui.button(g, x, y, 112, 18, i == loom.getSelectedBannerPatternIndex(), true);
                String name = list.get(i).unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
                g.text(font, font.plainSubstrByWidth(name, 104), x + 4, y + 5, 0xFFFFFFFF);
            }
        } else if (menu instanceof MerchantMenu merchant) {
            var offers = merchant.getOffers();
            for (int i = scroll; i < offers.size() && i < scroll + 6; i++) {
                var offer = offers.get(i);
                int y = 72 + (i - scroll) * 26;
                Ui.button(g, 270, y, 180, 24, false, !offer.isOutOfStock());
                ItemStack[] row = {offer.getCostA(), offer.getCostB(), offer.getResult()};
                for (int n = 0; n < 3; n++) {
                    g.item(row[n], 280 + n * 66, y + 4);
                    g.itemDecorations(font, row[n], 280 + n * 66, y + 4);
                }
                g.text(font, offer.isOutOfStock() ? "✕" : "->", 395, y + 8, 0xFFFFFFFF);
            }
        } else if (menu instanceof CraftingMenu) {
            for (int i = scroll * 9; i < recipes.size() && i < scroll * 9 + 81; i++) {
                Ui.Recipe r = recipes.get(i);
                int n = i - scroll * 9, x = 4 + n % 9 * 26, y = 32 + n / 9 * 26;
                Ui.slot(g, x, y, 26);
                g.item(r.result(), x + 5, y + 5);
                if (!r.craftable()) g.fill(x + 1, y + 1, x + 25, y + 25, 0x99222222);
                if (in(mx, my, x, y, 26, 26)) g.fill(x + 1, y + 1, x + 25, y + 25, 0x40FFFFFF);
            }
            for (int i = 0; i < 9; i++) Ui.slot(g, 330 + i % 3 * 20, 36 + i / 3 * 20, 20);
            if (chosen == null) return;
            int cols = 3;
            List<SlotDisplay> parts = switch (chosen.entry().display()) {
                case ShapedCraftingRecipeDisplay d -> {
                    cols = d.width();
                    yield d.ingredients();
                }
                case ShapelessCraftingRecipeDisplay d -> d.ingredients();
                default -> List.of();
            };
            for (int i = 0; i < parts.size(); i++) {
                g.item(parts.get(i).resolveForFirstStack(context), 332 + i % cols * 20, 38 + i / cols * 20);
            }
            g.centeredText(font, chosen.result().getHoverName(), 360, 104, 0xFFFFFFFF);
            Ui.button(g, 327, 118, 66, 26, pressed > 0, chosen.craftable());
            int shift = pressed > 0 ? 1 : 0;
            g.text(font, chosen.result().getCount() + " x", 337 + shift, 127 + shift, 0xFFFFFFFF);
            g.item(chosen.result(), 366 + shift, 123 + shift);
        }
    }

    private void click(int slot, int button, ContainerInput type) {
        minecraft.gameMode.handleContainerInput(menu.containerId, slot, button, type, minecraft.player);
    }

    /** Кнопка внутри меню (чары, камнерез, ткацкий станок). */
    private void press(int id) {
        if (menu.clickMenuButton(minecraft.player, id)) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            Ui.sound();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = (event.x() - left) / scale, y = (event.y() - top) / scale;
        int button = event.button() == 3 ? 1 : 0;
        if (in(x, y, 459, 2, 19, 19)) {
            onClose();
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        setFocused(null);

        for (Cell c : cells()) {
            if (!in(x, y, c.x, c.y, 26, 26)) continue;
            if (menu instanceof CrafterMenu crafter && c.slot < 9 && menu.getCarried().isEmpty()
                    && !menu.getSlot(c.slot).hasItem() && (button == 1 || crafter.isSlotDisabled(c.slot))) {
                boolean enable = crafter.isSlotDisabled(c.slot);
                crafter.setSlotState(c.slot, enable);
                minecraft.gameMode.handleSlotStateChanged(c.slot, menu.containerId, enable);
                Ui.sound();
            } else {
                click(c.slot, button, event.hasShiftDown() ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP);
            }
            return true;
        }

        if (menu instanceof EnchantmentMenu) {
            for (int i = 0; i < 3; i++) if (in(x, y, 282, 40 + i * 28, 190, 26)) press(i);
        } else if (menu instanceof StonecutterMenu cutter) {
            for (int i = 0; i < cutter.getVisibleRecipes().entries().size() && i < 32; i++) {
                if (in(x, y, 252 + i % 8 * 26, 80 + i / 8 * 26, 26, 26)) press(i);
            }
        } else if (menu instanceof LoomMenu loom) {
            for (int i = scroll; i < loom.getSelectablePatterns().size() && i < scroll + 16; i++) {
                if (in(x, y, 248 + (i - scroll) % 2 * 114, 76 + (i - scroll) / 2 * 20, 112, 18)) press(i);
            }
        } else if (menu instanceof MerchantMenu merchant) {
            for (int i = scroll; i < merchant.getOffers().size() && i < scroll + 6; i++) {
                if (in(x, y, 270, 72 + (i - scroll) * 26, 180, 24)) {
                    merchant.setSelectionHint(i);
                    merchant.tryMoveItems(i);
                    minecraft.player.connection.send(new ServerboundSelectTradePacket(i));
                    Ui.sound();
                }
            }
        } else if (menu instanceof CraftingMenu) {
            for (int i = scroll * 9; i < recipes.size() && i < scroll * 9 + 81; i++) {
                int n = i - scroll * 9;
                if (in(x, y, 4 + n % 9 * 26, 32 + n / 9 * 26, 26, 26)) {
                    chosen = recipes.get(i);
                    Ui.sound();
                    return true;
                }
            }
            if (chosen != null && chosen.craftable() && in(x, y, 327, 118, 66, 26)) {
                minecraft.gameMode.handlePlaceRecipe(menu.containerId, chosen.entry().id(), event.hasShiftDown());
                takeTicks = 40;
                pressed = 4;
                Ui.sound();
                return true;
            }
        }
        if (!in(x, y, 0, 0, 480, 270)) click(-999, button, ContainerInput.PICKUP);
        return true;
    }

    @Override
    public void tick() {
        if (minecraft.player.containerMenu != menu) {
            minecraft.gui.setScreen(null);
            return;
        }
        if (pressed > 0) pressed--;
        if (menu instanceof CraftingMenu) {
            recipes = Ui.recipes(3);
            if (chosen != null) {
                var id = chosen.entry().id();
                chosen = recipes.stream().filter(r -> r.entry().id().equals(id)).findFirst().orElse(null);
            }
            if (takeTicks > 0) {
                takeTicks--;
                if (menu.getSlot(0).hasItem()) {
                    click(0, 0, ContainerInput.QUICK_MOVE);
                    takeTicks = 0;
                }
            }
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int max = 0;
        if (menu instanceof CraftingMenu) max = (recipes.size() + 8) / 9 - 9;
        else if (menu instanceof MerchantMenu m) max = m.getOffers().size() - 6;
        else if (menu instanceof LoomMenu loom) max = loom.getSelectablePatterns().size() - 16;
        int step = menu instanceof LoomMenu ? 2 : 1;
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy) * step, max + step - 1));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (nameBox != null && nameBox.isFocused() && !event.isEscape()) {
            nameBox.keyPressed(event);
            return true;
        }
        if (PocketInv.toggle.matches(event)) {
            PocketInv.vanillaMode = true;
            onClose();
            return true;
        }
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        int key = Ui.swapKey(event);
        if (key >= 0 && menu.getCarried().isEmpty()) {
            double x = (minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()) - left) / scale;
            double y = (minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()) - top) / scale;
            for (Cell c : cells()) {
                if (in(x, y, c.x, c.y, 26, 26)) {
                    click(c.slot, key, ContainerInput.SWAP);
                    return true;
                }
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        minecraft.player.closeContainer();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
