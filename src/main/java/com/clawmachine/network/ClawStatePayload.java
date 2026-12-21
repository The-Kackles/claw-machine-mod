package com.clawmachine.network;

import com.clawmachine.ClawLayout;
import com.clawmachine.ClawMachineMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server -> nearby clients: where the claw is and where each capsule is. It never says what is inside
 * a capsule. {@code mask} lists the capsules in the machine; {@code changed} lists those whose position
 * is included in {@code positions} (x, y, z per slot). Capsules that did not move are left out, so a
 * resting machine sends almost nothing.
 */
public record ClawStatePayload(BlockPos pos, int phase, float x, float y, float z, float grip, int held, int theme,
                               long mask, long changed, float[] positions) implements CustomPacketPayload {
    public static final Type<ClawStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ClawMachineMod.MODID, "state"));

    private static final int N = ClawLayout.PRIZE_SLOTS;
    /** Capsule positions travel as shorts in 1/8000ths of a block (local coordinates stay within 0..2). */
    private static final float SCALE = 8000f;

    public static short quantize(float v) {
        return (short) Math.round(Math.max(-4f, Math.min(4f, v)) * SCALE);
    }

    public static final StreamCodec<ByteBuf, ClawStatePayload> CODEC = new StreamCodec<>() {
        @Override
        public ClawStatePayload decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            int phase = buf.readByte();
            float x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat(), grip = buf.readFloat();
            int held = buf.readByte();
            int theme = buf.readByte();
            long mask = buf.readLong();
            long changed = buf.readLong() & mask;
            float[] p = new float[N * 3];
            for (int i = 0; i < N; i++) {
                if ((changed & (1L << i)) == 0) continue;
                for (int k = 0; k < 3; k++) p[i * 3 + k] = buf.readShort() / SCALE;
            }
            return new ClawStatePayload(pos, phase, x, y, z, grip, held, theme, mask, changed, p);
        }

        @Override
        public void encode(ByteBuf buf, ClawStatePayload s) {
            BlockPos.STREAM_CODEC.encode(buf, s.pos());
            buf.writeByte(s.phase());
            buf.writeFloat(s.x());
            buf.writeFloat(s.y());
            buf.writeFloat(s.z());
            buf.writeFloat(s.grip());
            buf.writeByte(s.held());
            buf.writeByte(s.theme());
            long changed = s.changed() & s.mask();
            buf.writeLong(s.mask());
            buf.writeLong(changed);
            for (int i = 0; i < N; i++) {
                if ((changed & (1L << i)) == 0) continue;
                for (int k = 0; k < 3; k++) buf.writeShort(quantize(s.positions()[i * 3 + k]));
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
