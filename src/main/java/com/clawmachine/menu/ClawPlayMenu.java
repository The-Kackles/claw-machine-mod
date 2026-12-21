package com.clawmachine.menu;

import com.clawmachine.ModRegistry;
import com.clawmachine.block.ClawMachineBlockEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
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
 * Open while a player is at the controls. It carries no prize information: only the price (so the
 * HUD can show it), the grab chance and the time left. Closing it ends the player's turn.
 */
public class ClawPlayMenu extends AbstractContainerMenu {
    @Nullable
    private final ClawMachineBlockEntity be;
    private final ContainerData data;
    private final boolean freePlay;

    public ClawPlayMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, null, new SimpleContainer(1), new SimpleContainerData(6), readFree(buf));
    }

    public ClawPlayMenu(int id, Inventory inv, ClawMachineBlockEntity be) {
        this(id, be, be.price, be.data, be.isOwner(inv.player));
    }

    private static boolean readFree(RegistryFriendlyByteBuf buf) {
        buf.readBlockPos();
        return buf.readBoolean();
    }

    private ClawPlayMenu(int id, @Nullable ClawMachineBlockEntity be, Container price, ContainerData data, boolean freePlay) {
        super(ModRegistry.PLAY_MENU.get(), id);
        this.be = be;
        this.data = data;
        this.freePlay = freePlay;
        addSlot(new Slot(price, 0, -10000, -10000) {
            @Override
            public boolean isActive() { return false; }

            @Override
            public boolean mayPickup(Player player) { return false; }

            @Override
            public boolean mayPlace(ItemStack stack) { return false; }
        });
        addDataSlots(data);
    }

    public ItemStack getPrice() { return slots.get(0).getItem(); }

    public int getWinChance() { return data.get(0); }

    /** Seconds left to drop the claw, or -1 while a drop is in progress. */
    public int getSecondsLeft() { return data.get(4); }

    public boolean isFreePlay() { return freePlay; }

    public void handleInput(ServerPlayer player, int dx, int dz, boolean drop) {
        if (be != null && !be.isRemoved()) be.handleInput(player, dx, dz, drop);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (be != null && !player.level().isClientSide) be.endSession(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return be == null || (!be.isRemoved() && player.distanceToSqr(be.local(1, 1, 1)) < 100);
    }
}
