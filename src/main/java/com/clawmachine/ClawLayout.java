package com.clawmachine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Geometry of the 2x2x2 machine, shared by the server (game logic) and the client (rendering).
 *
 * <p>"Local" coordinates are in blocks, measured inside the machine as seen by a player standing in
 * front of it: x goes left to right (0..2), y goes up (0..2) and z goes from the back (0) to the
 * front face (2). The master block is the front-left-bottom block of the machine.
 */
public final class ClawLayout {
    public static final int PRIZE_SLOTS = 15;
    public static final int EARNINGS_SLOTS = 9;

    public static final float FLOOR_Y = 0.75f;
    public static final float CAPSULE_R = 0.17f;
    public static final float CAPSULE_Y = FLOOR_Y + CAPSULE_R;
    /** Claw head height when parked at the top. */
    public static final float CLAW_TOP_Y = 1.52f;
    /** Distance from the claw head center down to the bottom of the head. */
    public static final float HEAD_BOTTOM = 0.02f;
    /** Length of a prong. */
    public static final float PRONG_LEN = 0.22f;
    /** Claw head height when its prongs close around a capsule on the floor. */
    public static final float GRAB_Y = CAPSULE_Y + CAPSULE_R + HEAD_BOTTOM;
    /** Claw head height when the prongs touch the floor. */
    public static final float FLOOR_STOP_Y = FLOOR_Y + HEAD_BOTTOM + PRONG_LEN;

    public static final float MIN_XZ = 0.25f, MAX_XZ = 1.75f;
    /** The claw parks above the prize chute in the front-left corner. */
    public static final float HOME_X = 0.325f, HOME_Z = 1.675f;
    public static final float CHUTE_X0 = 0.1f, CHUTE_X1 = 0.55f, CHUTE_Z0 = 1.45f, CHUTE_Z1 = 1.9f;

    /** Within this horizontal distance of a capsule's center the claw gets the full grab chance. */
    public static final float PERFECT_RANGE = 0.06f;

    /** Muted pastel capsule colors (RGB). */
    public static final int[] CAPSULE_COLORS = {0xA8D8C4, 0x9CC4E4, 0xF2BCCB, 0xF0E2A0, 0xC6B8E0, 0xF4C9A8};

    private static final float CELL = 0.45f;
    private static final float[][] CAPSULE_POS = new float[PRIZE_SLOTS][2];

    static {
        // 4x4 grid over the floor; the front-left cell is the prize chute.
        int i = 0;
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                if (col == 0 && row == 3) continue;
                float jx = (((i * 37) % 7) - 3) * 0.012f;
                float jz = (((i * 53) % 7) - 3) * 0.012f;
                CAPSULE_POS[i][0] = 0.1f + CELL * col + CELL / 2f + jx;
                CAPSULE_POS[i][1] = 0.1f + CELL * row + CELL / 2f + jz;
                i++;
            }
        }
    }

    public static float capsuleX(int slot) {
        return CAPSULE_POS[slot][0];
    }

    public static float capsuleZ(int slot) {
        return CAPSULE_POS[slot][1];
    }

    public static int capsuleColor(BlockPos master, int slot) {
        int seed = (int) (master.asLong() ^ (master.asLong() >>> 32));
        return CAPSULE_COLORS[Math.floorMod(slot * 5 + seed, CAPSULE_COLORS.length)];
    }

    // ---- multiblock -------------------------------------------------------

    /** The viewer's right when standing in front of a machine facing {@code facing}. */
    public static Direction right(Direction facing) {
        return facing.getCounterClockWise();
    }

    /** Part index bits: 1 = right column, 2 = upper layer, 4 = back row. Part 0 is the master. */
    public static BlockPos partPos(BlockPos master, Direction facing, int part) {
        return master.relative(right(facing), part & 1).above((part >> 1) & 1).relative(facing.getOpposite(), (part >> 2) & 1);
    }

    public static BlockPos masterPos(BlockPos pos, Direction facing, int part) {
        return pos.relative(right(facing), -(part & 1)).below((part >> 1) & 1).relative(facing.getOpposite(), -((part >> 2) & 1));
    }

    /** World position of the center of the machine's 2x2 footprint, at the master's floor level. */
    public static Vec3 footprintCenter(BlockPos master, Direction facing) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        for (int p = 0; p < 8; p++) {
            BlockPos q = partPos(master, facing, p);
            minX = Math.min(minX, q.getX());
            minZ = Math.min(minZ, q.getZ());
        }
        return new Vec3(minX + 1, master.getY(), minZ + 1);
    }

    /** Converts local machine coordinates to a world position. Must match the renderer's transform. */
    public static Vec3 localToWorld(BlockPos master, Direction facing, double x, double y, double z) {
        Vec3 c = footprintCenter(master, facing);
        double a = Math.toRadians(-facing.toYRot());
        double dx = x - 1, dz = z - 1;
        double wx = dx * Math.cos(a) + dz * Math.sin(a);
        double wz = -dx * Math.sin(a) + dz * Math.cos(a);
        return new Vec3(c.x + wx, c.y + y, c.z + wz);
    }

    private ClawLayout() {}
}
