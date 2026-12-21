package com.clawmachine.network;

import com.clawmachine.ClawMachineMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server -> nearby clients: where the claw is and which capsule slots are filled. It never says what
 * is inside a capsule.
 */
public record ClawStatePayload(BlockPos pos, int phase, float x, float y, float z, float grip, int carried, int mask)
        implements CustomPacketPayload {
    public static final Type<ClawStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ClawMachineMod.MODID, "state"));

    public static final StreamCodec<ByteBuf, ClawStatePayload> CODEC = new StreamCodec<>() {
        @Override
        public ClawStatePayload decode(ByteBuf buf) {
            return new ClawStatePayload(BlockPos.STREAM_CODEC.decode(buf), buf.readByte(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(), buf.readInt());
        }

        @Override
        public void encode(ByteBuf buf, ClawStatePayload p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos());
            buf.writeByte(p.phase());
            buf.writeFloat(p.x());
            buf.writeFloat(p.y());
            buf.writeFloat(p.z());
            buf.writeFloat(p.grip());
            buf.writeByte(p.carried());
            buf.writeInt(p.mask());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
