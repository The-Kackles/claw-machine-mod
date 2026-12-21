package com.clawmachine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;

/**
 * A small rigid-sphere simulation of the capsules inside the machine, run on the server. Capsules fall
 * under gravity, bounce off and roll against each other, the floor, the glass and the chute guard, and
 * get pushed around by the claw. The capsule the claw is holding is "kinematic": it follows the claw
 * instead of the simulation, but still shoves the others out of the way.
 *
 * <p>Units are blocks (local machine coordinates, see {@link ClawLayout}) and ticks.
 */
public final class CapsulePhysics {
    public static final int N = ClawLayout.PRIZE_SLOTS;
    private static final float R = ClawLayout.CAPSULE_R;

    /** Radius of the flat underside of the claw head. */
    public static final float HEAD_R = 0.062f;
    private static final int SUBSTEPS = 4;
    private static final int ITERATIONS = 2;
    private static final float GRAVITY = 0.04f;
    private static final float BOUNCE_BALL = 0.3f;
    private static final float BOUNCE_WALL = 0.25f;
    /** Horizontal speed kept per substep while resting on something (rolling resistance). */
    private static final float ROLL_KEEP = 0.95f;
    private static final float MAX_SPEED = 0.4f;
    private static final float SLEEP_SPEED = 0.004f;
    private static final int SLEEP_TICKS = 15;

    /** Static solids as {minX, minY, minZ, maxX, maxY, maxZ}: the floor around the chute and the chute guard. */
    private static final float[][] SOLIDS = {
            {0, ClawLayout.FLOOR_Y - 0.1f, 0, 2, ClawLayout.FLOOR_Y, ClawLayout.CHUTE_Z0},
            {ClawLayout.CHUTE_X1, ClawLayout.FLOOR_Y - 0.1f, ClawLayout.CHUTE_Z0, 2, ClawLayout.FLOOR_Y, 2},
            {ClawLayout.CHUTE_X1, ClawLayout.SHAFT_BOTTOM_Y, ClawLayout.CHUTE_Z0 - ClawLayout.CHUTE_GUARD_T,
                    ClawLayout.CHUTE_X1 + ClawLayout.CHUTE_GUARD_T, ClawLayout.FLOOR_Y + ClawLayout.CHUTE_GUARD_H, 2},
            {0, ClawLayout.SHAFT_BOTTOM_Y, ClawLayout.CHUTE_Z0 - ClawLayout.CHUTE_GUARD_T,
                    ClawLayout.CHUTE_X1 + ClawLayout.CHUTE_GUARD_T, ClawLayout.FLOOR_Y + ClawLayout.CHUTE_GUARD_H, ClawLayout.CHUTE_Z0},
    };

    public final float[] x = new float[N], y = new float[N], z = new float[N];
    public final float[] vx = new float[N], vy = new float[N], vz = new float[N];
    public final boolean[] present = new boolean[N];
    /** Index of the capsule held by the claw, or -1. */
    public int held = -1;

    private boolean awake = true;
    private int stillTicks;
    private final boolean[] resting = new boolean[N];

    // The claw, as set by the block entity before each step.
    private boolean clawSolid;
    private float clawX, clawY, clawZ, clawVX, clawVY, clawVZ;
    private final float[][] prongPts = new float[6][3];

    public interface Listener {
        /** A capsule dropped to the bottom of the prize chute. It is no longer present. */
        void onCollected(int slot);

        /** A capsule hit something hard enough to be heard. */
        void onClack(float strength);
    }

    public boolean isAwake() {
        return awake;
    }

    public void wake() {
        awake = true;
        stillTicks = 0;
    }

    /** Drops a new capsule in from near the ceiling, somewhere over the play field. */
    public void spawn(int i, RandomSource rnd) {
        float px, pz;
        do {
            px = ClawLayout.WALL_MIN + R + rnd.nextFloat() * (ClawLayout.WALL_MAX - ClawLayout.WALL_MIN - 2 * R);
            pz = ClawLayout.WALL_MIN + R + rnd.nextFloat() * (ClawLayout.WALL_MAX - ClawLayout.WALL_MIN - 2 * R);
        } while (px < ClawLayout.CHUTE_X1 + R + 0.03f && pz > ClawLayout.CHUTE_Z0 - R - 0.03f);
        place(i, px, 1.2f + rnd.nextFloat() * 0.35f, pz);
        vx[i] = (rnd.nextFloat() - 0.5f) * 0.04f;
        vz[i] = (rnd.nextFloat() - 0.5f) * 0.04f;
    }

    public void place(int i, float px, float py, float pz) {
        present[i] = true;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        vx[i] = vy[i] = vz[i] = 0;
        wake();
    }

