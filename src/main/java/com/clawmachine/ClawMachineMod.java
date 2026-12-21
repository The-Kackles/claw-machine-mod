package com.clawmachine;

import com.clawmachine.block.ClawMachineBlock;
import com.clawmachine.network.ModNetwork;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@Mod(ClawMachineMod.MODID)
public class ClawMachineMod {
    public static final String MODID = "clawmachine";

    public ClawMachineMod(IEventBus modBus, ModContainer container) {
        ModRegistry.register(modBus);
        modBus.addListener(ModNetwork::register);
        container.registerConfig(ModConfig.Type.SERVER, ClawConfig.SPEC);
        NeoForge.EVENT_BUS.addListener(ClawMachineMod::onRightClickBlock);
    }

    /** Vanilla skips block interaction when sneaking with an item in hand; let shift-click open the setup anyway. */
    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity().isShiftKeyDown()
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof ClawMachineBlock) {
            event.setUseBlock(TriState.TRUE);
        }
    }
}
