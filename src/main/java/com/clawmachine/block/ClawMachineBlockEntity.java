package com.clawmachine.block;

import com.clawmachine.ClawConfig;
import com.clawmachine.ClawLayout;
import com.clawmachine.ModRegistry;
import com.clawmachine.menu.ClawOwnerMenu;
import com.clawmachine.menu.ClawPlayMenu;
import com.clawmachine.network.ClawStatePayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public class ClawMachineBlockEntity extends BlockEntity {
    public enum Phase { IDLE, MOVING, DESCEND, GRAB, ASCEND, RETURN, RELEASE }

    /** Seconds a player has to line up each drop. */
    public static final int PLAY_SECONDS = 30;
    private static final float MOVE_SPEED = 0.05f;
    private static final float DROP_SPEED = 0.035f;
    private static final float LIFT_SPEED = 0.03f;

    /** Each slot is one capsule in the machine. Never sent to other players' clients. */
    public final SimpleContainer prizes = new SimpleContainer(ClawLayout.PRIZE_SLOTS);
    /** Template stack: item + count a player must pay per play. Empty means free play. */
    public final SimpleContainer price = new SimpleContainer(1);
    /** Payments collected from players, for the owner to take out. */
    public final SimpleContainer earnings = new SimpleContainer(ClawLayout.EARNINGS_SLOTS);

    private UUID owner;
    private String ownerName = "";
    private int winChance = -1;
    private boolean infinite;
    private int totalPlays;
    private int totalWins;

    // ---- claw state: authoritative on the server, mirrored on clients ----
    private Phase phase = Phase.IDLE;
    private float clawX = ClawLayout.HOME_X, clawY = ClawLayout.CLAW_TOP_Y, clawZ = ClawLayout.HOME_Z, grip;
    private int carried = -1;
    private int capsuleMask;

    // client-only interpolation
    public float prevX = clawX, prevY = clawY, prevZ = clawZ, prevGrip;
    private boolean stateReceived;

    // server-only session state
    @Nullable
    private UUID player;
    private int inputX, inputZ;
    private int timer;
    private int phaseTicks;
    private float targetY;
    private int touched = -1;
    private boolean won;
    private boolean dirty;

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> getWinChance();
                case 1 -> totalPlays;
                case 2 -> totalWins;
                case 3 -> infinite ? 1 : 0;
                case 4 -> phase == Phase.MOVING ? (timer + 19) / 20 : -1;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            if (index == 0) setWinChance(value);
            if (index == 3) setInfinite(value != 0);
        }

        @Override
        public int getCount() {
            return 5;
        }
    };

    public ClawMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.CLAW_MACHINE_BE.get(), pos, state);
        prizes.addListener(c -> {
            setChanged();
            updateMask();
        });
        price.addListener(c -> setChanged());
        earnings.addListener(c -> setChanged());
    }

    public Direction facing() {
        return getBlockState().getValue(ClawMachineBlock.FACING);
    }

    public Vec3 local(double x, double y, double z) {
        return ClawLayout.localToWorld(worldPosition, facing(), x, y, z);
    }

    // ---- getters used by the renderer ------------------------------------

    public Phase getPhase() { return phase; }
    public float getClawX() { return clawX; }
    public float getClawY() { return clawY; }
    public float getClawZ() { return clawZ; }
    public float getGrip() { return grip; }
    public int getCarried() { return carried; }

    public boolean hasCapsule(int slot) {
        return (capsuleMask & (1 << slot)) != 0;
    }

    // ---- ownership / settings --------------------------------------------

    public void setOwner(Player p) {
        owner = p.getUUID();
        ownerName = p.getGameProfile().getName();
        setChanged();
    }

    public boolean hasOwner() { return owner != null; }

    public boolean isOwner(Player p) {
        return owner != null && owner.equals(p.getUUID());
    }

    public String getOwnerName() { return ownerName; }

    public int getWinChance() {
        if (winChance < 0) winChance = ClawConfig.SPEC.isLoaded() ? ClawConfig.DEFAULT_WIN_CHANCE.get() : 35;
        return clampChance(winChance);
    }

    public void setWinChance(int value) {
        winChance = clampChance(value);
        setChanged();
    }

    public boolean isInfinite() { return infinite; }

    public void setInfinite(boolean value) {
        infinite = value;
        setChanged();
    }

    private static int clampChance(int v) {
        int min = ClawConfig.SPEC.isLoaded() ? ClawConfig.MIN_WIN_CHANCE.get() : 5;
        int max = ClawConfig.SPEC.isLoaded() ? ClawConfig.MAX_WIN_CHANCE.get() : 100;
        return Math.max(min, Math.min(Math.max(min, max), v));
    }

    private void updateMask() {
        int m = 0;
        for (int i = 0; i < ClawLayout.PRIZE_SLOTS; i++) if (!prizes.getItem(i).isEmpty()) m |= 1 << i;
        if (m != capsuleMask) {
            capsuleMask = m;
            dirty = true;
        }
    }

    // ---- menus / sessions ------------------------------------------------

    public void openOwnerMenu(ServerPlayer p) {
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ClawOwnerMenu(id, inv, this),
                Component.translatable("container.clawmachine.owner")), buf -> buf.writeBlockPos(worldPosition));
    }

    public void startPlay(ServerPlayer p) {
        if (player != null && !player.equals(p.getUUID()) && sessionPlayer() != null) {
            p.displayClientMessage(Component.translatable("message.clawmachine.in_use"), true);
            return;
        }
        if (capsuleMask == 0) {
            p.displayClientMessage(Component.translatable("message.clawmachine.empty"), true);
            return;
        }
        player = p.getUUID();
        inputX = inputZ = 0;
        if (phase == Phase.IDLE) {
            timer = PLAY_SECONDS * 20;
            setPhase(Phase.MOVING);
        }
        boolean free = isOwner(p);
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ClawPlayMenu(id, inv, this),
                Component.translatable("container.clawmachine.play", ownerName)), buf -> {
            buf.writeBlockPos(worldPosition);
            buf.writeBoolean(free);
        });
    }

    /** Called when a player's play screen closes. */
    public void endSession(Player p) {
        if (player != null && player.equals(p.getUUID())) endSession();
    }

    private void endSession() {
        player = null;
        inputX = inputZ = 0;
        if (phase == Phase.MOVING) setPhase(Phase.RETURN);
    }

    @Nullable
    private ServerPlayer sessionPlayer() {
        if (player == null || level == null || level.getServer() == null) return null;
        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(player);
        if (sp == null || sp.level() != level || !(sp.containerMenu instanceof ClawPlayMenu)) return null;
        if (sp.distanceToSqr(local(1, 1, 1)) > 100) return null;
        return sp;
    }

    public void handleInput(ServerPlayer p, int dx, int dz, boolean drop) {
        if (player == null || !player.equals(p.getUUID())) return;
        inputX = Math.max(-1, Math.min(1, dx));
        inputZ = Math.max(-1, Math.min(1, dz));
        if (drop && phase == Phase.MOVING) tryDrop(p);
    }

    // ---- the game --------------------------------------------------------

    private void tryDrop(ServerPlayer p) {
        if (level == null) return;
        if (capsuleMask == 0) {
            p.displayClientMessage(Component.translatable("message.clawmachine.empty"), true);
            return;
        }
        ItemStack cost = price.getItem(0);
        if (!isOwner(p) && !cost.isEmpty()) {
            if (countMatching(p.getInventory(), cost) < cost.getCount()) {
                p.displayClientMessage(Component.translatable("message.clawmachine.cant_afford", cost.getCount(), cost.getHoverName()), true);
                return;
            }
            if (!earnings.canAddItem(cost.copy())) {
                p.displayClientMessage(Component.translatable("message.clawmachine.full"), true);
                return;
            }
            removeMatching(p.getInventory(), cost, cost.getCount());
            ItemStack leftover = earnings.addItem(cost.copy());
            if (!leftover.isEmpty()) p.getInventory().placeItemBackInInventory(leftover);
        }
        totalPlays++;

        // Which capsule (if any) is under the claw?
        touched = -1;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < ClawLayout.PRIZE_SLOTS; i++) {
            if (!hasCapsule(i)) continue;
            float d = (float) Math.hypot(clawX - ClawLayout.capsuleX(i), clawZ - ClawLayout.capsuleZ(i));
            if (d < best) {
                best = d;
                touched = i;
            }
        }
        if (touched >= 0 && best <= ClawLayout.CAPSULE_R) {
            int chance = getWinChance();
            if (best > ClawLayout.PERFECT_RANGE) chance = Math.max(1, chance / 2);
            won = level.random.nextInt(100) < chance;
            targetY = ClawLayout.GRAB_Y;
        } else {
            touched = -1;
            won = false;
            targetY = ClawLayout.FLOOR_STOP_Y;
        }
        inputX = inputZ = 0;
        sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.4F);
        setPhase(Phase.DESCEND);
    }

    public void serverTick() {
        if (level == null) return;
        if (player != null && sessionPlayer() == null) endSession();

        switch (phase) {
            case IDLE -> {
                if (moveToward(ClawLayout.HOME_X, ClawLayout.HOME_Z)) dirty = true;
                if (grip > 0) {
                    grip = Math.max(0, grip - 0.1f);
                    dirty = true;
                }
            }
            case MOVING -> {
                if (player == null) {
                    setPhase(Phase.RETURN);
                } else if (--timer <= 0) {
                    ServerPlayer sp = sessionPlayer();
                    if (sp != null) {
                        sp.displayClientMessage(Component.translatable("message.clawmachine.time_up"), true);
                        sp.closeContainer();
                    }
                    endSession();
                } else if (inputX != 0 || inputZ != 0) {
                    clawX = clamp(clawX + inputX * MOVE_SPEED);
                    clawZ = clamp(clawZ - inputZ * MOVE_SPEED); // +input = away from the player
                    dirty = true;
                }
                if (timer % 20 == 0) dirty = true;
            }
            case DESCEND -> {
                clawY = Math.max(targetY, clawY - DROP_SPEED);
                dirty = true;
                if (clawY <= targetY) setPhase(Phase.GRAB);
            }
            case GRAB -> {
                grip = Math.min(1, grip + 0.1f);
                dirty = true;
                if (phaseTicks >= 12) {
                    carried = touched;
                    setPhase(Phase.ASCEND);
                }
            }
            case ASCEND -> {
                clawY = Math.min(ClawLayout.CLAW_TOP_Y, clawY + LIFT_SPEED);
                dirty = true;
                if (carried >= 0 && !won && clawY >= targetY + (ClawLayout.CLAW_TOP_Y - targetY) * 0.45f) {
                    carried = -1; // it slipped
                    sound(SoundEvents.WOOD_HIT, 1.6F);
                }
                if (clawY >= ClawLayout.CLAW_TOP_Y) setPhase(Phase.RETURN);
            }
            case RETURN -> {
                if (!moveToward(ClawLayout.HOME_X, ClawLayout.HOME_Z)) setPhase(Phase.RELEASE);
                dirty = true;
            }
            case RELEASE -> {
                grip = Math.max(0, grip - 0.1f);
                dirty = true;
                if (phaseTicks >= 14) {
                    ServerPlayer sp = sessionPlayer();
                    if (carried >= 0) award(sp);
                    else if (sp != null && touched >= 0) sp.displayClientMessage(Component.translatable("message.clawmachine.slipped"), true);
                    else if (sp != null) sp.displayClientMessage(Component.translatable("message.clawmachine.missed"), true);
                    carried = -1;
                    touched = -1;
                    won = false;
                    if (player != null && capsuleMask != 0) {
                        timer = PLAY_SECONDS * 20;
                        setPhase(Phase.MOVING);
                    } else {
                        if (sp != null && capsuleMask == 0) sp.closeContainer();
                        player = null;
                        setPhase(Phase.IDLE);
                    }
                }
            }
        }
        phaseTicks++;
        if (dirty) {
            dirty = false;
            sync();
        }
    }

    private void award(@Nullable ServerPlayer sp) {
        if (level == null) return;
        ItemStack prize = prizes.getItem(carried);
        if (prize.isEmpty()) return; // the owner took it out mid-game
        ItemStack contents = infinite ? prize.copy() : prizes.removeItemNoUpdate(carried);
        if (!infinite) prizes.setChanged();
        totalWins++;

        ItemStack capsule = new ItemStack(ModRegistry.CAPSULE.get());
        capsule.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
        capsule.set(ModRegistry.CAPSULE_COLOR.get(), ClawLayout.capsuleColor(worldPosition, carried));

        // Pops out of the prize door at the front of the machine.
        Vec3 out = local(ClawLayout.HOME_X, 0.3, 2.2);
        ItemEntity item = new ItemEntity(level, out.x, out.y, out.z, capsule);
        Vec3 push = Vec3.atLowerCornerOf(facing().getNormal()).scale(0.12);
        item.setDeltaMovement(push.x, 0.1, push.z);
        item.setPickUpDelay(10);
        if (sp != null) item.setTarget(sp.getUUID());
        level.addFreshEntity(item);

        sound(SoundEvents.PLAYER_LEVELUP, 1.3F);
        if (sp != null) sp.displayClientMessage(Component.translatable("message.clawmachine.won"), true);
        setChanged();
    }

    private boolean moveToward(float tx, float tz) {
        float dx = tx - clawX, dz = tz - clawZ;
        float d = (float) Math.hypot(dx, dz);
        if (d < 0.001f) return false;
        if (d <= MOVE_SPEED) {
            clawX = tx;
            clawZ = tz;
        } else {
            clawX += dx / d * MOVE_SPEED;
            clawZ += dz / d * MOVE_SPEED;
        }
        return true;
    }

    private static float clamp(float v) {
        return Math.max(ClawLayout.MIN_XZ, Math.min(ClawLayout.MAX_XZ, v));
    }

    private void setPhase(Phase p) {
        phase = p;
        phaseTicks = 0;
        dirty = true;
    }

    private void sound(SoundEvent s, float pitch) {
        if (level == null) return;
        Vec3 c = local(1, 1, 1.8);
        level.playSound(null, c.x, c.y, c.z, s, SoundSource.BLOCKS, 0.7F, pitch);
    }

    private void sync() {
        if (level instanceof ServerLevel sl) {
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(worldPosition),
                    new ClawStatePayload(worldPosition, phase.ordinal(), clawX, clawY, clawZ, grip, carried, capsuleMask));
        }
    }

    // ---- client side -----------------------------------------------------

    public void applyState(ClawStatePayload s) {
        if (!stateReceived) {
            prevX = clawX;
            prevY = clawY;
            prevZ = clawZ;
            prevGrip = grip;
        }
        stateReceived = true;
        Phase[] all = Phase.values();
        phase = all[Math.max(0, Math.min(all.length - 1, s.phase()))];
        clawX = s.x();
        clawY = s.y();
        clawZ = s.z();
        grip = s.grip();
        carried = s.carried();
        capsuleMask = s.mask();
    }

    public void clientTick() {
        if (!stateReceived) {
            prevX = clawX;
            prevY = clawY;
            prevZ = clawZ;
            prevGrip = grip;
        }
        stateReceived = false;
    }

    // ---- payment helpers -------------------------------------------------

    private static int countMatching(Inventory inv, ItemStack template) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (ItemStack.isSameItemSameComponents(s, template)) n += s.getCount();
        }
        return n;
    }

    private static void removeMatching(Inventory inv, ItemStack template, int amount) {
        for (int i = 0; i < inv.getContainerSize() && amount > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (ItemStack.isSameItemSameComponents(s, template)) {
                int take = Math.min(amount, s.getCount());
                s.shrink(take);
                amount -= take;
            }
        }
        inv.setChanged();
    }

    // ---- save / load / sync ----------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Prizes", ContainerHelper.saveAllItems(new CompoundTag(), prizes.getItems(), true, registries));
        tag.put("Price", ContainerHelper.saveAllItems(new CompoundTag(), price.getItems(), true, registries));
        tag.put("Earnings", ContainerHelper.saveAllItems(new CompoundTag(), earnings.getItems(), true, registries));
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("OwnerName", ownerName);
        tag.putInt("WinChance", winChance);
        tag.putBoolean("Infinite", infinite);
        tag.putInt("Plays", totalPlays);
        tag.putInt("Wins", totalWins);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        load(tag.getCompound("Prizes"), prizes.getItems(), registries);
        load(tag.getCompound("Price"), price.getItems(), registries);
        load(tag.getCompound("Earnings"), earnings.getItems(), registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerName = tag.getString("OwnerName");
        winChance = tag.contains("WinChance") ? tag.getInt("WinChance") : -1;
        infinite = tag.getBoolean("Infinite");
        totalPlays = tag.getInt("Plays");
        totalWins = tag.getInt("Wins");
        int m = 0;
        for (int i = 0; i < ClawLayout.PRIZE_SLOTS; i++) if (!prizes.getItem(i).isEmpty()) m |= 1 << i;
        capsuleMask = m;
    }

    private static void load(CompoundTag tag, NonNullList<ItemStack> items, HolderLookup.Provider registries) {
        items.replaceAll(s -> ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
    }

    /** Sent to clients when the chunk loads: only what's needed to draw it, never the prizes. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Mask", capsuleMask);
        tag.putInt("Phase", phase.ordinal());
        tag.putFloat("X", clawX);
        tag.putFloat("Y", clawY);
        tag.putFloat("Z", clawZ);
        tag.putFloat("Grip", grip);
        tag.putInt("Carried", carried);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        applyState(new ClawStatePayload(worldPosition, tag.getInt("Phase"), tag.getFloat("X"), tag.getFloat("Y"),
                tag.getFloat("Z"), tag.getFloat("Grip"), tag.getInt("Carried"), tag.getInt("Mask")));
        prevX = clawX;
        prevY = clawY;
        prevZ = clawZ;
        prevGrip = grip;
    }
}
