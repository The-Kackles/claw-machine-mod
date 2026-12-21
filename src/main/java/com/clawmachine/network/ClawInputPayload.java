package com.clawmachine.network;

import com.clawmachine.ClawMachineMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client -> server: the joystick state. {@code dx} is -1 left / +1 right, {@code dz} is +1 away from the
 * player / -1 toward them. {@code drop} is true on the tick the drop button was pressed.
 */
public record ClawInputPayload(int containerId, int dx, int dz, boolean drop) implements CustomPacketPayload {
    public static final Type<ClawInputPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ClawMachineMod.MODID, "input"));
    public static final StreamCodec<ByteBuf, ClawInputPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ClawInputPayload::containerId,
            ByteBufCodecs.VAR_INT, ClawInputPayload::dx,
            ByteBufCodecs.VAR_INT, ClawInputPayload::dz,
            ByteBufCodecs.BOOL, ClawInputPayload::drop,
            ClawInputPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
