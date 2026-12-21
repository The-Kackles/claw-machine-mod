package com.clawmachine.network;

import com.clawmachine.client.ClientHooks;
import com.clawmachine.menu.ClawPlayMenu;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetwork {
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToServer(ClawInputPayload.TYPE, ClawInputPayload.CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp
                    && sp.containerMenu instanceof ClawPlayMenu menu
                    && menu.containerId == payload.containerId()
                    && menu.stillValid(sp)) {
                menu.handleInput(sp, payload.dx(), payload.dz(), payload.drop());
            }
        });
        // The lambda keeps client-only code from loading on a dedicated server.
        registrar.playToClient(ClawStatePayload.TYPE, ClawStatePayload.CODEC,
                (payload, ctx) -> ClientHooks.onClawState(payload));
    }

    private ModNetwork() {}
}
