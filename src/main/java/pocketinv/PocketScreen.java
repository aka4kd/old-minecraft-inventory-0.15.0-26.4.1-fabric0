package pocketinv;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class PocketScreen extends Screen {
    private static final int COLS = 15, ROWS = 8, CELL = 18;
    private static final int W = 330, H = 190, GRID_X = 30, GRID_Y = 14;

    // правые вкладки сверху вниз, как в 0.15: природа, предметы, декор, строительство
    private final List<List<ItemStack>> pages = new ArrayList<>();
    private final ItemStack[] icons = {
        new ItemStack(Items.WHEAT_SEEDS), new ItemStack(Items.IRON_SWORD),
        new ItemStack(Items.BOOKSHELF), new ItemStack(Items.BRICKS)
    };
    private static int page = 1;
    private int scroll;
    private double dragged;
    private float scale = 1, left, top;

    public PocketScreen() {
        super(Component.literal("Инвентарь 0.15"));
    }

    @Override
    protected void init() {
        var player = minecraft.player;
        CreativeModeTabs.tryRebuildTabContents(player.connection.enabledFeatures(),
                minecraft.options.operatorItemsTab().get(), player.level().registryAccess());
        pages.clear();
        for (int i = 0; i < 4; i++) pages.add(new ArrayList<>());
        for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
            var id = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
            int target = switch (id.getPath()) {
                case "natural_blocks", "food_and_drinks" -> 0;
                case "tools_and_utilities", "combat", "ingredients", "spawn_eggs" -> 1;
                case "functional_blocks", "redstone_blocks", "colored_blocks" -> 2;
                case "building_blocks" -> 3;
                case "search", "hotbar", "inventory", "op_blocks" -> -1;
                default -> 2; // вкладки других модов
            };
            if (target >= 0) pages.get(target).addAll(tab.getDisplayItems());
        }
        scale = Math.min(width / (float) W, height / (float) H);
        left = (width - W * scale) / 2;
        top = (height - H * scale) / 2;
        clamp();
    }

    private void clamp() {
        int max = Math.max(0, (pages.get(page).size() + COLS - 1) / COLS - ROWS);
        scroll = Math.max(0, Math.min(scroll, max));
    }

    private static boolean in(double x, double y, int rx, int ry, int w, int h) {
        return x >= rx && x < rx + w && y >= ry && y < ry + h;
    }

    private static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int border, int fill) {
        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        double sx = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
        double sy = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
        double mx = (sx - left) / scale, my = (sy - top) / scale;
        ItemStack hovered = ItemStack.EMPTY;

        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale, scale);

        box(g, 26, 8, 278, 154, 0xFFC6C6C6, 0xFF4A4A4A);

        List<ItemStack> items = pages.get(page);
        for (int i = 0; i < COLS * ROWS; i++) {
            int x = GRID_X + (i % COLS) * CELL, y = GRID_Y + (i / COLS) * CELL;
            box(g, x, y, CELL, CELL, 0xFF8B8B8B, 0xFF424242);
            int index = scroll * COLS + i;
            if (index >= items.size()) continue;
            g.item(items.get(index), x + 1, y + 1);
            if (in(mx, my, x, y, CELL, CELL)) {
                hovered = items.get(index);
                g.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0x40FFFFFF);
            }
        }

        // полоса прокрутки
        int total = Math.max(ROWS, (items.size() + COLS - 1) / COLS);
        int track = ROWS * CELL;
        g.fill(301, GRID_Y + scroll * track / total, 303, GRID_Y + (scroll + ROWS) * track / total, 0xFFE0E0E0);

        for (int i = 0; i < 4; i++) {
            int y = 70 + i * 23, x = i == page ? 302 : 304;
            box(g, x, y, 26, 22, 0xFF555555, i == page ? 0xFFC6C6C6 : 0xFF8E8E8E);
            g.item(icons[i], x + 5, y + 3);
        }

        box(g, 2, 139, 26, 22, 0xFF555555, 0xFF8E8E8E);
        g.item(new ItemStack(Items.CHEST), 7, 142);

        var inv = minecraft.player.getInventory();
        for (int i = 0; i < 9; i++) {
            int x = 84 + i * 18;
            box(g, x, 166, 18, 18, i == inv.getSelectedSlot() ? 0xFFFFFFFF : 0xFF8B8B8B, 0xFF424242);
            g.item(inv.getItem(i), x + 1, 167);
        }
        g.pose().popMatrix();

        if (!hovered.isEmpty()) g.setTooltipForNextFrame(font, hovered, (int) sx, (int) sy);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = (event.x() - left) / scale, y = (event.y() - top) / scale;
        var player = minecraft.player;
        var inv = player.getInventory();
        dragged = 0;

        for (int i = 0; i < 4; i++) {
            if (in(x, y, 302, 70 + i * 23, 28, 22)) {
                page = i;
                scroll = 0;
                return true;
            }
        }
        if (in(x, y, 2, 139, 26, 22)) {
            var vanilla = new CreativeModeInventoryScreen(player,
                    player.connection.enabledFeatures(), minecraft.options.operatorItemsTab().get());
            PocketInv.allowed = vanilla;
            minecraft.gui.setScreen(vanilla);
            return true;
        }
        for (int i = 0; i < 9; i++) {
            if (in(x, y, 84 + i * 18, 166, 18, 18)) {
                inv.setSelectedSlot(i);
                return true;
            }
        }
        if (in(x, y, GRID_X, GRID_Y, COLS * CELL, ROWS * CELL)) {
            int index = (scroll + (int) (y - GRID_Y) / CELL) * COLS + (int) (x - GRID_X) / CELL;
            if (index < pages.get(page).size()) {
                // в первую пустую ячейку хотбара, иначе в выбранную
                int slot = inv.getSelectedSlot();
                for (int i = 0; i < 9; i++) {
                    if (inv.getItem(i).isEmpty()) { slot = i; break; }
                }
                ItemStack stack = pages.get(page).get(index).copy();
                inv.setItem(slot, stack);
                inv.setSelectedSlot(slot);
                minecraft.gameMode.handleCreativeModeItemAdd(stack, 36 + slot);
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        dragged += dy;
        int steps = (int) dragged;
        dragged -= steps;
        scroll -= steps;
        clamp();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