    public void remove(int i) {
        present[i] = false;
        if (held == i) held = -1;
        wake();
    }

    /** Lets go of the held capsule; it keeps the claw's velocity. */
    public void release() {
        if (held >= 0) {
            vx[held] = clawVX;
            vy[held] = clawVY;
            vz[held] = clawVZ;
            held = -1;
            wake();
        }
    }

    /**
     * Updates the claw collider. {@code solid} is false while the claw is parked at the top, out of reach.
     * Prong points must be computed from the same geometry the renderer uses.
     */
    public void setClaw(boolean solid, float cx, float cy, float cz, float vcx, float vcy, float vcz, float grip) {
        boolean moved = vcx != 0 || vcy != 0 || vcz != 0 || clawSolid != solid;
        clawSolid = solid;
        clawX = cx;
        clawY = cy;
        clawZ = cz;
        clawVX = vcx;
        clawVY = vcy;
        clawVZ = vcz;
        float a = (float) Math.toRadians(ClawLayout.prongAngle(grip));
        for (int k = 0; k < 3; k++) {
            float th = (float) Math.toRadians(k * 120f + 30f);
            for (int h = 0; h < 2; h++) {
                float len = ClawLayout.PRONG_LEN * (h == 0 ? 1f : 0.55f);
                float r = ClawLayout.PRONG_HINGE + len * (float) Math.sin(a);
                float[] p = prongPts[k * 2 + h];
                p[0] = cx + r * (float) Math.sin(th);
                p[1] = cy - ClawLayout.HEAD_BOTTOM - len * (float) Math.cos(a);
                p[2] = cz + r * (float) Math.cos(th);
            }
        }
        if (moved && solid) wake();
    }

    /** World position (local coords) of the tip of prong {@code k} (0..2), as last set by {@link #setClaw}. */
    public float[] prongTip(int k) {
        return prongPts[k * 2];
    }

    /** Moves the held capsule to where the claw holds it, easing in over a few ticks. */
    public void carry(float tx, float ty, float tz, float ease) {
        if (held < 0) return;
        x[held] += (tx - x[held]) * ease;
        y[held] += (ty - y[held]) * ease;
        z[held] += (tz - z[held]) * ease;
        vx[held] = clawVX;
        vy[held] = clawVY;
        vz[held] = clawVZ;
    }

