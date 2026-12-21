package com.clawmachine.client;

import com.clawmachine.menu.ClawPlayMenu;
import com.clawmachine.network.ClawInputPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * The "controls" overlay while playing. It draws no background so the player keeps watching the
 * machine in the world; it only reads the joystick keys and shows a small panel.
 *
 * <p>It is a plain screen rather than an inventory screen, so item-list mods such as JEI, REI and EMI
 * don't open their overlays over the game.
 */
public class ClawPlayScreen extends Screen implements MenuAccess<ClawPlayMenu> {
    private final ClawPlayMenu menu;
    private boolean left, right, forward, back;
    private int sentX, sentZ;

    public ClawPlayScreen(ClawPlayMenu menu, Inventory inv, Component title) {
        super(title);
        this.menu = menu;
    }

    @Override
    public ClawPlayMenu getMenu() {
        return menu;
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft != null && minecraft.player != null && (!minecraft.player.isAlive() || minecraft.player.isRemoved())) {
            minecraft.player.closeContainer();
        }
    }

    /** Closing the screen ends the turn on the server, like closing any container. */
    @Override
    public void onClose() {
        if (minecraft != null && minecraft.player != null) minecraft.player.closeContainer();
        super.onClose();
    }

    @Override
    public void removed() {
        if (minecraft != null && minecraft.player != null) menu.removed(minecraft.player);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (setKey(key, true)) return true;
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER) {
            send(true);
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (setKey(key, false)) return true;
        return super.keyReleased(key, scan, mods);
    }

    private boolean setKey(int key, boolean down) {
        switch (key) {
            case GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT -> left = down;
            case GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT -> right = down;
            case GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP -> forward = down;
            case GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN -> back = down;
            default -> {
                return false;
            }
        }
        send(false);
        return true;
    }

    private void send(boolean drop) {
        int dx = (right ? 1 : 0) - (left ? 1 : 0);
        int dz = (forward ? 1 : 0) - (back ? 1 : 0);
        if (drop || dx != sentX || dz != sentZ) {
            sentX = dx;
            sentZ = dz;
            PacketDistributor.sendToServer(new ClawInputPayload(menu.containerId, dx, dz, drop));
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Keep the world visible.
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int w = 240, h = 46;
        int x = (width - w) / 2, y = height - h - 52;
        g.fill(x, y, x + w, y + h, 0xB0203038);
        g.fill(x, y, x + w, y + 2, 0xFF9CCFB8);

        Component cost;
        ItemStack price = menu.getPrice();
        int textX = x + 8;
        if (menu.isFreePlay()) {
            cost = Component.translatable("gui.clawmachine.owner_free");
        } else if (price.isEmpty()) {
            cost = Component.translatable("gui.clawmachine.free");
        } else {
            cost = Component.translatable("gui.clawmachine.cost");
        }
        g.drawString(font, cost, textX, y + 8, 0xFFFFFF, false);
        if (!menu.isFreePlay() && !price.isEmpty()) {
            int ix = textX + font.width(cost) + 2;
            g.renderItem(price, ix, y + 4);
            g.renderItemDecorations(font, price, ix, y + 4);
        }

        int secs = menu.getSecondsLeft();
        Component time = secs >= 0
                ? Component.translatable("gui.clawmachine.time", secs)
                : Component.translatable("gui.clawmachine.dropping");
        g.drawString(font, time, x + w - 8 - font.width(time), y + 8, secs >= 0 && secs <= 5 ? 0xFFB0A0 : 0xFFFFFF, false);
        g.drawString(font, Component.translatable("gui.clawmachine.help"), textX, y + 30, 0xB8D8E8, false);
    }
}
