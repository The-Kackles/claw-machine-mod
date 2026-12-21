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

    private static final float HEAD_R = ClawLayout.HEAD_R;
    /** Tangential speed kept per contact between two capsules: lets them rest in the hollows of a pile. */
    private static final float BALL_FRICTION = 0.8f;
    private static final int SUBSTEPS = 4;
    private static final int ITERATIONS = 2;
    private static final float GRAVITY = 0.04f;
    private static final float BOUNCE_BALL = 0.3f;
    private static final float BOUNCE_WALL = 0.25f;
    /** Impacts slower than this don't bounce at all. */
    private static final float BOUNCE_MIN = 0.03f;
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

    /** Index in {@link #SOLIDS} of the first chute guard wall. */
    private static final int GUARD_START = 2;

    public final float[] x = new float[N], y = new float[N], z = new float[N];
    public final float[] vx = new float[N], vy = new float[N], vz = new float[N];
    public final boolean[] present = new boolean[N];
    /** Inside face of the back glass. The slim machine is one block deep, so its back is at z = 1. */
    public float backZ = ClawLayout.WALL_MIN;
    /** Index of the capsule held by the claw, or -1. */
    public int held = -1;

    private boolean awake = true;
    private int stillTicks;
    private final boolean[] resting = new boolean[N];
    private final float[] lastX = new float[N], lastY = new float[N], lastZ = new float[N];
    /** Set for a capsule the claw let go of over the chute: only those may fall in. */
    private final boolean[] dropping = new boolean[N];

    // The claw, as set by the block entity before each step.
    private boolean clawSolid;
    private float clawX, clawY, clawZ, clawVX, clawVY, clawVZ;
    private final float[][] prongPts = new float[9][3];
    private final float[] scratch = new float[6];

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
            pz = backZ + R + rnd.nextFloat() * (ClawLayout.WALL_MAX - backZ - 2 * R);
        } while (px < ClawLayout.CHUTE_X1 + R + 0.03f && pz > ClawLayout.CHUTE_Z0 - R - 0.03f);
        place(i, px, 1.2f + rnd.nextFloat() * 0.35f, pz);
        vx[i] = (rnd.nextFloat() - 0.5f) * 0.04f;
        vz[i] = (rnd.nextFloat() - 0.5f) * 0.04f;
    }

    public void place(int i, float px, float py, float pz) {
        present[i] = true;
        dropping[i] = false;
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
            dropping[held] = ClawLayout.overChute(x[held], z[held]);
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
        for (int k = 0; k < 3; k++) {
            ClawLayout.prongPoints(k, grip, scratch);
            float th = (float) Math.toRadians(k * 120f + 30f);
            float hx = ClawLayout.PRONG_HINGE * (float) Math.sin(th), hz = ClawLayout.PRONG_HINGE * (float) Math.cos(th);
            set(prongPts[k * 3], cx + (hx + scratch[0]) / 2, cy + (-ClawLayout.HEAD_BOTTOM + scratch[1]) / 2, cz + (hz + scratch[2]) / 2);
            set(prongPts[k * 3 + 1], cx + scratch[0], cy + scratch[1], cz + scratch[2]);
            set(prongPts[k * 3 + 2], cx + scratch[3], cy + scratch[4], cz + scratch[5]);
        }
        // Moving the claw only stirs the pile if it reaches down to the topmost capsule.
        if (moved && solid && !awake && reaches(cy)) wake();
    }

    private boolean reaches(float cy) {
        float lowest = cy - ClawLayout.HEAD_BOTTOM - ClawLayout.PRONG_LEN - 0.03f;
        for (int i = 0; i < N; i++) {
            if (present[i] && y[i] + R > lowest) return true;
        }
        return false;
    }

    private static void set(float[] p, float x, float y, float z) {
        p[0] = x;
        p[1] = y;
        p[2] = z;
    }

    private int carried = -1;
    private float carryOX, carryOY, carryOZ;

    /**
     * Moves the held capsule to where the claw holds it. The gap left when it was first caught closes over
     * a few ticks, but the capsule moves with the claw from the start, so it never trails behind.
     */
    public void carry(float tx, float ty, float tz, float ease) {
        if (held < 0) {
            carried = -1;
            return;
        }
        if (carried != held) {
            carried = held;
            carryOX = x[held] - tx;
            carryOY = y[held] - ty;
            carryOZ = z[held] - tz;
        }
        carryOX *= 1 - ease;
        carryOY *= 1 - ease;
        carryOZ *= 1 - ease;
        x[held] = tx + carryOX;
        y[held] = ty + carryOY;
        z[held] = tz + carryOZ;
        vx[held] = clawVX;
        vy[held] = clawVY;
        vz[held] = clawVZ;
    }

    public void tick(Listener listener) {
        if (!awake) return;
        float dt = 1f / SUBSTEPS;
        float maxSpeed = 0;
        float loudest = 0;
        for (int i = 0; i < N; i++) {
            lastX[i] = x[i];
            lastY[i] = y[i];
            lastZ[i] = z[i];
        }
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
            // Judge by how far it actually moved: a capsule wedged in the pile can keep a small velocity
            // that the contacts cancel every step without it going anywhere.
            float sp = Math.abs(x[i] - lastX[i]) + Math.abs(y[i] - lastY[i]) + Math.abs(z[i] - lastZ[i]);
            maxSpeed = Math.max(maxSpeed, sp);
            // A capsule that has nearly stopped settles completely instead of jittering forever.
            if (sp < SLEEP_SPEED) vx[i] = vy[i] = vz[i] = 0;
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
        float min = 2 * R;
        float dx = x[j] - x[i];
        if (dx >= min || dx <= -min) return 0; // cheap early out: most pairs are far apart
        float dz = z[j] - z[i];
        if (dz >= min || dz <= -min) return 0;
        float dy = y[j] - y[i];
        float d2 = dx * dx + dy * dy + dz * dz;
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

        float rvx = vx[j] - vx[i], rvy = vy[j] - vy[i], rvz = vz[j] - vz[i];
        float rel = rvx * nx + rvy * ny + rvz * nz;
        // Friction: damp the sliding part of the relative motion so stacked capsules stay put.
        float tx = rvx - rel * nx, ty = rvy - rel * ny, tz = rvz - rel * nz;
        float f = 1 - BALL_FRICTION;
        vx[i] += tx * f * wi;
        vy[i] += ty * f * wi;
        vz[i] += tz * f * wi;
        vx[j] -= tx * f * wj;
        vy[j] -= ty * f * wj;
        vz[j] -= tz * f * wj;
        if (rel >= 0) return 0;
        // Gentle contacts don't bounce, so a resting pile goes quiet instead of buzzing.
        float imp = -(1 + (rel < -BOUNCE_MIN ? BOUNCE_BALL : 0)) * rel;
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
        if (z[i] < backZ + R) { z[i] = backZ + R; impact = Math.max(impact, bounce(i, 0, 0, 1)); }
        if (z[i] > ClawLayout.WALL_MAX - R) { z[i] = ClawLayout.WALL_MAX - R; impact = Math.max(impact, bounce(i, 0, 0, -1)); }
        if (y[i] > ClawLayout.CEILING_Y - R) { y[i] = ClawLayout.CEILING_Y - R; impact = Math.max(impact, bounce(i, 0, -1, 0)); }
        for (int s = 0; s < SOLIDS.length; s++) {
            float[] b = SOLIDS[s];
            // The chute guard stands to the ceiling for capsules in the pile, so a tall pile can't spill a
            // free prize into the chute; only a capsule the claw dropped over the chute goes in.
            float top = s >= GUARD_START && !dropping[i] ? ClawLayout.CEILING_Y : b[4];
            float qx = clamp(x[i], b[0], b[3]), qy = clamp(y[i], b[1], top), qz = clamp(z[i], b[2], b[5]);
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
                pen = top - y[i] + R;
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
        float k = (1 + (vn < -BOUNCE_MIN ? BOUNCE_WALL : 0)) * vn;
        vx[i] -= k * nx;
        vy[i] -= k * ny;
        vz[i] -= k * nz;
        return -vn;
    }

    /** The claw head and prongs are moved by the game, not by physics: they push capsules aside. */
    private void collideClaw(int i) {
        // A capsule already cradled inside the claw is left alone; the game decides whether it's held.
        if (inCage(i, clawX, clawY, clawZ)) return;
        pushFromHead(i);
        for (float[] p : prongPts) pushFrom(i, p[0], p[1], p[2], 0.022f);
    }

    /** The head is a short upright cylinder: radius HEAD_R, from its flat underside up past the cable. */
    private void pushFromHead(int i) {
        float bottom = clawY - ClawLayout.HEAD_BOTTOM, top = clawY + 0.09f;
        float dx = x[i] - clawX, dz = z[i] - clawZ;
        float hd = (float) Math.sqrt(dx * dx + dz * dz);
        float qy = clamp(y[i], bottom, top);
        float qd = Math.min(hd, HEAD_R);
        float qx = hd > 1e-6f ? clawX + dx / hd * qd : clawX, qz = hd > 1e-6f ? clawZ + dz / hd * qd : clawZ;
        float ex = x[i] - qx, ey = y[i] - qy, ez = z[i] - qz;
        float d2 = ex * ex + ey * ey + ez * ez;
        if (d2 >= R * R) return;
        float d = (float) Math.sqrt(d2);
        float nx, ny, nz;
        if (d < 1e-6f) { nx = 0; ny = -1; nz = 0; } else { nx = ex / d; ny = ey / d; nz = ez / d; }
        float pen = R - d;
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
        float[] pts = scratch;
        for (int k = 0; k < 3; k++) {
            ClawLayout.prongPoints(k, grip, pts);
            for (int p = 0; p < 2; p++) {
                float px = cx + pts[p * 3], py = cy + pts[p * 3 + 1], pz = cz + pts[p * 3 + 2];
                if (inSolid(px, py, pz, 0.01f)) return true;
                for (int i = 0; i < N; i++) {
                    if (!present[i] || i == held) continue;
                    // A prong elbow or tip landing squarely on top of a capsule. A glancing touch doesn't
                    // count: the prong slides off the round side and pushes the capsule over instead.
                    float hx = x[i] - px, hz = z[i] - pz;
                    if (hx * hx + hz * hz < PRONG_REST * PRONG_REST && py < y[i] + R && py > y[i] + R * 0.6f) return true;
                }
            }
        }
        for (int i = 0; i < N; i++) {
            if (!present[i] || i == held) continue;
            // the flat bottom of the head coming down on a capsule
            float hd = (float) Math.hypot(x[i] - cx, z[i] - cz);
            float edge = Math.max(0, hd - HEAD_R);
            // Only a capsule mostly under the head stops it; one caught on the rim gets shoved aside.
            if (edge < R * 0.7f && headBottom < y[i] + (float) Math.sqrt(R * R - edge * edge)) return true;
        }
        return false;
    }

    /** Horizontal reach of the claw's cage: a capsule centered closer than this can be grabbed. */
    public static final float CAGE_R = 0.15f;
    /** How close to straight above a capsule's center a prong must come down to rest on it. */
    private static final float PRONG_REST = R * 0.35f;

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