    public void tick(Listener listener) {
        if (!awake) return;
        float dt = 1f / SUBSTEPS;
        float maxSpeed = 0;
        float loudest = 0;
        for (int s = 0; s < SUBSTEPS; s++) {
            for (int i = 0; i < N; i++) {
                if (!present[i] || i == held) continue;
                vy[i] -= GRAVITY * dt;
                float sp = (float) Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i]);
                if (sp > MAX_SPEED) {
                    float k = MAX_SPEED / sp;
                    vx[i] *= k;
                    vy[i] *= k;
                    vz[i] *= k;
                }
                x[i] += vx[i] * dt;
                y[i] += vy[i] * dt;
                z[i] += vz[i] * dt;
                resting[i] = false;
            }
            for (int it = 0; it < ITERATIONS; it++) {
                for (int i = 0; i < N; i++) {
                    if (!present[i]) continue;
                    for (int j = i + 1; j < N; j++) {
                        if (present[j]) loudest = Math.max(loudest, collidePair(i, j));
                    }
                    if (i == held) continue;
                    if (clawSolid) collideClaw(i);
                    loudest = Math.max(loudest, collideStatic(i));
                }
            }
            for (int i = 0; i < N; i++) {
                if (!present[i] || i == held) continue;
                if (resting[i]) {
                    vx[i] *= ROLL_KEEP;
                    vz[i] *= ROLL_KEEP;
                }
                if (y[i] < ClawLayout.SHAFT_BOTTOM_Y + R) {
                    present[i] = false;
                    listener.onCollected(i);
                }
            }
        }
        for (int i = 0; i < N; i++) {
            if (!present[i] || i == held) continue;
            float sp = Math.abs(vx[i]) + Math.abs(vy[i]) + Math.abs(vz[i]);
            maxSpeed = Math.max(maxSpeed, sp);
            // A capsule that has nearly stopped settles completely instead of jittering forever.
            if (resting[i] && sp < SLEEP_SPEED) vx[i] = vy[i] = vz[i] = 0;
        }
        if (loudest > 0.05f) listener.onClack(Math.min(1f, loudest * 4f));
        if (maxSpeed < SLEEP_SPEED && held < 0) {
            if (++stillTicks >= SLEEP_TICKS) awake = false;
        } else {
            stillTicks = 0;
        }
    }

    /** Returns the impact speed, for sounds. */
    private float collidePair(int i, int j) {
        float dx = x[j] - x[i], dy = y[j] - y[i], dz = z[j] - z[i];
        float d2 = dx * dx + dy * dy + dz * dz;
        float min = 2 * R;
        if (d2 >= min * min || d2 < 1e-10f) return 0;
        float d = (float) Math.sqrt(d2);
        float nx = dx / d, ny = dy / d, nz = dz / d;
        float pen = min - d;
        boolean iFixed = i == held, jFixed = j == held;
        if (iFixed && jFixed) return 0;
        float wi = iFixed ? 0 : (jFixed ? 1 : 0.5f), wj = 1 - wi;
        x[i] -= nx * pen * wi;
        y[i] -= ny * pen * wi;
        z[i] -= nz * pen * wi;
        x[j] += nx * pen * wj;
        y[j] += ny * pen * wj;
        z[j] += nz * pen * wj;
        if (ny > 0.5f) resting[j] = true;
        if (ny < -0.5f) resting[i] = true;

        float rel = (vx[j] - vx[i]) * nx + (vy[j] - vy[i]) * ny + (vz[j] - vz[i]) * nz;
        if (rel >= 0) return 0;
        float imp = -(1 + BOUNCE_BALL) * rel;
        vx[i] -= nx * imp * wi;
        vy[i] -= ny * imp * wi;
        vz[i] -= nz * imp * wi;
        vx[j] += nx * imp * wj;
        vy[j] += ny * imp * wj;
        vz[j] += nz * imp * wj;
        return -rel;
    }

    private float collideStatic(int i) {
        float impact = 0;
        // glass walls and ceiling
        if (x[i] < ClawLayout.WALL_MIN + R) { x[i] = ClawLayout.WALL_MIN + R; impact = Math.max(impact, bounce(i, 1, 0, 0)); }
        if (x[i] > ClawLayout.WALL_MAX - R) { x[i] = ClawLayout.WALL_MAX - R; impact = Math.max(impact, bounce(i, -1, 0, 0)); }
        if (z[i] < ClawLayout.WALL_MIN + R) { z[i] = ClawLayout.WALL_MIN + R; impact = Math.max(impact, bounce(i, 0, 0, 1)); }
        if (z[i] > ClawLayout.WALL_MAX - R) { z[i] = ClawLayout.WALL_MAX - R; impact = Math.max(impact, bounce(i, 0, 0, -1)); }
        if (y[i] > ClawLayout.CEILING_Y - R) { y[i] = ClawLayout.CEILING_Y - R; impact = Math.max(impact, bounce(i, 0, -1, 0)); }
        for (float[] b : SOLIDS) {
            float qx = clamp(x[i], b[0], b[3]), qy = clamp(y[i], b[1], b[4]), qz = clamp(z[i], b[2], b[5]);
            float dx = x[i] - qx, dy = y[i] - qy, dz = z[i] - qz;
            float d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= R * R) continue;
            float nx, ny, nz, pen;
            if (d2 > 1e-10f) {
                float d = (float) Math.sqrt(d2);
                nx = dx / d;
                ny = dy / d;
                nz = dz / d;
                pen = R - d;
            } else { // center inside the box: push out the top
                nx = 0;
                ny = 1;
                nz = 0;
                pen = b[4] - y[i] + R;
            }
            x[i] += nx * pen;
            y[i] += ny * pen;
            z[i] += nz * pen;
            impact = Math.max(impact, bounce(i, nx, ny, nz));
        }
        return impact;
    }

    private float bounce(int i, float nx, float ny, float nz) {
        if (ny > 0.5f) resting[i] = true;
        float vn = vx[i] * nx + vy[i] * ny + vz[i] * nz;
        if (vn >= 0) return 0;
        float k = (1 + BOUNCE_WALL) * vn;
        vx[i] -= k * nx;
        vy[i] -= k * ny;
        vz[i] -= k * nz;
        return -vn;
    }

    /** The claw head and prongs are moved by the game, not by physics: they push capsules aside. */
    private void collideClaw(int i) {
        // A capsule already cradled inside the claw is left alone; the game decides whether it's held.
        if (inCage(i, clawX, clawY, clawZ)) return;
        pushFrom(i, clawX, clawY + 0.045f, clawZ, 0.06f);
        for (float[] p : prongPts) pushFrom(i, p[0], p[1], p[2], 0.022f);
    }

    private void pushFrom(int i, float px, float py, float pz, float radius) {
        float dx = x[i] - px, dy = y[i] - py, dz = z[i] - pz;
        float min = R + radius;
        float d2 = dx * dx + dy * dy + dz * dz;
        if (d2 >= min * min) return;
        float d = (float) Math.sqrt(d2);
        float nx, ny, nz;
        if (d < 1e-5f) { nx = 0; ny = -1; nz = 0; d = 0; } else { nx = dx / d; ny = dy / d; nz = dz / d; }
        float pen = min - d;
        x[i] += nx * pen;
        y[i] += ny * pen;
        z[i] += nz * pen;
        float rel = (vx[i] - clawVX) * nx + (vy[i] - clawVY) * ny + (vz[i] - clawVZ) * nz;
        if (rel < 0) {
            float k = (1 + BOUNCE_WALL) * rel;
            vx[i] -= k * nx;
            vy[i] -= k * ny;
            vz[i] -= k * nz;
        }
        if (ny > 0.5f) resting[i] = true;
    }

    /** True if the claw, with its head at height {@code cy}, would hit the floor, the guard or a capsule. */
    public boolean clawBlockedAt(float cx, float cy, float cz, float grip) {
        float headBottom = cy - ClawLayout.HEAD_BOTTOM;
        float a = (float) Math.toRadians(ClawLayout.prongAngle(grip));
        float r = ClawLayout.PRONG_HINGE + ClawLayout.PRONG_LEN * (float) Math.sin(a);
        float tipY = headBottom - ClawLayout.PRONG_LEN * (float) Math.cos(a);
        for (int k = 0; k < 3; k++) {
            float th = (float) Math.toRadians(k * 120f + 30f);
            float tx = cx + r * (float) Math.sin(th), tz = cz + r * (float) Math.cos(th);
            if (inSolid(tx, tipY, tz, 0.01f)) return true;
            for (int i = 0; i < N; i++) {
                if (!present[i] || i == held) continue;
                // a prong landing on top of a capsule
                float hd = (float) Math.hypot(x[i] - tx, z[i] - tz);
                if (hd < R * 0.55f && tipY < y[i] + R * 0.85f && tipY > y[i]) return true;
            }
        }
        for (int i = 0; i < N; i++) {
            if (!present[i] || i == held) continue;
            // the head coming down on a capsule
            // the flat bottom of the head (radius HEAD_R) coming down on a capsule
            float hd = (float) Math.hypot(x[i] - cx, z[i] - cz);
            float edge = Math.max(0, hd - HEAD_R);
            if (edge < R && headBottom < y[i] + (float) Math.sqrt(R * R - edge * edge)) return true;
        }
        return false;
    }

    /** Horizontal reach of the claw's cage: a capsule centered closer than this can be grabbed. */
    public static final float CAGE_R = 0.13f;

    private boolean inCage(int i, float cx, float cy, float cz) {
        float headBottom = cy - ClawLayout.HEAD_BOTTOM;
        float dx = x[i] - cx, dz = z[i] - cz;
        return dx * dx + dz * dz < CAGE_R * CAGE_R && y[i] > headBottom - R - 0.12f && y[i] < headBottom - R + 0.04f;
    }

    /** The capsule cradled between the prongs of a claw at (cx, cy, cz), or -1. */
    public int findGrabbable(float cx, float cy, float cz) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < N; i++) {
            if (!present[i] || !inCage(i, cx, cy, cz)) continue;
            float hd = (float) Math.hypot(x[i] - cx, z[i] - cz);
            if (hd < bestD) {
                bestD = hd;
                best = i;
            }
        }
        return best;
    }

    /** True if a point is inside (or within {@code margin} of) the floor or the chute guard. */
    public static boolean inSolid(float px, float py, float pz, float margin) {
        if (py < ClawLayout.FLOOR_Y + margin) return true;
        for (float[] b : SOLIDS) {
            if (px > b[0] - margin && px < b[3] + margin && py > b[1] - margin && py < b[4] + margin
                    && pz > b[2] - margin && pz < b[5] + margin) return true;
        }
        return false;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ---- save / load ---------------------------------------------------------

    public ListTag save() {
        ListTag list = new ListTag();
        for (int i = 0; i < N; i++) {
            list.add(FloatTag.valueOf(present[i] ? x[i] : -1));
            list.add(FloatTag.valueOf(y[i]));
            list.add(FloatTag.valueOf(z[i]));
        }
        return list;
    }

    /** Loads saved positions. Returns false if there was nothing usable saved. */
    public boolean load(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_LIST)) return false;
        ListTag list = tag.getList(key, Tag.TAG_FLOAT);
        if (list.size() != N * 3) return false;
        for (int i = 0; i < N; i++) {
            float px = list.getFloat(i * 3);
            present[i] = px >= 0;
            x[i] = px;
            y[i] = list.getFloat(i * 3 + 1);
            z[i] = list.getFloat(i * 3 + 2);
            vx[i] = vy[i] = vz[i] = 0;
        }
        held = -1;
        wake();
        return true;
    }
}
