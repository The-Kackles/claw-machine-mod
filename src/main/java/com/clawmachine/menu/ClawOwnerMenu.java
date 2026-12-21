package com.clawmachine.menu;

import com.clawmachine.ClawLayout;
import com.clawmachine.ModRegistry;
import com.clawmachine.block.ClawMachineBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Owner view: load prizes into the capsules (two pages of 27), set the price, take out earnings, tune the
 * grab chance and pick a color scheme.
 * Slots: 0-53 prizes, 54 price, 55-63 earnings, 64-99 player inventory.
 */
public class ClawOwnerMenu extends AbstractContainerMenu {
    public static final int PRICE_SLOT = ClawLayout.PRIZE_SLOTS;
    public static final int EARNINGS_START = PRICE_SLOT + 1;
    public static final int MACHINE_END = EARNINGS_START + ClawLayout.EARNINGS_SLOTS;

    public static final int BTN_MINUS_5 = 0, BTN_PLUS_5 = 1, BTN_MINUS_1 = 2, BTN_PLUS_1 = 3, BTN_INFINITE = 4, BTN_THEME_NEXT = 5,
            BTN_THEME_PREV = 6;
    private static final int COLUMNS = 9;

    @Nullable
    private final ClawMachineBlockEntity be;
    private final ContainerData data;

    // client
    public ClawOwnerMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, null, new SimpleContainer(ClawLayout.PRIZE_SLOTS), new SimpleContainer(1),
                new SimpleContainer(ClawLayout.EARNINGS_SLOTS), new SimpleContainerData(8));
        buf.readBlockPos();
    }

    // server
    public ClawOwnerMenu(int id, Inventory inv, ClawMachineBlockEntity be) {
        this(id, inv, be, be.prizes, be.price, be.earnings, be.data);
    }

    private ClawOwnerMenu(int id, Inventory inv, @Nullable ClawMachineBlockEntity be,
                          Container prizes, Container price, Container earnings, ContainerData data) {
        super(ModRegistry.OWNER_MENU.get(), id);
        this.be = be;
        this.data = data;

        // Menu slot i == capsule i. Both pages sit in the same spot; only the shown page is active.
        for (int i = 0; i < ClawLayout.PRIZE_SLOTS; i++) {
            int onPage = i % ClawLayout.PAGE_SIZE;
            int page = i / ClawLayout.PAGE_SIZE;
            int slot = i;
            addSlot(new Slot(prizes, i, 8 + (onPage % COLUMNS) * 18, 28 + (onPage / COLUMNS) * 18) {
                @Override
                public boolean isActive() {
                    if (slot >= capacity()) return false;
                    return ClawOwnerMenu.this.be != null || page == ClawOwnerMenu.this.page;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return slot < capacity();
                }
            });
        }

        addSlot(new Slot(price, 0, 8, 100));

        for (int i = 0; i < ClawLayout.EARNINGS_SLOTS; i++) {
            addSlot(new Slot(earnings, i, 8 + i * 18, 146) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }

        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, 178 + r * 18));
            }
        }
        for (int c = 0; c < 9; c++) {
            addSlot(new Slot(inv, c, 8 + c * 18, 236));
        }
        addDataSlots(data);
    }

    /** Shown page of prize slots. Client only; the server keeps every slot usable. */
    public int page;

    public int pages() {
        return Math.max(1, (capacity() + ClawLayout.PAGE_SIZE - 1) / ClawLayout.PAGE_SIZE);
    }

    /** Prize slots the machine uses: 54, or 27 for the mini machine. */
    public int capacity() {
        int c = data.get(7);
        return c > 0 ? c : ClawLayout.PRIZE_SLOTS;
    }

    public int getTheme() {
        return data.get(6);
    }

    public int getWinChance() {
        return data.get(0);
    }

    public int getPlays() {
        return data.get(1);
    }

    public int getWins() {
        return data.get(2);
    }

    public boolean isInfinite() {
        return data.get(3) != 0;
    }

    /** Only the admin machine offers the Infinite option. */
    public boolean isAdmin() {
        return data.get(5) != 0;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BTN_INFINITE) {
            if (!isAdmin()) return false;
            data.set(3, isInfinite() ? 0 : 1);
            return true;
        }
        if (id == BTN_THEME_NEXT || id == BTN_THEME_PREV) {
            data.set(6, getTheme() + (id == BTN_THEME_NEXT ? 1 : -1));
            return true;
        }
        int delta = switch (id) {
            case BTN_MINUS_5 -> -5;
            case BTN_PLUS_5 -> 5;
            case BTN_MINUS_1 -> -1;
            case BTN_PLUS_1 -> 1;
            default -> 0;
        };
        if (delta == 0) return false;
        data.set(0, data.get(0) + delta);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < MACHINE_END) {
            if (!moveItemStackTo(stack, MACHINE_END, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            // player inventory -> empty capsule slots (one stack per capsule)
            if (!moveItemStackTo(stack, 0, capacity(), false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return be == null || (!be.isRemoved() && player.distanceToSqr(be.local(1, 1, 1)) < 64 && be.isOwner(player));
    }
}
