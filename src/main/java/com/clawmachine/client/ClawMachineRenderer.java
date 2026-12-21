package com.clawmachine.client;

import com.clawmachine.ClawLayout;
import com.clawmachine.ClawMachineMod;
import com.clawmachine.block.ClawMachineBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws the whole 2x2x2 machine in the style of a Japanese crane game: a white cabinet with pastel
 * trim, a lit marquee with chasing bulbs, a glass case, the gantry and claw, and the capsules wherever
 * the physics put them. Capsules are solid pastel balls, so nobody can see what's inside.
 */
public class ClawMachineRenderer implements BlockEntityRenderer<ClawMachineBlockEntity> {
    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.fromNamespaceAndPath(ClawMachineMod.MODID, "textures/entity/white.png");

    private static final int WHITE = 0xFFF6F6F2;
    private static final int OFF_WHITE = 0xFFE2E5E1;
    private static final int MINT = 0xFF9CCFB8;
    private static final int MINT_DARK = 0xFF7DB89F;
    private static final int SKY = 0xFF94BCD9;
    private static final int SAKURA = 0xFFF2BCCB;
    private static final int LAVENDER = 0xFFC6B8E0;
    private static final int LEMON = 0xFFF3E7A8;
    private static final int METAL = 0xFFCDD2D6;
    private static final int STEEL = 0xFF8D969C;
    private static final int DARK = 0xFF2F363B;
    private static final int SHAFT = 0xFF56636A;
    private static final int GLASS = 0x26D8EEF8;
    private static final int GLASS_SHINE = 0x30FFFFFF;
    private static final int ACRYLIC = 0x50E8F6FF;
    private static final int CAPSULE_BOTTOM = 0xFFF8F8F6;
    private static final int CAPSULE_SEAM = 0xFFB9C0C4;

    private static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;

    public ClawMachineRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    /** Trim colors: mint/sky for the normal machine, sakura/lavender for the admin machine. */
    private record Theme(int trim1, int trim2, int trim1Dark, int floorA, int floorB, int back) {
        static final Theme NORMAL = new Theme(MINT, SKY, MINT_DARK, 0xFFD9EEE5, 0xFFCDE7DC, 0xFFE3F0F7);
        static final Theme ADMIN = new Theme(SAKURA, LAVENDER, 0xFFDDA0B2, 0xFFF4E4EA, 0xFFEBD8E0, 0xFFEEE8F6);
    }

