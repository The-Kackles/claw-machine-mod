package com.clawmachine.client;

import com.clawmachine.block.ClawMachineBlockEntity;
import com.clawmachine.network.ClawStatePayload;
import net.minecraft.client.Minecraft;

public final class ClientHooks {
    public static void onClawState(ClawStatePayload payload) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getBlockEntity(payload.pos()) instanceof ClawMachineBlockEntity be) {
            be.applyState(payload);
        }
    }

    private ClientHooks() {}
}
