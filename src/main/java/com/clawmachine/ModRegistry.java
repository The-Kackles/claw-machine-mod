package com.clawmachine;

import com.clawmachine.block.ClawMachineBlock;
import com.clawmachine.block.ClawMachineBlockEntity;
import com.clawmachine.item.CapsuleItem;
import com.clawmachine.menu.ClawOwnerMenu;
import com.clawmachine.menu.ClawPlayMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.codec.ByteBufCodecs;
import com.mojang.serialization.Codec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRegistry {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ClawMachineMod.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ClawMachineMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ClawMachineMod.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, ClawMachineMod.MODID);
    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ClawMachineMod.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ClawMachineMod.MODID);

    public static final DeferredBlock<ClawMachineBlock> CLAW_MACHINE = BLOCKS.register("claw_machine",
            () -> new ClawMachineBlock(machineProps(), false, false));
    /** Same machine with the Infinite prizes option. Creative menu only: it has no recipe. */
    public static final DeferredBlock<ClawMachineBlock> ADMIN_CLAW_MACHINE = BLOCKS.register("admin_claw_machine",
            () -> new ClawMachineBlock(machineProps(), true, false));
    /** Half-size machines: one block, same game. */
    public static final DeferredBlock<ClawMachineBlock> MINI_CLAW_MACHINE = BLOCKS.register("mini_claw_machine",
            () -> new ClawMachineBlock(machineProps(), false, true));
    public static final DeferredBlock<ClawMachineBlock> MINI_ADMIN_CLAW_MACHINE = BLOCKS.register("mini_admin_claw_machine",
            () -> new ClawMachineBlock(machineProps(), true, true));

    public static final DeferredItem<BlockItem> CLAW_MACHINE_ITEM = ITEMS.registerSimpleBlockItem("claw_machine", CLAW_MACHINE);
    public static final DeferredItem<BlockItem> ADMIN_CLAW_MACHINE_ITEM = ITEMS.registerSimpleBlockItem("admin_claw_machine",
            ADMIN_CLAW_MACHINE, new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC));
    public static final DeferredItem<BlockItem> MINI_CLAW_MACHINE_ITEM = ITEMS.registerSimpleBlockItem("mini_claw_machine", MINI_CLAW_MACHINE);
    public static final DeferredItem<BlockItem> MINI_ADMIN_CLAW_MACHINE_ITEM = ITEMS.registerSimpleBlockItem("mini_admin_claw_machine",
            MINI_ADMIN_CLAW_MACHINE, new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC));

    private static BlockBehaviour.Properties machineProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.SNOW)
                .strength(3.5F, 1200.0F)
                .requiresCorrectToolForDrops()
                .sound(SoundType.METAL)
                .noOcclusion()
                .pushReaction(PushReaction.BLOCK)
                .lightLevel(s -> 9);
    }

    /** RGB color of a prize capsule. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CAPSULE_COLOR =
            COMPONENTS.registerComponentType("capsule_color",
                    b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.INT));

    public static final DeferredItem<CapsuleItem> CAPSULE = ITEMS.register("capsule",
            () -> new CapsuleItem(new Item.Properties().stacksTo(1)));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ClawMachineBlockEntity>> CLAW_MACHINE_BE =
            BLOCK_ENTITIES.register("claw_machine",
                    () -> BlockEntityType.Builder.of(ClawMachineBlockEntity::new, CLAW_MACHINE.get(), ADMIN_CLAW_MACHINE.get(),
                            MINI_CLAW_MACHINE.get(), MINI_ADMIN_CLAW_MACHINE.get()).build(null));

    public static final DeferredHolder<MenuType<?>, MenuType<ClawOwnerMenu>> OWNER_MENU =
            MENUS.register("claw_owner", () -> IMenuTypeExtension.create(ClawOwnerMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<ClawPlayMenu>> PLAY_MENU =
            MENUS.register("claw_play", () -> IMenuTypeExtension.create(ClawPlayMenu::new));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.clawmachine"))
                    .icon(() -> new ItemStack(CLAW_MACHINE_ITEM.get()))
                    .displayItems((params, out) -> {
                        out.accept(CLAW_MACHINE_ITEM.get());
                        out.accept(ADMIN_CLAW_MACHINE_ITEM.get());
                        out.accept(MINI_CLAW_MACHINE_ITEM.get());
                        out.accept(MINI_ADMIN_CLAW_MACHINE_ITEM.get());
                        out.accept(CAPSULE.get());
                    })
                    .build());

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        COMPONENTS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
    }

    private ModRegistry() {}
}