    @Override
    public void render(ClawMachineBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        Direction facing = be.facing();
        BlockPos master = be.getBlockPos();
        Vec3 c = ClawLayout.footprintCenter(master, facing);
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), 12), LightTexture.sky(packedLight));
        Theme theme = be.isAdmin() ? Theme.ADMIN : Theme.NORMAL;
        ClawMachineBlockEntity.ClientView v = be.view;
        float time = be.getLevel() == null ? 0 : (be.getLevel().getGameTime() % 24000L) + partialTick;

        pose.pushPose();
        pose.translate(c.x - master.getX(), 0, c.z - master.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-1, 0, -1);

        float x = Mth.lerp(partialTick, v.px, v.x);
        float y = Mth.lerp(partialTick, v.py, v.y);
        float z = Mth.lerp(partialTick, v.pz, v.z);
        float grip = Mth.lerp(partialTick, v.pGrip, v.grip);
        float sx = Mth.lerp(partialTick, v.pSwayX, v.swayX);
        float sz = Mth.lerp(partialTick, v.pSwayZ, v.swayZ);
        float flap = Mth.lerp(partialTick, v.pFlap, v.flap) / 18f;
        float stickX = Mth.clamp((v.x - v.px) * 25f, -1, 1), stickZ = Mth.clamp((v.z - v.pz) * 25f, -1, 1);

        VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE_TEX));
        Draw d = new Draw(pose, solid, light, packedOverlay);
        drawCabinet(d, theme, flap, stickX, stickZ);
        drawPlayField(d, theme);
        drawTop(d, theme, time);
        drawCapsules(d, v, master, partialTick, sx, sz);
        drawClaw(d, theme, x, y, z, grip, sx, sz);

        VertexConsumer glass = buffers.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        drawGlass(new Draw(pose, glass, light, packedOverlay));

        pose.popPose();
    }

    // ---- cabinet ---------------------------------------------------------------

    private static void drawCabinet(Draw d, Theme t, float flap, float stickX, float stickZ) {
        float top = 0.72f;
        float cx1 = ClawLayout.CHUTE_X1, cz0 = ClawLayout.CHUTE_Z0, sb = ClawLayout.SHAFT_BOTTOM_Y;
        // Lower body, built around the open prize-chute shaft in the front-left corner.
        d.box(0, 0.05f, 0, 2, top, cz0, WHITE);
        d.box(cx1, 0.05f, cz0, 2, top, 2, WHITE);
        d.box(0, 0.05f, cz0, cx1, sb, 2, WHITE);
        d.box(0, sb, cz0, ClawLayout.WALL_MIN, top, 2, WHITE);
        d.box(ClawLayout.WALL_MIN, sb, ClawLayout.WALL_MAX, cx1, top, 2, WHITE);
        d.box(ClawLayout.WALL_MIN, sb, cz0, cx1, sb + 0.004f, ClawLayout.WALL_MAX, SHAFT);
        d.box(ClawLayout.WALL_MIN, sb, cz0 - 0.002f, cx1, top, cz0 + 0.002f, SHAFT);
        d.box(cx1 - 0.002f, sb, cz0, cx1 + 0.002f, top, ClawLayout.WALL_MAX, SHAFT);

        // Base plinth and rounded-looking vertical edges.
        d.box(0.02f, 0, 0.02f, 1.98f, 0.05f, 1.98f, STEEL);
        d.box(-0.004f, 0.05f, -0.004f, 2.004f, 0.075f, 2.004f, t.trim1Dark);
        for (int i = 0; i < 4; i++) {
            float ex = (i & 1) == 0 ? -0.006f : 1.966f, ez = (i & 2) == 0 ? -0.006f : 1.966f;
            d.box(ex, 0.075f, ez, ex + 0.04f, top, ez + 0.04f, OFF_WHITE);
        }

        // Side decals: a rounded pastel panel with a row of capsules on each side.
        for (int side = 0; side < 2; side++) {
            float sx = side == 0 ? -0.004f : 2.004f, o = side == 0 ? -0.004f : 0.004f;
            d.sideBox(sx, 0.27f, 0.25f, 0.62f, 1.75f, o, t.trim2);
            d.sideBox(sx + o * 0.5f, 0.3f, 0.22f, 0.59f, 1.78f, o, t.trim2);
            d.sideBox(sx + o, 0.3f, 0.28f, 0.59f, 1.72f, o, 0xFFFFFFFF);
            for (int k = 0; k < 4; k++) {
                float cz = 0.5f + k * 0.33f;
                int col = k % 2 == 0 ? t.trim1 : SAKURA;
                d.sideDisc(sx + o * 2, 0.47f, cz, 0.085f, o, col, CAPSULE_BOTTOM);
            }
        }

        // Pastel stripes around the body.
        stripe(d, 0.12f, 0.17f, t.trim1);
        stripe(d, 0.18f, 0.205f, t.trim2);

        // Prize door: framed opening with a flap that swings out when a capsule drops.
        d.box(0.1f, 0.24f, 1.995f, 0.6f, 0.6f, 2.01f, t.trim2);
        d.box(0.13f, 0.27f, 2.0f, 0.57f, 0.57f, 2.014f, DARK);
        d.pose.pushPose();
        d.pose.translate(0, 0.56f, 2.014f);
        d.pose.mulPose(Axis.XP.rotationDegrees(-Mth.sin(Mth.clamp(flap, 0, 1) * Mth.PI) * 65f));
        d.box(0.14f, -0.24f, -0.004f, 0.56f, 0f, 0.006f, OFF_WHITE);
        d.box(0.3f, -0.2f, 0.006f, 0.4f, -0.17f, 0.014f, t.trim1);
        d.pose.popPose();

        // Control panel with a sloped top.
        float px0 = 0.66f, px1 = 1.94f, pz0 = 2.0f, pz1 = 2.2f;
        d.box(px0, 0.5f, pz0, px1, 0.66f, pz1, t.trim1);
        d.box(px0 - 0.01f, 0.48f, pz0, px1 + 0.01f, 0.5f, pz1 + 0.01f, t.trim1Dark);
        d.quad(px0, 0.66f, pz1, px1, 0.66f, pz1, px1, 0.74f, pz0, px0, 0.74f, pz0, 0, 0.93f, 0.37f, WHITE);
        d.quad(px0, 0.66f, pz0, px0, 0.66f, pz1, px0, 0.74f, pz0, px0, 0.74f, pz0, -1, 0, 0, WHITE);
        d.quad(px1, 0.66f, pz1, px1, 0.66f, pz0, px1, 0.74f, pz0, px1, 0.74f, pz0, 1, 0, 0, WHITE);
        // Joystick (leans the way the claw is going), drop button, small button.
        float jx = 0.98f, jz = 2.1f, jy = panelY(jz);
        d.cylinder(jx, jy - 0.005f, jy + 0.012f, jz, 0.05f, 10, DARK);
        d.pose.pushPose();
        d.pose.translate(jx, jy, jz);
        d.pose.mulPose(Axis.ZP.rotationDegrees(-stickX * 18f));
        d.pose.mulPose(Axis.XP.rotationDegrees(stickZ * 18f));
        d.cylinder(0, 0, 0.13f, 0, 0.012f, 8, STEEL);
        d.sphere(0, 0.15f, 0, 0.042f, SAKURA, SAKURA, null);
        d.pose.popPose();
        float bz = 2.09f;
        d.cylinder(1.46f, panelY(bz) - 0.005f, panelY(bz) + 0.025f, bz, 0.065f, 14, OFF_WHITE);
        d.cylinder(1.46f, panelY(bz), panelY(bz) + 0.045f, bz, 0.052f, 14, SAKURA);
        d.cylinder(1.74f, panelY(bz) - 0.005f, panelY(bz) + 0.025f, bz, 0.035f, 10, t.trim2);

        // Coin slot, coin return and a little price display.
        d.box(1.08f, 0.26f, 1.995f, 1.42f, 0.44f, 2.01f, DARK);
        d.box(1.22f, 0.36f, 2.0f, 1.28f, 0.42f, 2.016f, LEMON);
        d.box(1.24f, 0.37f, 2.0f, 1.26f, 0.41f, 2.02f, DARK);
        d.box(1.16f, 0.28f, 2.0f, 1.34f, 0.32f, 2.016f, STEEL);
        d.box(1.52f, 0.3f, 1.995f, 1.86f, 0.42f, 2.01f, DARK);
        d.lit(true);
        d.box(1.54f, 0.32f, 2.004f, 1.84f, 0.4f, 2.012f, 0xFF3C5A52);
        for (int i = 0; i < 4; i++) d.box(1.57f + i * 0.07f, 0.34f, 2.008f, 1.62f + i * 0.07f, 0.38f, 2.014f, t.trim1);
        d.lit(false);
        // Speaker grille.
        for (int r = 0; r < 2; r++) {
            for (int k = 0; k < 6; k++) {
                float gx = 1.56f + k * 0.05f + (r % 2) * 0.025f;
                d.box(gx, 0.215f + r * 0.03f, 1.999f, gx + 0.02f, 0.23f + r * 0.03f, 2.008f, STEEL);
            }
        }
    }

    private static float panelY(float z) {
        return 0.74f - (z - 2.0f) / 0.2f * 0.08f;
    }

    private static void stripe(Draw d, float y0, float y1, int color) {
        d.box(0.04f, y0, 1.995f, 1.96f, y1, 2.006f, color);
        d.box(0.04f, y0, -0.006f, 1.96f, y1, 0.005f, color);
        d.box(-0.006f, y0, 0.04f, 0.005f, y1, 1.96f, color);
        d.box(1.995f, y0, 0.04f, 2.006f, y1, 1.96f, color);
    }

    // ---- play field --------------------------------------------------------------

    private static void drawPlayField(Draw d, Theme t) {
        float fy = ClawLayout.FLOOR_Y, cx1 = ClawLayout.CHUTE_X1, cz0 = ClawLayout.CHUTE_Z0;
        // Checkered floor around the chute.
        int n = 8;
        float cell = 2f / n;
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < n; k++) {
                float x0 = i * cell, z0 = k * cell, x1 = x0 + cell, z1 = z0 + cell;
                int col = ((i + k) & 1) == 0 ? t.floorA : t.floorB;
                if (x0 < cx1 && z1 > cz0) {
                    // cell touches the chute: draw only the parts outside the hole
                    if (z0 < cz0) d.box(x0, 0.72f, z0, x1, fy, cz0, col);
                    if (x1 > cx1) d.box(cx1, 0.72f, Math.max(z0, cz0), x1, fy, z1, col);
                } else {
                    d.box(x0, 0.72f, z0, x1, fy, z1, col);
                }
            }
        }

        // Back wall: a pastel panel with soft polka dots.
        float bw = ClawLayout.WALL_MIN - 0.012f;
        d.box(0.08f, fy, 0.02f, 1.92f, 1.76f, bw, t.back);
        for (int r = 0; r < 4; r++) {
            for (int k = 0; k < 7; k++) {
                float dx = 0.2f + k * 0.26f + (r % 2) * 0.13f, dy = 0.95f + r * 0.2f;
                if (dx > 1.85f) continue;
                int col = (r + k) % 3 == 0 ? t.trim1 : ((r + k) % 3 == 1 ? t.trim2 : 0xFFFFFFFF);
                d.cylinderZ(dx, dy, bw, bw + 0.004f, 0.03f, 12, col);
            }
        }
        d.box(0.08f, fy, bw, 1.92f, fy + 0.12f, bw + 0.004f, t.trim1);

        // Rim on top of the acrylic chute guard so it reads clearly.
        float gt = ClawLayout.CHUTE_GUARD_T, gy = fy + ClawLayout.CHUTE_GUARD_H;
        d.box(cx1, gy - 0.012f, cz0 - gt, cx1 + gt, gy, ClawLayout.WALL_MAX, t.trim1);
        d.box(ClawLayout.WALL_MIN, gy - 0.012f, cz0 - gt, cx1 + gt, gy, cz0, t.trim1);
        // Arrow decal on the floor pointing at the chute.
        d.box(0.66f, fy, 1.6f, 0.8f, fy + 0.002f, 1.66f, t.trim2);
        d.box(0.6f, fy, 1.56f, 0.66f, fy + 0.002f, 1.7f, t.trim2);

        // Corner posts.
        for (int i = 0; i < 4; i++) {
            float px = (i & 1) == 0 ? 0.04f : 1.96f, pz = (i & 2) == 0 ? 0.04f : 1.96f;
            d.cylinder(px, 0.72f, 1.78f, pz, 0.045f, 10, WHITE);
        }
    }

    // ---- top cabinet ----------------------------------------------------------------

    private static void drawTop(Draw d, Theme t, float time) {
        d.box(0, 1.78f, 0, 2, 1.97f, 2, WHITE);
        d.box(-0.012f, 1.97f, -0.012f, 2.012f, 1.985f, 2.012f, t.trim1Dark);
        d.box(0.0f, 1.985f, 0.0f, 2.0f, 2.0f, 2.0f, WHITE);
        d.box(-0.012f, 1.765f, -0.012f, 2.012f, 1.78f, 2.012f, OFF_WHITE);
        // Ceiling with a light strip front and back.
        d.box(0.06f, 1.76f, 0.06f, 1.94f, 1.78f, 1.94f, OFF_WHITE);
        d.lit(true);
        d.box(0.12f, 1.752f, 1.84f, 1.88f, 1.762f, 1.9f, 0xFFFFFFF4);
        d.box(0.12f, 1.752f, 0.1f, 1.88f, 1.762f, 0.16f, 0xFFFFFFF4);
        d.lit(false);

        // Marquee on all four sides: trim bands with a row of chasing bulbs on the front.
        d.box(0.03f, 1.81f, 1.996f, 1.97f, 1.96f, 2.008f, t.trim1);
        d.box(0.03f, 1.86f, 2.0f, 1.97f, 1.91f, 2.012f, t.trim2);
        d.box(0.03f, 1.81f, -0.008f, 1.97f, 1.96f, 0.004f, t.trim1);
        d.box(-0.008f, 1.81f, 0.03f, 0.004f, 1.96f, 1.97f, t.trim1);
        d.box(1.996f, 1.81f, 0.03f, 2.008f, 1.96f, 1.97f, t.trim1);
        d.box(-0.009f, 1.86f, 0.03f, 0.005f, 1.91f, 1.97f, t.trim2);
        d.box(1.995f, 1.86f, 0.03f, 2.009f, 1.91f, 1.97f, t.trim2);
        int bulbs = 12;
        int step = (int) (time / 3f);
        for (int i = 0; i < bulbs; i++) {
            float bx = 0.12f + i * (1.76f / (bulbs - 1));
            boolean on = (i + step) % 3 == 0;
            d.lit(on);
            int col = on ? (i % 2 == 0 ? 0xFFFFFFFF : 0xFFFFE6EE) : (i % 2 == 0 ? OFF_WHITE : SAKURA);
            d.sphere(bx, 1.885f, 2.016f, 0.018f, col, col, null);
        }
        d.lit(false);
        // A little crane-game badge: a claw silhouette on a white disc.
        d.cylinderZ(1.0f, 1.885f, 2.012f, 2.02f, 0.055f, 16, 0xFFFFFFFF);
        d.box(0.985f, 1.88f, 2.02f, 1.015f, 1.925f, 2.026f, STEEL);
        d.box(0.965f, 1.855f, 2.02f, 0.98f, 1.885f, 2.026f, STEEL);
        d.box(1.02f, 1.855f, 2.02f, 1.035f, 1.885f, 2.026f, STEEL);
        d.sphere(1.0f, 1.86f, 2.024f, 0.016f, SAKURA, CAPSULE_BOTTOM, null);
    }

    // ---- capsules -------------------------------------------------------------------

    private static void drawCapsules(Draw d, ClawMachineBlockEntity.ClientView v, BlockPos master, float pt,
                                     float sx, float sz) {
        Quaternionf q = new Quaternionf();
        for (int i = 0; i < ClawLayout.PRIZE_SLOTS; i++) {
            if (!v.present[i]) continue;
            float cx = Mth.lerp(pt, v.pbx[i], v.bx[i]);
            float cy = Mth.lerp(pt, v.pby[i], v.by[i]);
            float cz = Mth.lerp(pt, v.pbz[i], v.bz[i]);
            if (i == v.held) {
                cx += sx;
                cz += sz;
            }
            v.pSpin[i].slerp(v.spin[i], pt, q);
            d.sphere(cx, cy, cz, ClawLayout.CAPSULE_R, 0xFF000000 | ClawLayout.capsuleColor(master, i), CAPSULE_BOTTOM, q);
        }
    }

    // ---- gantry and claw --------------------------------------------------------------

    private static void drawClaw(Draw d, Theme t, float x, float y, float z, float grip, float sx, float sz) {
        float railY0 = 1.68f, railY1 = 1.72f;
        // Rails along the sides, cross bar riding on them, carriage riding on the cross bar.
        d.box(0.07f, railY0, 0.08f, 0.12f, railY1, 1.92f, METAL);
        d.box(1.88f, railY0, 0.08f, 1.93f, railY1, 1.92f, METAL);
        d.box(0.07f, railY0 + 0.04f, 0.08f, 0.12f, railY1 + 0.04f, 0.12f, STEEL);
        d.box(0.07f, railY0 - 0.02f, z - 0.05f, 0.13f, railY1 + 0.01f, z + 0.05f, t.trim2);
        d.box(1.87f, railY0 - 0.02f, z - 0.05f, 1.93f, railY1 + 0.01f, z + 0.05f, t.trim2);
        d.box(0.12f, railY0 - 0.015f, z - 0.025f, 1.88f, railY1 - 0.015f, z + 0.025f, METAL);
        d.box(x - 0.075f, 1.62f, z - 0.065f, x + 0.075f, railY0 - 0.005f, z + 0.065f, WHITE);
        d.box(x - 0.078f, 1.635f, z - 0.068f, x + 0.078f, 1.65f, z + 0.068f, t.trim1);

        // Cable from the carriage down to the swaying head.
        float hx = x + sx, hz = z + sz;
        int segs = 8;
        for (int s = 0; s < segs; s++) {
            float a = s / (float) segs, b = (s + 1) / (float) segs;
            float ax = Mth.lerp(a, x, hx), az = Mth.lerp(a, z, hz), ay = Mth.lerp(a, 1.62f, y + 0.07f);
            float bx = Mth.lerp(b, x, hx), bz = Mth.lerp(b, z, hz), by = Mth.lerp(b, 1.62f, y + 0.07f);
            d.box(Math.min(ax, bx) - 0.007f, by, Math.min(az, bz) - 0.007f, Math.max(ax, bx) + 0.007f, ay, Math.max(az, bz) + 0.007f, DARK);
        }

        // Head: a short rounded drum with a pastel band.
        d.cylinder(hx, y + 0.0f, y + 0.075f, hz, 0.062f, 12, METAL);
        d.cylinder(hx, y + 0.03f, y + 0.048f, hz, 0.066f, 12, t.trim1);
        d.cylinder(hx, y + 0.075f, y + 0.085f, hz, 0.03f, 10, STEEL);
        d.cylinder(hx, y - ClawLayout.HEAD_BOTTOM, y + 0.002f, hz, 0.05f, 12, STEEL);

        // Three two-part prongs. Open wide at grip 0, closed at grip 1.
        float open = ClawLayout.prongAngle(grip);
        float L = ClawLayout.PRONG_LEN;
        for (int k = 0; k < 3; k++) {
            d.pose.pushPose();
            d.pose.translate(hx, y - ClawLayout.HEAD_BOTTOM, hz);
            d.pose.mulPose(Axis.YP.rotationDegrees(k * 120f + 30f));
            d.pose.translate(0, 0, ClawLayout.PRONG_HINGE);
            d.cylinder(0, -0.012f, 0.012f, 0, 0.016f, 8, t.trim1Dark);  // hinge
            d.pose.mulPose(Axis.XP.rotationDegrees(-open));
            d.box(-0.011f, -L * 0.6f, -0.011f, 0.011f, 0.0f, 0.011f, METAL);
            d.pose.translate(0, -L * 0.6f, 0);
            d.pose.mulPose(Axis.XP.rotationDegrees(14f));
            d.box(-0.01f, -L * 0.42f, -0.01f, 0.01f, 0.004f, 0.01f, METAL);
            d.box(-0.013f, -L * 0.42f - 0.012f, -0.045f, 0.013f, -L * 0.42f + 0.008f, 0.01f, STEEL);
            d.pose.popPose();
        }
    }

    private static void drawGlass(Draw d) {
        float y0 = ClawLayout.FLOOR_Y, y1 = 1.76f, t = 0.006f;
        d.box(0.08f, y0, 1.98f, 1.92f, y1, 1.98f + t, GLASS);   // front
        d.box(0.08f, y0, 0.014f, 1.92f, y1, 0.014f + t, GLASS); // back
        d.box(0.014f, y0, 0.08f, 0.014f + t, y1, 1.92f, GLASS); // left
        d.box(1.98f, y0, 0.08f, 1.98f + t, y1, 1.92f, GLASS);   // right
        // Diagonal shine streaks on the front glass.
        for (int i = 0; i < 2; i++) {
            float sx = 0.35f + i * 0.22f, w = i == 0 ? 0.08f : 0.04f;
            d.quad(sx, y0 + 0.05f, 1.988f, sx + w, y0 + 0.05f, 1.988f, sx + w + 0.35f, y1 - 0.08f, 1.988f,
                    sx + 0.35f, y1 - 0.08f, 1.988f, 0, 0, 1, GLASS_SHINE);
        }
        // Acrylic guard around the chute so capsules can't roll in.
        float gt = ClawLayout.CHUTE_GUARD_T, gy = y0 + ClawLayout.CHUTE_GUARD_H - 0.012f;
        float cx1 = ClawLayout.CHUTE_X1, cz0 = ClawLayout.CHUTE_Z0;
        d.box(cx1, ClawLayout.SHAFT_BOTTOM_Y, cz0 - gt, cx1 + gt, gy, ClawLayout.WALL_MAX, ACRYLIC);
        d.box(ClawLayout.WALL_MIN, ClawLayout.SHAFT_BOTTOM_Y, cz0 - gt, cx1, gy, cz0, ACRYLIC);
    }

    @Override
    public boolean shouldRenderOffScreen(ClawMachineBlockEntity be) {
        return true;
    }

    @Override
    public AABB getRenderBoundingBox(ClawMachineBlockEntity be) {
        Vec3 c = ClawLayout.footprintCenter(be.getBlockPos(), be.facing());
        return new AABB(c.x - 1.5, c.y, c.z - 1.5, c.x + 1.5, c.y + 2.2, c.z + 1.5);
    }

    /** Small helper that emits colored, lit quads. */
    private static final class Draw {
        final PoseStack pose;
        final VertexConsumer vc;
        final int baseLight, overlay;
        int light;

        Draw(PoseStack pose, VertexConsumer vc, int light, int overlay) {
            this.pose = pose;
            this.vc = vc;
            this.baseLight = light;
            this.light = light;
            this.overlay = overlay;
        }

        /** Glowing parts (bulbs, displays) ignore the world's light level. */
        void lit(boolean on) {
            light = on ? FULL_BRIGHT : baseLight;
        }

        void box(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
            quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, argb);   // up
            quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, argb);  // down
            quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, argb);   // front (+z)
            quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, argb);  // back (-z)
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, argb);   // right (+x)
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, argb);  // left (-x)
        }

        /** A thin panel on a side face (x = const), {@code out} giving the thickness and direction. */
        void sideBox(float x, float y0, float z0, float y1, float z1, float out, int argb) {
            box(Math.min(x, x + out), y0, z0, Math.max(x, x + out), y1, z1, argb);
        }

        /** A two-tone disc on a side face: top half one color, bottom half the other. */
        void sideDisc(float x, float cy, float cz, float r, float out, int top, int bottom) {
            int n = 16;
            float nx = Math.signum(out);
            float fx = x + out;
            for (int i = 0; i < n; i++) {
                float a0 = Mth.TWO_PI * i / n, a1 = Mth.TWO_PI * (i + 1) / n;
                int col = Mth.sin((a0 + a1) / 2) >= 0 ? top : bottom;
                float y0 = cy + r * Mth.sin(a0), z0 = cz + r * Mth.cos(a0);
                float y1 = cy + r * Mth.sin(a1), z1 = cz + r * Mth.cos(a1);
                quad(fx, cy, cz, fx, y0, z0, fx, y1, z1, fx, cy, cz, nx, 0, 0, col);
            }
        }

        /** A vertical prism with {@code n} sides, standing on (cx, y0, cz). */
        void cylinder(float cx, float y0, float y1, float cz, float r, int n, int argb) {
            for (int i = 0; i < n; i++) {
                float a0 = Mth.TWO_PI * i / n, a1 = Mth.TWO_PI * (i + 1) / n, am = (a0 + a1) / 2;
                float x0 = cx + r * Mth.cos(a0), z0 = cz + r * Mth.sin(a0);
                float x1 = cx + r * Mth.cos(a1), z1 = cz + r * Mth.sin(a1);
                quad(x0, y0, z0, x1, y0, z1, x1, y1, z1, x0, y1, z0, Mth.cos(am), 0, Mth.sin(am), argb);
                quad(cx, y1, cz, x0, y1, z0, x1, y1, z1, cx, y1, cz, 0, 1, 0, argb);
                quad(cx, y0, cz, x1, y0, z1, x0, y0, z0, cx, y0, cz, 0, -1, 0, argb);
            }
        }

        /** A prism lying along z (a disc facing the viewer). */
        void cylinderZ(float cx, float cy, float z0, float z1, float r, int n, int argb) {
            for (int i = 0; i < n; i++) {
                float a0 = Mth.TWO_PI * i / n, a1 = Mth.TWO_PI * (i + 1) / n, am = (a0 + a1) / 2;
                float x0 = cx + r * Mth.cos(a0), y0 = cy + r * Mth.sin(a0);
                float x1 = cx + r * Mth.cos(a1), y1 = cy + r * Mth.sin(a1);
                quad(x0, y0, z0, x1, y1, z0, x1, y1, z1, x0, y0, z1, Mth.cos(am), Mth.sin(am), 0, argb);
                quad(cx, cy, z1, x0, y0, z1, x1, y1, z1, cx, cy, z1, 0, 0, 1, argb);
            }
        }

        /** Emits a quad, flipping the winding if needed so it faces along the given normal. */
        void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                  float dx, float dy, float dz, float nx, float ny, float nz, int argb) {
            Vector3f e1 = new Vector3f(cx - ax, cy - ay, cz - az);
            Vector3f e2 = new Vector3f(dx - bx, dy - by, dz - bz);
            Vector3f cr = e1.cross(e2);
            if (cr.lengthSquared() < 1e-14f) {
                // Degenerate diagonal (triangle): fall back to the first edge pair.
                cr = new Vector3f(bx - ax, by - ay, bz - az).cross(new Vector3f(cx - ax, cy - ay, cz - az));
            }
            if (cr.x * nx + cr.y * ny + cr.z * nz < 0) {
                vertex(ax, ay, az, 0, 0, nx, ny, nz, argb);
                vertex(dx, dy, dz, 0, 1, nx, ny, nz, argb);
                vertex(cx, cy, cz, 1, 1, nx, ny, nz, argb);
                vertex(bx, by, bz, 1, 0, nx, ny, nz, argb);
            } else {
                vertex(ax, ay, az, 0, 0, nx, ny, nz, argb);
                vertex(bx, by, bz, 1, 0, nx, ny, nz, argb);
                vertex(cx, cy, cz, 1, 1, nx, ny, nz, argb);
                vertex(dx, dy, dz, 0, 1, nx, ny, nz, argb);
            }
        }

        void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, int argb) {
            vc.addVertex(pose.last(), x, y, z).setColor(argb).setUv(u, v).setOverlay(overlay).setLight(light)
                    .setNormal(pose.last(), nx, ny, nz);
        }

        /**
         * A two-tone sphere (top color over bottom color, with a thin seam), turned by {@code rot}. The
         * normals follow the turn so the shading stays right.
         */
        void sphere(float cx, float cy, float cz, float r, int topColor, int bottomColor, Quaternionf rot) {
            pose.pushPose();
            pose.translate(cx, cy, cz);
            if (rot != null) pose.mulPose(rot);
            int stacks = r > 0.05f ? 10 : 6, slices = r > 0.05f ? 16 : 8;
            for (int i = 0; i < stacks; i++) {
                float t0 = Mth.PI * i / stacks, t1 = Mth.PI * (i + 1) / stacks;
                int color = i < stacks / 2 ? topColor : bottomColor;
                for (int j = 0; j < slices; j++) {
                    float p0 = Mth.TWO_PI * j / slices, p1 = Mth.TWO_PI * (j + 1) / slices;
                    float[] a = sph(t0, p0), b = sph(t0, p1), c = sph(t1, p1), e = sph(t1, p0);
                    float[] n = sph((t0 + t1) / 2, (p0 + p1) / 2);
                    if (r > 0.05f && i == stacks / 2 && topColor != bottomColor) {
                        // seam band is thin: squash it toward the equator
                        float sq = 0.35f;
                        float[] e2 = lerp3(a, e, sq), c2 = lerp3(b, c, sq);
                        quadS(a, b, c2, e2, n, r, CAPSULE_SEAM);
                        quadS(e2, c2, c, e, n, r, bottomColor);
                        continue;
                    }
                    quadS(a, b, c, e, n, r, color);
                }
            }
            pose.popPose();
        }

        private void quadS(float[] a, float[] b, float[] c, float[] e, float[] n, float r, int color) {
            quad(a[0] * r, a[1] * r, a[2] * r, b[0] * r, b[1] * r, b[2] * r,
                    c[0] * r, c[1] * r, c[2] * r, e[0] * r, e[1] * r, e[2] * r, n[0], n[1], n[2], color);
        }

        private static float[] lerp3(float[] p, float[] q, float t) {
            return new float[]{p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t, p[2] + (q[2] - p[2]) * t};
        }

        private static float[] sph(float theta, float phi) {
            return new float[]{Mth.sin(theta) * Mth.cos(phi), Mth.cos(theta), Mth.sin(theta) * Mth.sin(phi)};
        }
    }
}
