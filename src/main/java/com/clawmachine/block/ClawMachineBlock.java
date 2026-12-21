package com.clawmachine.block;

import com.clawmachine.ClawConfig;
import com.clawmachine.ClawLayout;
import com.clawmachine.ModRegistry;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * One of the eight blocks of a 2x2x2 claw machine. Part 0 (front-left-bottom) is the master and holds
 * the block entity; every other part forwards clicks to it. The whole machine is drawn by
 * {@code ClawMachineRenderer}, so the block models themselves are empty.
 */
public class ClawMachineBlock extends BaseEntityBlock {
    public static final MapCodec<ClawMachineBlock> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(
            i -> i.group(propertiesCodec(),
                            com.mojang.serialization.Codec.BOOL.optionalFieldOf("admin", false).forGetter(ClawMachineBlock::isAdmin),
                            com.mojang.serialization.Codec.BOOL.optionalFieldOf("mini", false).forGetter(ClawMachineBlock::isMini))
                    .apply(i, ClawMachineBlock::new));
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 7);

    private final boolean admin;
    private final boolean mini;

    public ClawMachineBlock(Properties props) {
        this(props, false, false);
    }

    /**
     * {@code admin} machines have the Infinite option, so a prize can be won again and again.
     * {@code mini} machines are 2 wide, 2 high and 1 deep: the same game in half the space.
     */
    public ClawMachineBlock(Properties props, boolean admin, boolean mini) {
        super(props);
        this.admin = admin;
        this.mini = mini;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 0));
    }

    public boolean isAdmin() {
        return admin;
    }

    public boolean isMini() {
        return mini;
    }

    /** Number of blocks the machine is made of: 8 for the full machine, 4 for the mini. */
    public int parts() {
        return ClawLayout.parts(mini);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    public static BlockPos masterPos(BlockState state, BlockPos pos) {
        return ClawLayout.masterPos(pos, state.getValue(FACING), state.getValue(PART));
    }

    @Nullable
    public static ClawMachineBlockEntity master(BlockGetter level, BlockState state, BlockPos pos) {
        return level.getBlockEntity(masterPos(state, pos)) instanceof ClawMachineBlockEntity be ? be : null;
    }

    // ---- placement / removal ---------------------------------------------

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        for (int p = 1; p < parts(); p++) {
            BlockPos q = ClawLayout.partPos(pos, facing, p);
            if (level.isOutsideBuildHeight(q) || !level.getBlockState(q).canBeReplaced(ctx)) return null;
        }
        return defaultBlockState().setValue(FACING, facing).setValue(PART, 0);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        for (int p = 1; p < parts(); p++) {
            level.setBlock(ClawLayout.partPos(pos, facing, p), state.setValue(PART, p), Block.UPDATE_ALL);
        }
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof ClawMachineBlockEntity be) {
            be.setOwner(player);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!newState.is(this)) {
            if (state.getValue(PART) == 0 && level.getBlockEntity(pos) instanceof ClawMachineBlockEntity be) {
                Containers.dropContents(level, pos, be.prizes);
                Containers.dropContents(level, pos, be.price);
                Containers.dropContents(level, pos, be.earnings);
            }
            // Take the rest of the machine with it (no extra drops).
            BlockPos master = masterPos(state, pos);
            Direction facing = state.getValue(FACING);
            for (int p = 0; p < parts(); p++) {
                BlockPos q = ClawLayout.partPos(master, facing, p);
                if (!q.equals(pos) && level.getBlockState(q).is(this)) {
                    level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        ClawMachineBlockEntity be = master(level, state, pos);
        if (ClawConfig.SPEC.isLoaded() && ClawConfig.OWNER_ONLY_BREAK.get()
                && be != null && be.hasOwner() && !be.isOwner(player) && !player.isCreative()) {
            return 0.0F;
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    // ---- use -------------------------------------------------------------

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        ClawMachineBlockEntity be = master(level, state, pos);
        if (be == null || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!be.hasOwner()) be.setOwner(player); // e.g. placed by a command

        if (player.isShiftKeyDown() && be.isOwner(player)) {
            be.openOwnerMenu(sp);
        } else {
            be.startPlay(sp);
        }
        return InteractionResult.CONSUME;
    }

    // ---- block entity ----------------------------------------------------

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL; // the model is empty; the block entity renderer draws the machine
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == 0 ? new ClawMachineBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (state.getValue(PART) != 0) return null;
        return level.isClientSide
                ? createTickerHelper(type, ModRegistry.CLAW_MACHINE_BE.get(), (l, p, s, be) -> be.clientTick())
                : createTickerHelper(type, ModRegistry.CLAW_MACHINE_BE.get(), (l, p, s, be) -> be.serverTick());
    }
}
