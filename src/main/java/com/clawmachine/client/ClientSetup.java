package com.clawmachine.client;

import com.clawmachine.ClawLayout;
import com.clawmachine.ClawMachineMod;
import com.clawmachine.ModRegistry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = ClawMachineMod.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModRegistry.OWNER_MENU.get(), ClawOwnerScreen::new);
        event.register(ModRegistry.PLAY_MENU.get(), ClawPlayScreen::new);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModRegistry.CLAW_MACHINE_BE.get(), ClawMachineRenderer::new);
    }

    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> tintIndex == 0
                        ? 0xFF000000 | stack.getOrDefault(ModRegistry.CAPSULE_COLOR.get(), ClawLayout.CAPSULE_COLORS[0])
                        : 0xFFFFFFFF,
                ModRegistry.CAPSULE.get());
    }

    private ClientSetup() {}
}
