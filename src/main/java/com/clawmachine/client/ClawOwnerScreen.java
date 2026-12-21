package com.clawmachine.client;

import com.clawmachine.ClawLayout;
import com.clawmachine.menu.ClawOwnerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class ClawOwnerScreen extends AbstractContainerScreen<ClawOwnerMenu> {
    private static final int PANEL = 0xFFF2F2EE;
    private static final int MINT = 0xFF9CCFB8;
    private static final int SKY = 0xFF94BCD9;
    private static final int TEXT = 0x3A4A50;

    private Button infiniteButton;

    public ClawOwnerScreen(ClawOwnerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 176;
        imageHeight = 248;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos + 30, y = topPos + 101;
        addRenderableWidget(button("-5", x, y, ClawOwnerMenu.BTN_MINUS_5));
        addRenderableWidget(button("-1", x + 17, y, ClawOwnerMenu.BTN_MINUS_1));
        addRenderableWidget(button("+1", x + 34, y, ClawOwnerMenu.BTN_PLUS_1));
        addRenderableWidget(button("+5", x + 51, y, ClawOwnerMenu.BTN_PLUS_5));
        infiniteButton = addRenderableWidget(Button.builder(infiniteLabel(), b -> click(ClawOwnerMenu.BTN_INFINITE))
                .bounds(leftPos + 102, topPos + 100, 66, 16).build());
        infiniteButton.visible = menu.isAdmin();
    }

    private Component infiniteLabel() {
        return Component.translatable(menu.isInfinite() ? "gui.clawmachine.infinite_on" : "gui.clawmachine.infinite_off");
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
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF8A9AA0);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, PANEL);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 4, MINT);
        g.fill(x + 1, y + 4, x + imageWidth - 1, y + 5, SKY);
        if (menu.isAdmin()) g.fill(x + 1, y + 5, x + imageWidth - 1, y + 6, 0xFFF2BCCB);
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) continue;
            int color = slot.index < ClawLayout.PRIZE_SLOTS ? 0xFFCFE6DC : 0xFFD6D9DC;
            g.fill(x + slot.x - 1, y + slot.y - 1, x + slot.x + 17, y + slot.y + 17, 0xFF7A8A90);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 17, y + slot.y + 17, 0xFFFFFFFF);
            g.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, color);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.capsules"), 8, 18, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.price"), 6, 89, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.win_chance", menu.getWinChance()), 34, 89, TEXT, false);
        Component stats = Component.translatable("gui.clawmachine.stats", menu.getPlays(), menu.getWins());
        g.drawString(font, stats, imageWidth - 8 - font.width(stats), 123, TEXT, false);
        g.drawString(font, Component.translatable("gui.clawmachine.earnings"), 8, 123, TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        infiniteButton.visible = menu.isAdmin();
        infiniteButton.setMessage(infiniteLabel());
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (infiniteButton.visible && infiniteButton.isHovered()) {
            g.renderTooltip(font, Component.translatable("gui.clawmachine.infinite_tip"), mouseX, mouseY);
        }
    }
}
