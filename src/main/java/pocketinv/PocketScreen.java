package pocketinv;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

public class PocketScreen extends Screen {
    private static final int W = 480, H = 270;
    private static final int COLS = 15, ROWS = 8, CELL = 26;
    private static final int RECIPE_COLS = 7;
    private static final Identifier DIRT = Identifier.withDefaultNamespace("textures/block/dirt.png");
    private enum View { ITEMS, ARMOR, CRAFT, CHEST }

    /** Ячейка настоящего инвентаря на экране. */
    private record Cell(int slot, int x, int y, int size) {}

    private final List<List<ItemStack>> pages = new ArrayList<>();
    private static int page = 1;
    private View view;
    private int scroll;
    private double wheel;
    private float scale = 1, left, top;
    private boolean creative;
    /** Предмет "на курсоре" в креативе. */
    private ItemStack held = ItemStack.EMPTY;

    /** Рецепт из книги рецептов, который помещается в сетку 2x2. */
    private record Recipe(RecipeDisplayEntry entry, ItemStack result, boolean craftable) {}
    private List<Recipe> recipes = new ArrayList<>();
    private Recipe chosen;
    private int takeTicks;
    private int pressed;

    public PocketScreen() {
        super(Component.literal("Инвентарь 0.15"));
    }

    @Override
    protected void init() {
        var player = minecraft.player;
        creative = player.hasInfiniteMaterials();
        if (view == null) view = creative ? View.ITEMS : View.CHEST;
        pages.clear();
        for (int i = 0; i < 4; i++) pages.add(new ArrayList<>());
        if (creative) {
            CreativeModeTabs.tryRebuildTabContents(player.connection.enabledFeatures(),
                    minecraft.options.operatorItemsTab().get(), player.level().registryAccess());
            for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
                int target = switch (BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab).getPath()) {
                    case "natural_blocks", "food_and_drinks" -> 0;
                    case "tools_and_utilities", "combat", "ingredients", "spawn_eggs" -> 1;
                    case "building_blocks" -> 3;
                    case "search", "hotbar", "inventory", "op_blocks" -> -1;
                    default -> 2;
                };
                if (target >= 0) pages.get(target).addAll(tab.getDisplayItems());
            }
        }
        scale = Math.min(width / (float) W, height / (float) H);
        left = (width - W * scale) / 2;
        top = (height - H * scale) / 2;
    }

    private List<Cell> cells() {
        List<Cell> list = new ArrayList<>();
        for (int i = 0; i < 9; i++) list.add(new Cell(36 + i, 151 + i * 20, 249, 20));
        if (view == View.CHEST) {
            int cols = creative ? 15 : 16;
            int x0 = creative ? 44 : 47;
            for (int i = 0; i < 27; i++) list.add(new Cell(9 + i, x0 + i % cols * 26, 10 + i / cols * 26, 26));
        } else if (view == View.ARMOR) {
            for (int i = 0; i < 4; i++) list.add(new Cell(5 + i, 227, 76 + i * 24, 20));
        }
        return list;
    }

    /** Броня из инвентаря для левого списка на вкладке экипировки. */
    private List<Integer> armorSlots() {
        List<Integer> list = new ArrayList<>();
        for (int i = 9; i < 45; i++) {
            if (armorTarget(minecraft.player.inventoryMenu.getSlot(i).getItem()) >= 0) list.add(i);
        }
        return list;
    }

    private static int armorTarget(ItemStack stack) {
        var equip = stack.get(DataComponents.EQUIPPABLE);
        if (equip == null) return -1;
        EquipmentSlot slot = equip.slot();
        return switch (slot) {
            case HEAD -> 5;
            case CHEST -> 6;
            case LEGS -> 7;
            case FEET -> 8;
            default -> -1;
        };
    }

    private ContextMap context() {
        return SlotDisplayContext.fromLevel(minecraft.level);
    }

    private void refreshRecipes() {
        var contents = new StackedItemContents();
        minecraft.player.getInventory().fillStackedContents(contents);
        List<Recipe> found = new ArrayList<>();
        for (RecipeCollection collection : minecraft.player.getRecipeBook().getCollections()) {
            for (RecipeDisplayEntry entry : collection.getRecipes()) {
                boolean fits = switch (entry.display()) {
                    case ShapedCraftingRecipeDisplay d -> d.width() <= 2 && d.height() <= 2;
                    case ShapelessCraftingRecipeDisplay d -> d.ingredients().size() <= 4;
                    default -> false;
                };
                if (!fits) continue;
                var results = entry.resultItems(context());
                if (!results.isEmpty()) found.add(new Recipe(entry, results.get(0), entry.canCraft(contents)));
            }
        }
        found.sort((p, q) -> Boolean.compare(q.craftable, p.craftable));
        recipes = found;
        if (chosen != null) {
            var id = chosen.entry.id();
            chosen = found.stream().filter(r -> r.entry.id().equals(id)).findFirst().orElse(null);
        }
    }

    @Override
    public void tick() {
        if (view == View.CRAFT) refreshRecipes();
        if (pressed > 0) pressed--;
        if (takeTicks > 0) {
            takeTicks--;
            if (!minecraft.player.inventoryMenu.getSlot(0).getItem().isEmpty()) {
                click(0, 0, ContainerInput.QUICK_MOVE);
                takeTicks = 0;
            }
        }
    }

    private static boolean in(double x, double y, int rx, int ry, int w, int h) {
        return x >= rx && x < rx + w && y >= ry && y < ry + h;
    }

    private static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int border, int fill) {
        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    /** Объёмная рамка как в 0.15: светлый край сверху слева, тёмный снизу справа. */
    private static void bevel(GuiGraphicsExtractor g, int x, int y, int w, int h, int topLeft, int bottomRight, int fill) {
        g.fill(x, y, x + w, y + h, bottomRight);
        g.fill(x, y, x + w - 1, y + h - 1, topLeft);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private static void slot(GuiGraphicsExtractor g, int x, int y, int size) {
        bevel(g, x, y, size, size, 0xFF1F1D1D, 0xFF6E6667, 0xFF484344);
    }

    private void tab(GuiGraphicsExtractor g, int x, int y, boolean active, ItemStack icon) {
        bevel(g, x, y, 28, 28, 0xFFBDAEA9, 0xFF4F474A, active ? 0xFF948681 : 0xFF857873);
        g.item(icon, x + 6, y + 6);
    }

    private void hover(GuiGraphicsExtractor g, int x, int y, int size) {
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x40FFFFFF);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        for (int x = 0; x < width; x += 32) {
            for (int y = 0; y < height; y += 32) {
                g.blit(GuiPipeline.TEXTURED, DIRT, x, y, 0, 0, 32, 32, 32, 32);
            }
        }
        g.fill(0, 0, width, height, 0x99000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        double mx = (g.mouseX() - left) / scale, my = (g.mouseY() - top) / scale;
        var menu = minecraft.player.inventoryMenu;
        ItemStack hovered = ItemStack.EMPTY;

        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);

        int right = creative ? 446 : 477;
        bevel(g, 33, 3, right - 33, 244, 0xFFBDAEA9, 0xFF4F474A, 0xFF948681);

        if (view == View.ITEMS || view == View.CHEST) {
            g.fill(37, 6, right - 4, 243, 0xFF333333);
        }

        if (view == View.ITEMS) {
            List<ItemStack> items = pages.get(page);
            for (int i = 0; i < COLS * ROWS; i++) {
                int x = 44 + i % COLS * CELL, y = 10 + i / COLS * CELL;
                int index = scroll * COLS + i;
                if (index >= items.size()) continue;
                slot(g, x, y, CELL);
                g.item(items.get(index), x + 5, y + 5);
                if (in(mx, my, x, y, CELL, CELL)) {
                    hovered = items.get(index);
                    hover(g, x, y, CELL);
                }
            }
            int total = Math.max(ROWS, (items.size() + COLS - 1) / COLS);
            int track = ROWS * CELL;
            g.fill(437, 10 + scroll * track / total, 439, 10 + (scroll + ROWS) * track / total, 0xFFE0E0E0);
        } else if (view == View.ARMOR) {
            bevel(g, 37, 6, 187, 237, 0xFF2E2A2B, 0xFFBDAEA9, 0xFF726467);
            bevel(g, 249, 6, right - 253, 237, 0xFF2E2A2B, 0xFFBDAEA9, 0xFF726467);
            // фигурка игрока: в координатах экрана, за курсором следит сама игра
            g.pose().popMatrix();
            EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g,
                    (int) (left + 300 * scale), (int) (top + 100 * scale),
                    (int) (left + 390 * scale), (int) (top + 230 * scale),
                    50 * scale, 0.0625F, minecraft.player);
            g.pose().pushMatrix();
            g.pose().translate(left, top);
            g.pose().scale(scale, scale);

            var owned = armorSlots();
            for (int i = 0; i < owned.size() && i < 63; i++) {
                int x = 39 + i % 7 * 26, y = 8 + i / 7 * 26;
                ItemStack stack = menu.getSlot(owned.get(i)).getItem();
                slot(g, x, y, 26);
                g.item(stack, x + 5, y + 5);
                if (in(mx, my, x, y, 26, 26)) {
                    hovered = stack;
                    hover(g, x, y, 26);
                }
            }
        } else if (view == View.CRAFT) {
            g.fill(37, 6, 246, 243, 0xFF333333);
            for (int i = 0; i < recipes.size() - scroll * RECIPE_COLS && i < RECIPE_COLS * ROWS; i++) {
                Recipe r = recipes.get(scroll * RECIPE_COLS + i);
                int x = 44 + i % RECIPE_COLS * 26, y = 10 + i / RECIPE_COLS * 26;
                slot(g, x, y, 26);
                g.item(r.result, x + 5, y + 5);
                if (!r.craftable) {
                    g.fill(x + 1, y + 1, x + 25, y + 25, 0x99222222);
                    g.text(font, "0", x + 17, y + 15, 0xFFAAAAAA);
                }
                if (in(mx, my, x, y, 26, 26)) {
                    hovered = r.result;
                    hover(g, x, y, 26);
                }
            }
            if (chosen != null) {
                int cols = 2;
                List<SlotDisplay> parts = switch (chosen.entry.display()) {
                    case ShapedCraftingRecipeDisplay d -> {
                        cols = d.width();
                        yield d.ingredients();
                    }
                    case ShapelessCraftingRecipeDisplay d -> d.ingredients();
                    default -> List.of();
                };
                for (int i = 0; i < 4; i++) slot(g, 325 + i % 2 * 20, 20 + i / 2 * 20, 20);
                for (int i = 0; i < parts.size(); i++) {
                    g.item(parts.get(i).resolveForFirstStack(context()), 327 + i % cols * 20, 22 + i / cols * 20);
                }
                g.centeredText(font, chosen.result.getHoverName(), 345, 76, 0xFFFFFFFF);
                Ui.button(g, 312, 97, 66, 26, pressed > 0, chosen.craftable);
                int shift = pressed > 0 ? 1 : 0;
                g.text(font, chosen.result.getCount() + " x", 322 + shift, 106 + shift, 0xFFFFFFFF);
                g.item(chosen.result, 351 + shift, 102 + shift);
            }
        }

        var inv = minecraft.player.getInventory();
        for (Cell c : cells()) {
            slot(g, c.x, c.y, c.size);
            if (c.slot == 36 + inv.getSelectedSlot()) g.outline(c.x, c.y, c.size, c.size, 0xFFFFFFFF);
            ItemStack stack = menu.getSlot(c.slot).getItem();
            int off = (c.size - 16) / 2;
            g.item(stack, c.x + off, c.y + off);
            g.itemDecorations(font, stack, c.x + off, c.y + off);
            if (in(mx, my, c.x, c.y, c.size, c.size)) {
                hovered = stack;
                hover(g, c.x, c.y, c.size);
            }
        }

        // левые вкладки: крестик, броня, верстак, сундук
        bevel(g, 6, 3, 28, 28, 0xFFBDAEA9, 0xFF4F474A, 0xFF948681);
        bevel(g, 11, 8, 18, 18, 0xFFBDAEA9, 0xFF2E2A2B, 0xFF857873);
        g.centeredText(font, "✕", 20, 13, 0xFFFFFFFF);
        tab(g, 6, 152, view == View.ARMOR, new ItemStack(Items.IRON_CHESTPLATE));
        tab(g, 6, 184, view == View.CRAFT, new ItemStack(Items.CRAFTING_TABLE));
        tab(g, 6, 216, view == View.CHEST, new ItemStack(Items.CHEST));

        if (creative) {
            var icons = List.of(Items.WHEAT_SEEDS, Items.IRON_SWORD, Items.BOOKSHELF, Items.BRICKS);
            for (int i = 0; i < 4; i++) {
                tab(g, 445, 120 + i * 32, view == View.ITEMS && i == page, new ItemStack(icons.get(i)));
            }
        }

        Ui.describe(g, font, hovered, 240, 244);

        ItemStack cursor = creative ? held : menu.getCarried();
        if (!cursor.isEmpty()) {
            g.nextStratum();
            g.item(cursor, (int) mx - 8, (int) my - 8);
            g.itemDecorations(font, cursor, (int) mx - 8, (int) my - 8);
        }
        g.pose().popMatrix();
    }

    private void setSlot(int slot, ItemStack stack) {
        minecraft.player.inventoryMenu.getSlot(slot).setByPlayer(stack);
        minecraft.gameMode.handleCreativeModeItemAdd(stack, slot);
    }

    /** Обычная механика: взять, положить, поменять местами; ПКМ кладёт по одному. */
    private void creativeClick(int slot, int button) {
        var target = minecraft.player.inventoryMenu.getSlot(slot);
        if (!held.isEmpty() && !target.mayPlace(held)) return;
        ItemStack there = target.getItem().copy();

        if (held.isEmpty()) {
            if (there.isEmpty()) return;
            held = there.split(button == 1 ? (there.getCount() + 1) / 2 : there.getCount());
            setSlot(slot, there);
        } else if (there.isEmpty() || ItemStack.isSameItemSameComponents(held, there)) {
            int room = Math.min(held.getMaxStackSize(), target.getMaxStackSize(held)) - there.getCount();
            int move = Math.min(room, button == 1 ? 1 : held.getCount());
            if (move <= 0) return;
            int count = there.getCount() + move;
            setSlot(slot, held.copyWithCount(count));
            held.shrink(move);
        } else if (held.getCount() <= target.getMaxStackSize(held)) {
            setSlot(slot, held);
            held = there;
        }
    }

    private void click(int slot, int button, ContainerInput type) {
        minecraft.gameMode.handleContainerInput(minecraft.player.inventoryMenu.containerId,
                slot, button, type, minecraft.player);
    }

    private ItemStack menuCarried() {
        return minecraft.player.inventoryMenu.getCarried();
    }

    /** Надеть предмет из списка, меняя его местами с уже надетым. */
    private void equip(int from) {
        var menu = minecraft.player.inventoryMenu;
        int to = armorTarget(menu.getSlot(from).getItem());
        if (creative) {
            ItemStack item = menu.getSlot(from).getItem().copy();
            ItemStack old = menu.getSlot(to).getItem().copy();
            setSlot(to, item);
            setSlot(from, old);
        } else if (menuCarried().isEmpty()) {
            click(from, 0, ContainerInput.PICKUP);
            click(to, 0, ContainerInput.PICKUP);
            click(from, 0, ContainerInput.PICKUP);
        }
    }

    private void unequip(int from) {
        if (!creative) {
            click(from, 0, ContainerInput.QUICK_MOVE);
            return;
        }
        var menu = minecraft.player.inventoryMenu;
        ItemStack item = menu.getSlot(from).getItem().copy();
        if (item.isEmpty()) return;
        for (int i = 9; i < 45; i++) {
            if (menu.getSlot(i).getItem().isEmpty()) {
                setSlot(i, item);
                setSlot(from, ItemStack.EMPTY);
                return;
            }
        }
    }

    private void show(View next) {
        Ui.sound();
        view = next;
        scroll = 0;
        if (next == View.CRAFT) refreshRecipes();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = (event.x() - left) / scale, y = (event.y() - top) / scale;
        int button = event.button() == 3 ? 1 : 0; // в 26.4 правая кнопка = 3

        if (in(x, y, 6, 3, 28, 28)) { onClose(); return true; }
        if (in(x, y, 6, 152, 28, 28)) { show(View.ARMOR); return true; }
        if (in(x, y, 6, 184, 28, 28)) { show(View.CRAFT); return true; }
        if (in(x, y, 6, 216, 28, 28)) { show(View.CHEST); return true; }
        if (creative) {
            for (int i = 0; i < 4; i++) {
                if (in(x, y, 445, 120 + i * 32, 28, 28)) {
                    page = i;
                    show(View.ITEMS);
                    return true;
                }
            }
        }

        if (view == View.ARMOR) {
            var owned = armorSlots();
            for (int i = 0; i < owned.size() && i < 63; i++) {
                if (in(x, y, 39 + i % 7 * 26, 8 + i / 7 * 26, 26, 26)) {
                    equip(owned.get(i));
                    return true;
                }
            }
            for (int i = 0; i < 4; i++) {
                if (held.isEmpty() && menuCarried().isEmpty() && in(x, y, 227, 76 + i * 24, 20, 20)) {
                    unequip(5 + i);
                    return true;
                }
            }
        }
        if (view == View.CRAFT) {
            for (int i = 0; i < recipes.size() - scroll * RECIPE_COLS && i < RECIPE_COLS * ROWS; i++) {
                if (in(x, y, 44 + i % RECIPE_COLS * 26, 10 + i / RECIPE_COLS * 26, 26, 26)) {
                    chosen = recipes.get(scroll * RECIPE_COLS + i);
                    return true;
                }
            }
            if (chosen != null && chosen.craftable && in(x, y, 312, 97, 66, 26)) {
                minecraft.gameMode.handlePlaceRecipe(minecraft.player.inventoryMenu.containerId,
                        chosen.entry.id(), event.hasShiftDown());
                takeTicks = 40;
                pressed = 4;
                Ui.sound();
                return true;
            }
        }

        for (Cell c : cells()) {
            if (!in(x, y, c.x, c.y, c.size, c.size)) continue;
            if (creative) creativeClick(c.slot, button);
            else click(c.slot, button, event.hasShiftDown() ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP);
            return true;
        }

        if (view == View.ITEMS && in(x, y, 44, 10, COLS * CELL, ROWS * CELL)) {
            int index = (scroll + (int) (y - 10) / CELL) * COLS + (int) (x - 44) / CELL;
            if (!held.isEmpty()) {
                held = ItemStack.EMPTY; // вернуть в каталог
            } else if (index < pages.get(page).size()) {
                ItemStack stack = pages.get(page).get(index);
                held = stack.copyWithCount(event.hasShiftDown() ? stack.getMaxStackSize() : 1);
            }
            return true;
        }

        if (!in(x, y, 33, 3, (creative ? 446 : 477) - 33, 244)) { // клик мимо окна выбрасывает предмет
            if (!creative) click(-999, button, ContainerInput.PICKUP);
            else if (!held.isEmpty()) {
                minecraft.gameMode.handleCreativeModeItemDrop(held);
                held = ItemStack.EMPTY;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        wheel += dy;
        int steps = (int) wheel;
        wheel -= steps;
        int cols = view == View.CRAFT ? RECIPE_COLS : COLS;
        int size = view == View.CRAFT ? recipes.size() : view == View.ITEMS ? pages.get(page).size() : 0;
        int max = Math.max(0, (size + cols - 1) / cols - ROWS);
        scroll = Math.max(0, Math.min(scroll - steps, max));
        return true;
    }

    /** Переложить предмет под курсором в ячейку хотбара (0..8) или в левую руку (40). */
    private boolean swapHovered(int key) {
        double x = (minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()) - left) / scale;
        double y = (minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()) - top) / scale;
        var menu = minecraft.player.inventoryMenu;
        int target = key == 40 ? 45 : 36 + key;
        int from = -1;
        for (Cell c : cells()) {
            if (in(x, y, c.x, c.y, c.size, c.size)) from = c.slot;
        }
        if (view == View.ARMOR) {
            var owned = armorSlots();
            for (int i = 0; i < owned.size() && i < 63; i++) {
                if (in(x, y, 39 + i % 7 * 26, 8 + i / 7 * 26, 26, 26)) from = owned.get(i);
            }
        }
        if (from >= 0) {
            if (!creative) {
                if (from != target) click(from, key, ContainerInput.SWAP);
            } else if (from != target) {
                ItemStack a = menu.getSlot(from).getItem().copy();
                ItemStack b = menu.getSlot(target).getItem().copy();
                if (!menu.getSlot(from).mayPlace(b) && !b.isEmpty()) return true;
                setSlot(target, a);
                setSlot(from, b);
            }
            return true;
        }
        if (view == View.ITEMS && in(x, y, 44, 10, COLS * CELL, ROWS * CELL)) {
            int index = (scroll + (int) (y - 10) / CELL) * COLS + (int) (x - 44) / CELL;
            if (index < pages.get(page).size()) {
                ItemStack stack = pages.get(page).get(index);
                setSlot(target, stack.copyWithCount(stack.getMaxStackSize()));
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        var player = minecraft.player;
        if (PocketInv.toggle.matches(event)) {
            PocketInv.vanillaMode = true;
            minecraft.gui.setScreen(creative
                    ? new CreativeModeInventoryScreen(player, player.connection.enabledFeatures(),
                            minecraft.options.operatorItemsTab().get())
                    : new InventoryScreen(player));
            return true;
        }
        int key = Ui.swapKey(event);
        if (key >= 0 && swapHovered(key)) return true;
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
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
