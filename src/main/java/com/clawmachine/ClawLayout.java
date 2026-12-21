package com.clawmachine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Geometry of the 2x2x2 machine, shared by the server (game logic and capsule physics) and the client
 * (rendering).
 *
 * <p>"Local" coordinates are in blocks, measured inside the machine as seen by a player standing in
 * front of it: x goes left to right (0..2), y goes up (0..2) and z goes from the back (0) to the
 * front face (2). The master block is the front-left-bottom block of the machine.
 */
public final class ClawLayout {
    public static final int PRIZE_SLOTS = 54;
    /** The setup screen shows the prize slots one page at a time. */
    public static final int PAGE_SIZE = 27;
    public static final int EARNINGS_SLOTS = 9;

    // ---- play field --------------------------------------------------------

    public static final float FLOOR_Y = 0.75f;
    /** Inside faces of the glass case (capsules can't pass these). */
    public static final float WALL_MIN = 0.06f, WALL_MAX = 1.94f;
    /** Underside of the ceiling. */
    public static final float CEILING_Y = 1.76f;

    /** The prize chute: an open hole in the front-left corner of the floor. */
    public static final float CHUTE_X0 = WALL_MIN, CHUTE_X1 = 0.56f, CHUTE_Z0 = 1.44f, CHUTE_Z1 = WALL_MAX;
    /** Height of the acrylic guard around the chute, above the floor. */
    public static final float CHUTE_GUARD_H = 0.28f;
    public static final float CHUTE_GUARD_T = 0.02f;
    /** Bottom of the chute shaft, inside the cabinet. A capsule that reaches it has been won. */
    public static final float SHAFT_BOTTOM_Y = 0.42f;

    public static final float CAPSULE_R = 0.14f;

    // ---- claw ----------------------------------------------------------------

    /** Claw head height when parked at the top. */
    public static final float CLAW_TOP_Y = 1.53f;
    /** Distance from the claw head center down to the prong hinges. */
    public static final float HEAD_BOTTOM = 0.02f;
    /** Length of a prong (both segments). */
    public static final float PRONG_LEN = 0.3f;
    /** Share of the prong length taken by the upper segment; the rest curls inward below the elbow. */
    public static final float PRONG_SPLIT = 0.55f;
    /** How far the lower segment bends inward at the elbow, in degrees. */
    public static final float PRONG_BEND_DEG = 70f;
    /** Horizontal distance from the claw's center line to each prong hinge. */
    public static final float PRONG_HINGE = 0.07f;
    /** Radius of the claw head (its flat underside). */
    public static final float HEAD_R = 0.078f;
    /** Upper-segment angle from vertical, fully open and fully closed (empty). */
    public static final float PRONG_OPEN_DEG = 60f, PRONG_CLOSED_DEG = 20f;
    /**
     * Grip at which the prongs rest snugly around a held capsule (the upper segment at ~44 degrees,
     * the curled tips under the capsule). Worked out so the prongs touch the capsule without passing
     * through it.
     */
    public static final float HOLD_GRIP = 0.4f;
    /** A held capsule hangs this far below the bottom of the claw head (center = head bottom - R - gap). */
    public static final float HOLD_GAP = 0.01f;
    /** Grip at which the closing prongs check for a capsule between them. */
    public static final float TAKE_GRIP = 0.3f;

    public static final float MIN_XZ = 0.2f, MAX_XZ = 1.8f;
    /** The claw parks above the prize chute. */
    public static final float HOME_X = (CHUTE_X0 + CHUTE_X1) / 2f, HOME_Z = (CHUTE_Z0 + CHUTE_Z1) / 2f;

    /** Within this horizontal distance of a capsule's center the claw gets the full grab chance. */
    public static final float PERFECT_RANGE = 0.05f;

    /** Muted pastel capsule colors (RGB). */
    public static final int[] CAPSULE_COLORS = {0xA8D8C4, 0x9CC4E4, 0xF2BCCB, 0xF0E2A0, 0xC6B8E0, 0xF4C9A8, 0xB9DDE8};

    public static int capsuleColor(BlockPos master, int slot) {
        int seed = (int) (master.asLong() ^ (master.asLong() >>> 32));
        return CAPSULE_COLORS[Math.floorMod(slot * 5 + seed, CAPSULE_COLORS.length)];
    }

    /** Prong angle (degrees from vertical) for a grip of 0 (open) to 1 (closed). */
    public static float prongAngle(float grip) {
        return PRONG_OPEN_DEG + (PRONG_CLOSED_DEG - PRONG_OPEN_DEG) * grip;
    }

    /**
     * Offsets of prong {@code k}'s elbow and tip from the head center, in local machine axes, written
     * into {@code out} as {elbowX, elbowY, elbowZ, tipX, tipY, tipZ}. Shared by the physics and the
     * renderer so what you see is what collides.
     */
    public static void prongPoints(int k, float grip, float[] out) {
        float a = (float) Math.toRadians(prongAngle(grip));
        float b = a - (float) Math.toRadians(PRONG_BEND_DEG);
        float th = (float) Math.toRadians(k * 120f + 30f);
        float upper = PRONG_LEN * PRONG_SPLIT, lower = PRONG_LEN - upper;
        float er = PRONG_HINGE + upper * (float) Math.sin(a);
        float ey = -HEAD_BOTTOM - upper * (float) Math.cos(a);
        float tr = er + lower * (float) Math.sin(b);
        float ty = ey - lower * (float) Math.cos(b);
        float s = (float) Math.sin(th), c = (float) Math.cos(th);
        out[0] = er * s;
        out[1] = ey;
        out[2] = er * c;
        out[3] = tr * s;
        out[4] = ty;
        out[5] = tr * c;
    }

    /** True if a point (x, z) is over the chute hole. */
    public static boolean overChute(float x, float z) {
        return x < CHUTE_X1 && z > CHUTE_Z0;
    }

    // ---- multiblock ----------------------------------------------------------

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

    // ---- mini machine ----------------------------------------------------------
    //
    // The mini machine is 2 wide, 2 high and 1 deep: the front half of the full machine. It uses the
    // same local coordinates; its back glass simply sits at z = 1 instead of z = 0.

    /** Inside face of the mini machine's back glass. */
    public static final float MINI_BACK_Z = 1.02f;
    /** Closest the claw can get to the mini machine's back glass. */
    public static final float MINI_MIN_Z = 1.16f;
    /** The mini machine holds one page of capsules: more would bury the claw. */
    public static final int MINI_CAPACITY = PAGE_SIZE;

    /** Number of blocks: 8 for the full machine, 4 (parts 0-3, the front row) for the mini. */
    public static int parts(boolean mini) {
        return mini ? 4 : 8;
    }

    public static float backZ(boolean mini) {
        return mini ? MINI_BACK_Z : WALL_MIN;
    }

    public static float minClawZ(boolean mini) {
        return mini ? MINI_MIN_Z : MIN_XZ;
    }

    public static int capacity(boolean mini) {
        return mini ? MINI_CAPACITY : PRIZE_SLOTS;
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
