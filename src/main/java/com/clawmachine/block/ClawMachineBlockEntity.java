package com.clawmachine.block;

import com.clawmachine.CapsulePhysics;
import com.clawmachine.ClawConfig;
import com.clawmachine.ClawLayout;
import com.clawmachine.ClawTheme;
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
import org.joml.Quaternionf;

import java.util.List;
import java.util.UUID;

public class ClawMachineBlockEntity extends BlockEntity implements CapsulePhysics.Listener {
    public enum Phase { IDLE, MOVING, DESCEND, GRAB, ASCEND, RETURN, RELEASE }

    public static final int N = ClawLayout.PRIZE_SLOTS;
    /** Seconds a player has to line up each drop. */
    public static final int PLAY_SECONDS = 30;
    private static final float MOVE_SPEED = 0.045f;
    private static final float MOVE_ACCEL = 0.22f;
    private static final float DROP_SPEED = 0.034f;
    private static final float LIFT_SPEED = 0.026f;
    private static final float VERTICAL_ACCEL = 0.004f;

    /** Each slot is one capsule in the machine. Never sent to other players' clients. */
    public final SimpleContainer prizes = new SimpleContainer(N);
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
    /** Color scheme index into {@link ClawTheme#ALL}; -1 means the machine's default. */
    private int theme = -1;

    // ---- claw state: authoritative on the server, mirrored on clients ----
    private Phase phase = Phase.IDLE;
    private float clawX = ClawLayout.HOME_X, clawY = ClawLayout.CLAW_TOP_Y, clawZ = ClawLayout.HOME_Z, grip;
    private float velX, velY, velZ;

    /** Server: the capsule simulation. Its positions are what clients see; the prizes stay secret. */
    private final CapsulePhysics physics = new CapsulePhysics();
    private boolean needsScatter = true;

    // server-only session state
    @Nullable
    private UUID player;
    @Nullable
    private UUID lastPlayer;
    private int inputX, inputZ;
    private int timer;
    private int phaseTicks;
    private boolean won;
    private boolean grabbedThisRound;
    private boolean wonThisRound;
    private float slipY;
    private int clackCooldown;
    private boolean dirty;
    /** Set when the prize slots change, so capsules are only reconciled when needed. */
    private boolean prizesChanged = true;
    /** What each client was last told, in the payload's fixed-point units, so only moved capsules are sent. */
    private final short[] sent = new short[N * 3];
    private long sentMask;

    // ---- client-side display state (smoothed) ----
    public final ClientView view = new ClientView();

