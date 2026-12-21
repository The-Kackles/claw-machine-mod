package com.clawmachine.client;

import com.clawmachine.ClawLayout;
import com.clawmachine.ClawTheme;
import com.clawmachine.menu.ClawOwnerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class ClawOwnerScreen extends AbstractContainerScreen<ClawOwnerMenu> {
    private static final int PANEL = 0xFFF2F2EE;
    private static final int TEXT = 0x3A4A50;

    private Button infiniteButton, themeButton, prevPage, nextPage;

    public ClawOwnerScreen(ClawOwnerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 176;
        imageHeight = 260;
        inventoryLabelY = 167;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos + 30, y = topPos + 101;
        addRenderableWidget(button("-5", x, y, ClawOwnerMenu.BTN_MINUS_5));
        addRenderableWidget(button("-1", x + 17, y, ClawOwnerMenu.BTN_MINUS_1));
        addRenderableWidget(button("+1", x + 34, y, ClawOwnerMenu.BTN_PLUS_1));
        addRenderableWidget(button("+5", x + 51, y, ClawOwnerMenu.BTN_PLUS_5));
        themeButton = addRenderableWidget(Button.builder(themeLabel(), b -> click(hasShiftDown()
                        ? ClawOwnerMenu.BTN_THEME_PREV : ClawOwnerMenu.BTN_THEME_NEXT))
                .bounds(leftPos + 105, topPos + 100, 63, 16).build());
        infiniteButton = addRenderableWidget(Button.builder(infiniteLabel(), b -> click(ClawOwnerMenu.BTN_INFINITE))
                .bounds(leftPos + 105, topPos + 118, 63, 14).build());
        infiniteButton.visible = menu.isAdmin();
        prevPage = addRenderableWidget(Button.builder(Component.literal("◀"), b -> turnPage(-1))
                .bounds(leftPos + 130, topPos + 15, 12, 11).build());
        nextPage = addRenderableWidget(Button.builder(Component.literal("▶"), b -> turnPage(1))
                .bounds(leftPos + 156, topPos + 15, 12, 11).build());
    }

    private void turnPage(int d) {
        menu.page = Math.floorMod(menu.page + d, menu.pages());
    }

    private Component infiniteLabel() {
        return Component.translatable(menu.isInfinite() ? "gui.clawmachine.infinite_on" : "gui.clawmachine.infinite_off");
    }

    private Component themeLabel() {
        return Component.translatable(ClawTheme.get(menu.getTheme()).translationKey());
    }

    private Button button(String label, int x, int y, int id) {
        return Button.builder(Component.literal(label), b -> click(id)).bounds(x, y, 16, 14).build();
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        ClawTheme t = ClawTheme.get(menu.getTheme());
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF8A9AA0);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, PANEL);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 4, t.trim1());
        g.fill(x + 1, y + 4, x + imageWidth - 1, y + 5, t.trim2());
        if (menu.isAdmin()) g.fill(x + 1, y + 5, x + imageWidth - 1, y + 6, 0xFFF2BCCB);
        // Color preview chip next to the scheme button.
        g.fill(x + 98, y + 100, x + 103, y + 116, 0xFF7A8A90);
        g.fill(x + 99, y + 101, x + 102, y + 106, t.body());
        g.fill(x + 99, y + 106, x + 102, y + 111, t.trim1());
        g.fill(x + 99, y + 111, x + 102, y + 115, t.trim2());
        int prizeTint = (t.floorA() & 0x00FFFFFF) | 0xFF000000;
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) continue;
            int color = slot.index < ClawLayout.PRIZE_SLOTS ? prizeTint : 0xFFD6D9DC;
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, 0xFF7A8A90);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 17, y + slot.y + 17, 0xFFFFFFFF);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, color);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.capsules"), 8, 18, TEXT, false);
        if (menu.pages() > 1) {
            Component page = Component.literal((menu.page + 1) + "/" + menu.pages());
            g.drawString(font, page, 149 - font.width(page) / 2, 17, TEXT, false);
        }
        g.drawString(font, Component.translatable("gui.clawmachine.price"), 6, 89, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.win_chance", menu.getWinChance()), 34, 89, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.theme"), 105, 89, TEXT, false);
        Component stats = Component.translatable("gui.clawmachine.stats", menu.getPlays(), menu.getWins());
        g.drawString(font, stats, imageWidth - 8 - font.width(stats), 136, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.earnings"), 8, 136, TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        infiniteButton.visible = menu.isAdmin();
        prevPage.visible = nextPage.visible = menu.pages() > 1;
        infiniteButton.setMessage(infiniteLabel());
        themeButton.setMessage(themeLabel());
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (infiniteButton.visible && infiniteButton.isHovered()) {
            g.renderTooltip(font, Component.translatable("gui.clawmachine.infinite_tip"), mouseX, mouseY);
        } else if (themeButton.isHovered()) {
            g.renderTooltip(font, Component.translatable("gui.clawmachine.theme_tip"), mouseX, mouseY);
        }
    }
}