    public final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> getWinChance();
                case 1 -> totalPlays;
                case 2 -> totalWins;
                case 3 -> infinite ? 1 : 0;
                case 4 -> phase == Phase.MOVING ? (timer + 19) / 20 : -1;
                case 5 -> isAdmin() ? 1 : 0;
                case 6 -> getTheme();
                case 7 -> capacity();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            if (index == 0) setWinChance(value);
            if (index == 3) setInfinite(value != 0);
            if (index == 6) setTheme(value);
        }

        @Override
        public int getCount() {
            return 8;
        }
    };

    public ClawMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModRegistry.CLAW_MACHINE_BE.get(), pos, state);
        prizes.addListener(c -> {
            setChanged();
            prizesChanged = true;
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

    /** The 2x2x1 mini machine: the front half of the full machine, with the back glass at z = 1. */
    public boolean isMini() {
        return getBlockState().getBlock() instanceof ClawMachineBlock b && b.isMini();
    }

    /** Prize slots this machine uses: all 54, or one page of 27 for the mini. */
    public int capacity() {
        return ClawLayout.capacity(isMini());
    }

    public boolean isAdmin() {
        return getBlockState().getBlock() instanceof ClawMachineBlock b && b.isAdmin();
    }

    public Phase getPhase() { return phase; }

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

    /** Infinite prizes only exist on the admin machine. */
    public boolean isInfinite() { return infinite && isAdmin(); }

    public void setInfinite(boolean value) {
        infinite = value && isAdmin();
        setChanged();
    }

    public int getTheme() {
        if (theme < 0) return isAdmin() ? ClawTheme.ADMIN_DEFAULT : ClawTheme.NORMAL_DEFAULT;
        return Math.floorMod(theme, ClawTheme.ALL.length);
    }

    public void setTheme(int value) {
        int t = Math.floorMod(value, ClawTheme.ALL.length);
        if (t == getTheme() && theme >= 0) return;
        theme = t;
        setChanged();
        dirty = true;
    }

    private static int clampChance(int v) {
        int min = ClawConfig.SPEC.isLoaded() ? ClawConfig.MIN_WIN_CHANCE.get() : 5;
        int max = ClawConfig.SPEC.isLoaded() ? ClawConfig.MAX_WIN_CHANCE.get() : 100;
        return Math.max(min, Math.min(Math.max(min, max), v));
    }

    private boolean hasPrizes() {
        for (int i = 0; i < capacity(); i++) if (!prizes.getItem(i).isEmpty()) return true;
        return false;
    }

    // ---- menus / sessions ------------------------------------------------

    public void openOwnerMenu(ServerPlayer p) {
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ClawOwnerMenu(id, inv, this),
                Component.translatable(isAdmin() ? "container.clawmachine.owner_admin" : "container.clawmachine.owner")),
                buf -> buf.writeBlockPos(worldPosition));
    }

    public void startPlay(ServerPlayer p) {
        if (player != null && !player.equals(p.getUUID()) && sessionPlayer() != null) {
            p.displayClientMessage(Component.translatable("message.clawmachine.in_use"), true);
            return;
        }
        if (!hasPrizes()) {
            p.displayClientMessage(Component.translatable("message.clawmachine.empty"), true);
            return;
        }
        player = p.getUUID();
        lastPlayer = player;
        inputX = inputZ = 0;
        if (phase == Phase.IDLE) {
            timer = PLAY_SECONDS * 20;
            setPhase(Phase.MOVING);
        }
        standAtControls(p);
        boolean free = isOwner(p);
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ClawPlayMenu(id, inv, this),
                Component.translatable("container.clawmachine.play", ownerName)), buf -> {
            buf.writeBlockPos(worldPosition);
            buf.writeBoolean(free);
        });
    }

    /**
     * Moves the player to the spot in front of the controls, looking down into the machine, so every game
     * is seen from the same angle. Skipped when that spot is blocked or far from where they stand.
     */
    private void standAtControls(ServerPlayer p) {
        if (!(level instanceof ServerLevel sl)) return;
        // In front of the controls (both sizes share the same front).
        Vec3 feet = local(1.0, 0, 2.95);
        if (p.position().distanceToSqr(feet) > 16) return;
        if (!sl.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(feet))) return;
        Vec3 eye = feet.add(0, p.getEyeHeight(), 0);
        Vec3 look = local(1.0, 1.05, isMini() ? 1.5 : 1.05).subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(look.y, Math.hypot(look.x, look.z)));
        p.stopRiding();
        p.setDeltaMovement(Vec3.ZERO);
        p.teleportTo(sl, feet.x, feet.y, feet.z, yaw, pitch);
        p.setYHeadRot(yaw);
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

    @Nullable
    private ServerPlayer onlinePlayer(@Nullable UUID id) {
        if (id == null || level == null || level.getServer() == null) return null;
        ServerPlayer sp = level.getServer().getPlayerList().getPlayer(id);
        return sp != null && sp.level() == level ? sp : null;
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
        if (!hasPrizes()) {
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
        grabbedThisRound = false;
        wonThisRound = false;
        won = false;
        inputX = inputZ = 0;
        sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.4F, 0.7F);
        setPhase(Phase.DESCEND);
    }

    public void serverTick() {
        physics.backZ = ClawLayout.backZ(isMini());
        if (level == null) return;
        if (player != null && sessionPlayer() == null) endSession();
        if (clackCooldown > 0) clackCooldown--;
        if (prizesChanged || needsScatter) reconcileCapsules();

        float oldX = clawX, oldY = clawY, oldZ = clawZ, oldGrip = grip;
        switch (phase) {
            case IDLE -> {
                glideToward(ClawLayout.HOME_X, ClawLayout.HOME_Z);
                riseToTop();
                grip = Math.max(0, grip - 0.08f);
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
                } else {
                    // +inputZ means away from the player, toward the back (smaller z)
                    velX += (inputX * MOVE_SPEED - velX) * MOVE_ACCEL;
                    velZ += (-inputZ * MOVE_SPEED - velZ) * MOVE_ACCEL;
                    if (Math.abs(velX) < 0.0005f && inputX == 0) velX = 0;
                    if (Math.abs(velZ) < 0.0005f && inputZ == 0) velZ = 0;
                    clawX += velX;
                    clawZ += velZ;
                    if (clawX < ClawLayout.MIN_XZ || clawX > ClawLayout.MAX_XZ) velX = 0;
                    float minZ = ClawLayout.minClawZ(isMini());
                    if (clawZ < minZ || clawZ > ClawLayout.MAX_XZ) velZ = 0;
                    clawX = clampXZ(clawX);
                    clawZ = Math.max(minZ, Math.min(ClawLayout.MAX_XZ, clawZ));
                }
                if (timer % 20 == 0) dirty = true;
            }
            case DESCEND -> {
                velX = velZ = 0;
                velY = Math.max(-DROP_SPEED, velY - VERTICAL_ACCEL);
                float ny = clawY + velY;
                if (clawBlockedAt(ny)) {
                    // Back off to the first free height and start closing.
                    float y = clawY;
                    for (int k = 0; k < 8 && !clawBlockedAt(y + (ny - y) * 0.5f); k++) y += (ny - y) * 0.5f;
                    clawY = y;
                    velY = 0;
                    sound(SoundEvents.LANTERN_PLACE, 1.6F, 0.5F);
                    setPhase(Phase.GRAB);
                } else {
                    clawY = ny;
                }
            }
            case GRAB -> {
                // Prongs close fully on nothing, but stop snug around a capsule they caught.
                float target = physics.held >= 0 ? ClawLayout.HOLD_GRIP : 1;
                grip = Math.min(target, grip + 0.06f);
                if (physics.held < 0 && grip >= ClawLayout.TAKE_GRIP && !grabbedThisRound) tryTakeHold();
                if (grip >= target - 1e-4f && phaseTicks >= 16) {
                    slipY = clawY + (ClawLayout.CLAW_TOP_Y - clawY) * (0.15f + level.random.nextFloat() * 0.7f);
                    setPhase(Phase.ASCEND);
                }
            }
            case ASCEND -> {
                velY = Math.min(LIFT_SPEED, velY + VERTICAL_ACCEL);
                clawY = Math.min(ClawLayout.CLAW_TOP_Y, clawY + velY);
                // A losing claw goes a little limp on the way up.
                if (!won && physics.held >= 0) grip = Math.max(ClawLayout.HOLD_GRIP * 0.7f, grip - 0.006f);
                if (physics.held >= 0 && !won && clawY >= slipY) {
                    int h = physics.held;
                    physics.release();
                    physics.vx[h] += (level.random.nextFloat() - 0.5f) * 0.03f;
                    physics.vz[h] += (level.random.nextFloat() - 0.5f) * 0.03f;
                    sound(SoundEvents.WOOD_HIT, 1.7F, 0.6F);
                }
                if (clawY >= ClawLayout.CLAW_TOP_Y) {
                    velY = 0;
                    setPhase(Phase.RETURN);
                }
            }
            case RETURN -> {
                riseToTop();
                if (glideToward(ClawLayout.HOME_X, ClawLayout.HOME_Z) && clawY >= ClawLayout.CLAW_TOP_Y) setPhase(Phase.RELEASE);
            }
            case RELEASE -> {
                grip = Math.max(0, grip - 0.09f);
                if (phaseTicks == 3 && physics.held >= 0) physics.release();
                boolean waiting = grabbedThisRound && !wonThisRound && won && phaseTicks < 60;
                if (phaseTicks >= 24 && !waiting) finishRound();
            }
        }

        // Keep the held capsule cradled under the claw.
        if (physics.held >= 0) {
            physics.carry(clawX, clawY - ClawLayout.HEAD_BOTTOM - ClawLayout.CAPSULE_R - ClawLayout.HOLD_GAP, clawZ, 0.35f);
        }
        physics.setClaw(true, clawX, clawY, clawZ, clawX - oldX, clawY - oldY, clawZ - oldZ, grip);
        boolean simulated = physics.isAwake();
        physics.tick(this);

        if (simulated || clawX != oldX || clawY != oldY || clawZ != oldZ || grip != oldGrip) dirty = true;
        phaseTicks++;
        if (dirty) {
            dirty = false;
            sync();
        }
    }

    private void finishRound() {
        ServerPlayer sp = sessionPlayer();
        if (sp != null && !wonThisRound) {
            sp.displayClientMessage(Component.translatable(grabbedThisRound ? "message.clawmachine.slipped" : "message.clawmachine.missed"), true);
        }
        won = false;
        if (player != null && hasPrizes()) {
            timer = PLAY_SECONDS * 20;
            setPhase(Phase.MOVING);
        } else {
            if (sp != null && !hasPrizes()) sp.closeContainer();
            player = null;
            setPhase(Phase.IDLE);
        }
    }

    /** Adds capsules for newly loaded prizes and removes those whose prize the owner took out. */
    private void reconcileCapsules() {
        if (level == null) return;
        prizesChanged = false;
        for (int i = 0; i < N; i++) {
            boolean has = i < capacity() && !prizes.getItem(i).isEmpty();
            if (needsScatter) physics.present[i] = false;
            if (has && !physics.present[i]) {
                physics.spawn(i, level.random);
                dirty = true;
            } else if (!has && physics.present[i]) {
                physics.remove(i);
                dirty = true;
            }
        }
        needsScatter = false;
    }

    private boolean clawBlockedAt(float y) {
        return physics.clawBlockedAt(clawX, y, clawZ, grip);
    }

    /** As the prongs close, see whether a capsule is cradled between them. */
    private void tryTakeHold() {
        if (level == null) return;
        int best = physics.findGrabbable(clawX, clawY, clawZ);
        if (best < 0) return;
        physics.held = best;
        physics.wake();
        grabbedThisRound = true;
        won = rollWin(getWinChance(), (float) Math.hypot(physics.x[best] - clawX, physics.z[best] - clawZ), level.random.nextInt(100));
        sound(SoundEvents.WOOD_HIT, 1.9F, 0.5F);
    }

    /**
     * Whether a grab holds all the way to the chute. 100% always holds. Below that, a capsule caught near
     * the edge of the claw is a bit harder to keep: the chance eases down to 60% of the setting there.
     */
    static boolean rollWin(int chance, float offCenter, int roll) {
        if (chance >= 100) return true;
        float edge = Math.max(0, offCenter - ClawLayout.PERFECT_RANGE) / (CapsulePhysics.CAGE_R - ClawLayout.PERFECT_RANGE);
        float scaled = chance * (1 - 0.4f * Math.min(1, edge));
        return roll < Math.max(1, Math.round(scaled));
    }

    /** Eases the claw toward a spot; returns true once it is there. */
    private boolean glideToward(float tx, float tz) {
        float dx = tx - clawX, dz = tz - clawZ;
        float d = (float) Math.hypot(dx, dz);
        if (d < 0.002f) {
            clawX = tx;
            clawZ = tz;
            velX = velZ = 0;
            return true;
        }
        float speed = Math.min(MOVE_SPEED, Math.max(0.004f, d * 0.18f));
        float tvx = dx / d * speed, tvz = dz / d * speed;
        velX += (tvx - velX) * MOVE_ACCEL;
        velZ += (tvz - velZ) * MOVE_ACCEL;
        clawX += velX;
        clawZ += velZ;
        return false;
    }

    private void riseToTop() {
        if (clawY < ClawLayout.CLAW_TOP_Y) {
            velY = Math.min(LIFT_SPEED, velY + VERTICAL_ACCEL);
            clawY = Math.min(ClawLayout.CLAW_TOP_Y, clawY + velY);
        } else {
            velY = 0;
        }
    }

    private static float clampXZ(float v) {
        return Math.max(ClawLayout.MIN_XZ, Math.min(ClawLayout.MAX_XZ, v));
    }

    private void setPhase(Phase p) {
        phase = p;
        phaseTicks = 0;
        dirty = true;
    }

    // ---- physics callbacks -------------------------------------------------

    @Override
    public void onCollected(int slot) {
        if (level == null) return;
        ServerPlayer sp = sessionPlayer();
        if (sp == null) sp = onlinePlayer(lastPlayer);
        if (phase != Phase.IDLE && phase != Phase.MOVING) wonThisRound = true;
        award(slot, sp);
        dirty = true;
    }

    @Override
    public void onClack(float strength) {
        if (clackCooldown > 0) return;
        clackCooldown = 3;
        sound(SoundEvents.BAMBOO_WOOD_HIT, 1.5F + strength * 0.4F, 0.15F + strength * 0.35F);
    }

    private void award(int slot, @Nullable ServerPlayer sp) {
        if (level == null) return;
        ItemStack prize = prizes.getItem(slot);
        if (prize.isEmpty()) return; // the owner took it out
        ItemStack contents = isInfinite() ? prize.copy() : prizes.removeItemNoUpdate(slot);
        if (!isInfinite()) prizes.setChanged();
        totalWins++;

        ItemStack capsule = new ItemStack(ModRegistry.CAPSULE.get());
        capsule.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
        capsule.set(ModRegistry.CAPSULE_COLOR.get(), ClawLayout.capsuleColor(worldPosition, slot));

        // Pops out of the prize door at the front of the machine.
        Vec3 out = local(ClawLayout.HOME_X, 0.3, 2.2);
        ItemEntity item = new ItemEntity(level, out.x, out.y, out.z, capsule);
        Vec3 push = Vec3.atLowerCornerOf(facing().getNormal()).scale(0.12);
        item.setDeltaMovement(push.x, 0.1, push.z);
        item.setPickUpDelay(10);
        if (sp != null) item.setTarget(sp.getUUID());
        level.addFreshEntity(item);

        sound(SoundEvents.PLAYER_LEVELUP, 1.3F, 0.7F);
        if (sp != null) sp.displayClientMessage(Component.translatable("message.clawmachine.won"), true);
        setChanged();
    }

    private void sound(SoundEvent s, float pitch, float volume) {
        if (level == null) return;
        Vec3 c = local(1, 1, 1.8);
        level.playSound(null, c.x, c.y, c.z, s, SoundSource.BLOCKS, volume, pitch);
    }

    // ---- sync --------------------------------------------------------------

    /** Everything, for a client that has nothing yet (chunk load). */
    private ClawStatePayload snapshot() {
        long mask = 0;
        float[] pos = new float[N * 3];
        for (int i = 0; i < N; i++) {
            if (!physics.present[i]) continue;
            mask |= 1L << i;
            pos[i * 3] = physics.x[i];
            pos[i * 3 + 1] = physics.y[i];
            pos[i * 3 + 2] = physics.z[i];
        }
        return new ClawStatePayload(worldPosition, phase.ordinal(), clawX, clawY, clawZ, grip, physics.held, getTheme(),
                mask, mask, pos);
    }

    /** Only the capsules that moved since the last update, which is usually none or a handful. */
    private ClawStatePayload delta() {
        long mask = 0, changed = 0;
        float[] pos = new float[N * 3];
        for (int i = 0; i < N; i++) {
            if (!physics.present[i]) continue;
            long bit = 1L << i;
            mask |= bit;
            short qx = ClawStatePayload.quantize(physics.x[i]);
            short qy = ClawStatePayload.quantize(physics.y[i]);
            short qz = ClawStatePayload.quantize(physics.z[i]);
            int o = i * 3;
            boolean moved = (sentMask & bit) == 0 || Math.abs(qx - sent[o]) > MIN_SEND_STEP
                    || Math.abs(qy - sent[o + 1]) > MIN_SEND_STEP || Math.abs(qz - sent[o + 2]) > MIN_SEND_STEP;
            if (!moved) continue;
            changed |= bit;
            pos[o] = physics.x[i];
            pos[o + 1] = physics.y[i];
            pos[o + 2] = physics.z[i];
            sent[o] = qx;
            sent[o + 1] = qy;
            sent[o + 2] = qz;
        }
        sentMask = mask;
        return new ClawStatePayload(worldPosition, phase.ordinal(), clawX, clawY, clawZ, grip, physics.held, getTheme(),
                mask, changed, pos);
    }

    /** Capsule moves smaller than this (in 1/8000 block) are not worth a packet; clients smooth anyway. */
    private static final int MIN_SEND_STEP = 6;

    private void sync() {
        if (level instanceof ServerLevel sl) {
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(worldPosition), delta());
        }
    }

    // ---- client side -----------------------------------------------------

    public void applyState(ClawStatePayload s) {
        Phase[] all = Phase.values();
        phase = all[Math.max(0, Math.min(all.length - 1, s.phase()))];
        view.receive(s);
    }

    public void clientTick() {
        view.tick();
    }

    /**
     * What the client draws. Server updates arrive at uneven times, so the client eases its drawn
     * positions toward the latest update every tick and the renderer interpolates between ticks. This
     * keeps the claw and capsules gliding instead of stuttering.
     */
    public static final class ClientView {
        private static final float FOLLOW = 0.5f;

        public float x = ClawLayout.HOME_X, y = ClawLayout.CLAW_TOP_Y, z = ClawLayout.HOME_Z, grip;
        public float px = x, py = y, pz = z, pGrip;
        private float tx = x, ty = y, tz = z, tGrip;
        private float lastVX, lastVZ;
        /** Pendulum sway of the claw head, in blocks. */
        public float swayX, swayZ, pSwayX, pSwayZ;
        private float swayVX, swayVZ;

        public final boolean[] present = new boolean[N];
        public final float[] bx = new float[N], by = new float[N], bz = new float[N];
        public final float[] pbx = new float[N], pby = new float[N], pbz = new float[N];
        private final float[] tbx = new float[N], tby = new float[N], tbz = new float[N];
        private final boolean[] targetPresent = new boolean[N];
        public final Quaternionf[] spin = new Quaternionf[N];
        public final Quaternionf[] pSpin = new Quaternionf[N];
        public int held = -1;
        /** 0..1: how far the held capsule has been pulled into the drawn claw. */
        public float attach, pAttach;
        /** Counts down after a capsule drops through the prize door; the door flap swings. */
        public int flap, pFlap;
        private boolean snapped;
        private final Quaternionf roll = new Quaternionf();

        ClientView() {
            for (int i = 0; i < N; i++) {
                // Each capsule starts tipped a different way so the seams don't all line up.
                spin[i] = new Quaternionf().rotateY(i * 2.39996f).rotateX((i * 0.83f) % 0.9f - 0.45f);
                pSpin[i] = new Quaternionf(spin[i]);
            }
        }

        /** Color scheme index, as the server last said. */
        public int theme = -1;

        void receive(ClawStatePayload s) {
            theme = s.theme();
            tx = s.x();
            ty = s.y();
            tz = s.z();
            tGrip = s.grip();
            if (s.held() != held) attach = pAttach = 0;
            held = s.held();
            float[] p = s.positions();
            for (int i = 0; i < N; i++) {
                targetPresent[i] = (s.mask() & (1L << i)) != 0;
                if ((s.changed() & (1L << i)) != 0) {
                    tbx[i] = p[i * 3];
                    tby[i] = p[i * 3 + 1];
                    tbz[i] = p[i * 3 + 2];
                }
            }
            if (!snapped) {
                snapped = true;
                x = px = tx;
                y = py = ty;
                z = pz = tz;
                grip = pGrip = tGrip;
                for (int i = 0; i < N; i++) {
                    present[i] = targetPresent[i];
                    bx[i] = pbx[i] = tbx[i];
                    by[i] = pby[i] = tby[i];
                    bz[i] = pbz[i] = tbz[i];
                }
            }
        }

        void tick() {
            px = x;
            py = y;
            pz = z;
            pGrip = grip;
            pSwayX = swayX;
            pSwayZ = swayZ;
            pFlap = flap;
            if (flap > 0) flap--;
            pAttach = attach;
            attach = held >= 0 ? Math.min(1, attach + 0.2f) : 0;

            x += (tx - x) * FOLLOW;
            y += (ty - y) * FOLLOW;
            z += (tz - z) * FOLLOW;
            grip += (tGrip - grip) * FOLLOW;

            // The head hangs on a cable, so it lags behind when the gantry speeds up or brakes.
            float vxNow = x - px, vzNow = z - pz;
            float ax = vxNow - lastVX, az = vzNow - lastVZ;
            lastVX = vxNow;
            lastVZ = vzNow;
            float cable = Math.max(0.05f, 1.64f - y);
            float k = 0.9f / (cable * 6f + 1f);
            swayVX += -swayX * k - swayVX * 0.18f - ax * 2.2f;
            swayVZ += -swayZ * k - swayVZ * 0.18f - az * 2.2f;
            swayX = Math.max(-0.05f, Math.min(0.05f, swayX + swayVX));
            swayZ = Math.max(-0.05f, Math.min(0.05f, swayZ + swayVZ));

            float R = ClawLayout.CAPSULE_R;
            for (int i = 0; i < N; i++) {
                pbx[i] = bx[i];
                pby[i] = by[i];
                pbz[i] = bz[i];
                pSpin[i].set(spin[i]);
                if (!targetPresent[i]) {
                    if (present[i] && by[i] < ClawLayout.FLOOR_Y) flap = 18;
                    present[i] = false;
                    continue;
                }
                float dx = tbx[i] - bx[i], dy = tby[i] - by[i], dz = tbz[i] - bz[i];
                if (!present[i] || dx * dx + dy * dy + dz * dz > 0.2f) {
                    present[i] = true;
                    bx[i] = pbx[i] = tbx[i];
                    by[i] = pby[i] = tby[i];
                    bz[i] = pbz[i] = tbz[i];
                    continue;
                }
                float mx = dx * FOLLOW, mz = dz * FOLLOW;
                bx[i] += mx;
                by[i] += dy * FOLLOW;
                bz[i] += mz;
                // Roll: a ball moving sideways turns about the horizontal axis perpendicular to its motion.
                float dist = (float) Math.sqrt(mx * mx + mz * mz);
                if (dist > 1e-4f && i != held) {
                    spin[i].premul(roll.identity().rotateAxis(dist / R, mz / dist, 0, -mx / dist));
                    spin[i].normalize();
                }
            }
        }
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
        tag.putInt("Theme", theme);
        tag.put("Capsules", physics.save());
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
        theme = tag.contains("Theme") ? tag.getInt("Theme") : -1;
        prizesChanged = true;
        needsScatter = !physics.load(tag, "Capsules");
        // A claw caught mid-game when the world was saved just goes home.
        phase = Phase.IDLE;
    }

    private static void load(CompoundTag tag, NonNullList<ItemStack> items, HolderLookup.Provider registries) {
        items.replaceAll(s -> ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
    }

    /** Sent to clients when the chunk loads: only what's needed to draw it, never the prizes. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ClawStatePayload s = snapshot();
        tag.putLong("Mask", s.mask());
        tag.putInt("Phase", s.phase());
        tag.putFloat("X", s.x());
        tag.putFloat("Y", s.y());
        tag.putFloat("Z", s.z());
        tag.putFloat("Grip", s.grip());
        tag.putInt("Held", s.held());
        tag.putInt("Theme", s.theme());
        float[] p = s.positions();
        int[] packed = new int[p.length];
        for (int i = 0; i < p.length; i++) packed[i] = Float.floatToIntBits(p[i]);
        tag.putIntArray("Pos", packed);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        int[] packed = tag.getIntArray("Pos");
        float[] p = new float[N * 3];
        for (int i = 0; i < Math.min(packed.length, p.length); i++) p[i] = Float.intBitsToFloat(packed[i]);
        long mask = tag.getLong("Mask");
        applyState(new ClawStatePayload(worldPosition, tag.getInt("Phase"), tag.getFloat("X"), tag.getFloat("Y"),
                tag.getFloat("Z"), tag.getFloat("Grip"), tag.getInt("Held"), tag.getInt("Theme"), mask, mask, p));
    }
}
