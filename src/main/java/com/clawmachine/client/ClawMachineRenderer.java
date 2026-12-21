package com.clawmachine.client;

import com.clawmachine.ClawLayout;
import com.clawmachine.ClawMachineMod;
import com.clawmachine.ClawTheme;
import com.clawmachine.block.ClawMachineBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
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

/**
 * Draws the whole 2x2x2 machine in the style of a Japanese crane game: a white cabinet with pastel
 * trim, a lit marquee with chasing bulbs, a glass case, the gantry and claw, and the capsules wherever
 * the physics put them. Capsules are solid pastel balls, so nobody can see what's inside.
 */
public class ClawMachineRenderer implements BlockEntityRenderer<ClawMachineBlockEntity> {
    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.fromNamespaceAndPath(ClawMachineMod.MODID, "textures/entity/white.png");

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

    @Override
    public void render(ClawMachineBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        Direction facing = be.facing();
        BlockPos master = be.getBlockPos();
        boolean mini = be.isMini();
        Vec3 c = ClawLayout.footprintCenter(master, facing);
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), 12), LightTexture.sky(packedLight));
        ClawMachineBlockEntity.ClientView v = be.view;
        ClawTheme theme = ClawTheme.get(v.theme >= 0 ? v.theme : (be.isAdmin() ? ClawTheme.ADMIN_DEFAULT : ClawTheme.NORMAL_DEFAULT));
        // Far away, round parts use fewer faces; nobody can tell from across the room.
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double dist2 = cam.distanceToSqr(c.x, c.y + 1, c.z);
        int lod = dist2 < 12 * 12 ? 0 : (dist2 < 28 * 28 ? 1 : 2);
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
        Draw d = new Draw(pose, solid, light, packedOverlay, lod);
        // The mini machine is the front half of the full one: its cabinet is drawn with everything
        // behind z = 1.4 pressed into z = 1..1.4. The capsules and claw are drawn as they are.
        d.squash = mini;
        drawCabinet(d, theme, flap, stickX, stickZ, mini);
        drawPlayField(d, theme, mini);
        drawTop(d, theme, time);
        d.squash = false;
        drawCapsules(d, v, master, partialTick, x + sx, y, z + sz);
        drawClaw(d, theme, x, y, z, grip, sx, sz, mini);

        VertexConsumer glass = buffers.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        Draw g = new Draw(pose, glass, light, packedOverlay, lod);
        g.squash = mini;
        drawGlass(g);

        pose.popPose();
    }

    // ---- cabinet ---------------------------------------------------------------

    private static void drawCabinet(Draw d, ClawTheme t, float flap, float stickX, float stickZ, boolean mini) {
        float top = 0.72f;
        float cx1 = ClawLayout.CHUTE_X1, cz0 = ClawLayout.CHUTE_Z0, sb = ClawLayout.SHAFT_BOTTOM_Y;
        // Lower body, built around the open prize-chute shaft in the front-left corner.
        d.box(0, 0.05f, 0, 2, top, cz0, t.body());
        d.box(cx1, 0.05f, cz0, 2, top, 2, t.body());
        d.box(0, 0.05f, cz0, cx1, sb, 2, t.body());
        d.box(0, sb, cz0, ClawLayout.WALL_MIN, top, 2, t.body());
        d.box(ClawLayout.WALL_MIN, sb, ClawLayout.WALL_MAX, cx1, top, 2, t.body());
        d.box(ClawLayout.WALL_MIN, sb, cz0, cx1, sb + 0.004f, ClawLayout.WALL_MAX, SHAFT);
        d.box(ClawLayout.WALL_MIN, sb, cz0 - 0.002f, cx1, top, cz0 + 0.002f, SHAFT);
        d.box(cx1 - 0.002f, sb, cz0, cx1 + 0.002f, top, ClawLayout.WALL_MAX, SHAFT);

        // Base plinth and rounded-looking vertical edges.
        d.box(0.02f, 0, 0.02f, 1.98f, 0.05f, 1.98f, STEEL);
        d.box(-0.004f, 0.05f, -0.004f, 2.004f, 0.075f, 2.004f, t.trimDark());
        for (int i = 0; i < 4; i++) {
            float ex = (i & 1) == 0 ? -0.006f : 1.966f, ez = (i & 2) == 0 ? -0.006f : 1.966f;
            d.box(ex, 0.075f, ez, ex + 0.04f, top, ez + 0.04f, t.edge());
        }

        // Side decals: a rounded pastel panel with a row of capsules on each side.
        boolean squash = d.squash;
        d.squash = false;
        float dz0 = mini ? 1.13f : 0.25f, dz1 = mini ? 1.87f : 1.75f;
        int discs = mini ? 2 : 4;
        float discStep = mini ? 0.3f : 0.33f, disc0 = mini ? 1.35f : 0.5f;
        for (int side = 0; side < 2; side++) {
            float sx = side == 0 ? -0.004f : 2.004f, o = side == 0 ? -0.004f : 0.004f;
            d.sideBox(sx, 0.27f, dz0, 0.62f, dz1, o, t.trim2());
            d.sideBox(sx + o * 0.5f, 0.3f, dz0 - 0.03f, 0.59f, dz1 + 0.03f, o, t.trim2());
            d.sideBox(sx + o, 0.3f, dz0 + 0.03f, 0.59f, dz1 - 0.03f, o, 0xFFFFFFFF);
            for (int k = 0; k < discs; k++) {
                float cz = disc0 + k * discStep;
                int col = k % 2 == 0 ? t.trim1() : t.accent();
                d.sideDisc(sx + o * 2, 0.47f, cz, 0.085f, o, col, CAPSULE_BOTTOM);
            }
        }

        d.squash = squash;

        // Pastel stripes around the body.
        stripe(d, 0.12f, 0.17f, t.trim1());
        stripe(d, 0.18f, 0.205f, t.trim2());

        // Prize door: framed opening with a flap that swings out when a capsule drops.
        d.box(0.1f, 0.24f, 1.995f, 0.6f, 0.6f, 2.01f, t.trim2());
        d.box(0.13f, 0.27f, 2.0f, 0.57f, 0.57f, 2.014f, DARK);
        d.squash = false;
        d.pose.pushPose();
        d.pose.translate(0, 0.56f, 2.014f);
        d.pose.mulPose(Axis.XP.rotationDegrees(-Mth.sin(Mth.clamp(flap, 0, 1) * Mth.PI) * 65f));
        d.box(0.14f, -0.24f, -0.004f, 0.56f, 0f, 0.006f, t.edge());
        d.box(0.3f, -0.2f, 0.006f, 0.4f, -0.17f, 0.014f, t.trim1());
        d.pose.popPose();
        d.squash = squash;

        // Control panel with a sloped top.
        float px0 = 0.66f, px1 = 1.94f, pz0 = 2.0f, pz1 = 2.2f;
        d.box(px0, 0.5f, pz0, px1, 0.66f, pz1, t.trim1());
        d.box(px0 - 0.01f, 0.48f, pz0, px1 + 0.01f, 0.5f, pz1 + 0.01f, t.trimDark());
        d.quad(px0, 0.66f, pz1, px1, 0.66f, pz1, px1, 0.74f, pz0, px0, 0.74f, pz0, 0, 0.93f, 0.37f, t.body());
        d.quad(px0, 0.66f, pz0, px0, 0.66f, pz1, px0, 0.74f, pz0, px0, 0.74f, pz0, -1, 0, 0, t.body());
        d.quad(px1, 0.66f, pz1, px1, 0.66f, pz0, px1, 0.74f, pz0, px1, 0.74f, pz0, 1, 0, 0, t.body());
        // Joystick (leans the way the claw is going), drop button, small button.
        float jx = 0.98f, jz = 2.1f, jy = panelY(jz);
        d.cylinder(jx, jy - 0.005f, jy + 0.012f, jz, 0.05f, 10, DARK);
        d.squash = false;
        d.pose.pushPose();
        d.pose.translate(jx, jy, jz);
        d.pose.mulPose(Axis.ZP.rotationDegrees(-stickX * 18f));
        d.pose.mulPose(Axis.XP.rotationDegrees(stickZ * 18f));
        d.cylinder(0, 0, 0.13f, 0, 0.012f, 8, STEEL);
        d.sphere(0, 0.15f, 0, 0.042f, t.accent(), t.accent(), null);
        d.pose.popPose();
        d.squash = squash;
        float bz = 2.09f;
        d.cylinder(1.46f, panelY(bz) - 0.005f, panelY(bz) + 0.025f, bz, 0.065f, 14, t.edge());
        d.cylinder(1.46f, panelY(bz), panelY(bz) + 0.045f, bz, 0.052f, 14, t.accent());
        d.cylinder(1.74f, panelY(bz) - 0.005f, panelY(bz) + 0.025f, bz, 0.035f, 10, t.trim2());

        // Coin slot, coin return and a little price display.
        d.box(1.08f, 0.26f, 1.995f, 1.42f, 0.44f, 2.01f, DARK);
        d.box(1.22f, 0.36f, 2.0f, 1.28f, 0.42f, 2.016f, LEMON);
        d.box(1.24f, 0.37f, 2.0f, 1.26f, 0.41f, 2.02f, DARK);
        d.box(1.16f, 0.28f, 2.0f, 1.34f, 0.32f, 2.016f, STEEL);
        d.box(1.52f, 0.3f, 1.995f, 1.86f, 0.42f, 2.01f, DARK);
        d.lit(true);
        d.box(1.54f, 0.32f, 2.004f, 1.84f, 0.4f, 2.012f, 0xFF3C5A52);
        for (int i = 0; i < 4; i++) d.box(1.57f + i * 0.07f, 0.34f, 2.008f, 1.62f + i * 0.07f, 0.38f, 2.014f, t.trim1());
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

    private static void drawPlayField(Draw d, ClawTheme t, boolean mini) {
        float fy = ClawLayout.FLOOR_Y, cx1 = ClawLayout.CHUTE_X1, cz0 = ClawLayout.CHUTE_Z0;
        // Checkered floor around the chute (drawn true to size; the mini only has the front rows).
        boolean squash = d.squash;
        d.squash = false;
        int n = 8;
        float cell = 2f / n;
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < n; k++) {
                float x0 = i * cell, z0 = k * cell, x1 = x0 + cell, z1 = z0 + cell;
                if (mini && z0 < 1) continue;
                int col = ((i + k) & 1) == 0 ? t.floorA() : t.floorB();
                if (x0 < cx1 && z1 > cz0) {
                    // cell touches the chute: draw only the parts outside the hole
                    if (z0 < cz0) d.box(x0, 0.72f, z0, x1, fy, cz0, col);
                    if (x1 > cx1) d.box(cx1, 0.72f, Math.max(z0, cz0), x1, fy, z1, col);
                } else {
                    d.box(x0, 0.72f, z0, x1, fy, z1, col);
                }
            }
        }

        d.squash = squash;

        // Back wall: a panel with the theme's art on it.
        float bw = ClawLayout.WALL_MIN - 0.012f;
        d.box(0.08f, fy, 0.02f, 1.92f, 1.76f, bw, t.back());
        drawBackArt(d, t, bw, fy);
        d.box(0.08f, fy, bw, 1.92f, fy + 0.12f, bw + 0.004f, t.trim1());

        // Rim on top of the acrylic chute guard so it reads clearly.
        float gt = ClawLayout.CHUTE_GUARD_T, gy = fy + ClawLayout.CHUTE_GUARD_H;
        d.box(cx1, gy - 0.012f, cz0 - gt, cx1 + gt, gy, ClawLayout.WALL_MAX, t.trim1());
        d.box(ClawLayout.WALL_MIN, gy - 0.012f, cz0 - gt, cx1 + gt, gy, cz0, t.trim1());
        // Arrow decal on the floor pointing at the chute.
        d.box(0.66f, fy, 1.6f, 0.8f, fy + 0.002f, 1.66f, t.trim2());
        d.box(0.6f, fy, 1.56f, 0.66f, fy + 0.002f, 1.7f, t.trim2());

        // Corner posts.
        for (int i = 0; i < 4; i++) {
            float px = (i & 1) == 0 ? 0.04f : 1.96f, pz = (i & 2) == 0 ? 0.04f : 1.96f;
            d.cylinder(px, 0.72f, 1.78f, pz, 0.045f, 10, t.body());
        }
    }

    /** The art on the back wall, drawn just in front of it ({@code z} = bw). */
    private static void drawBackArt(Draw d, ClawTheme t, float bw, float fy) {
        float z0 = bw, z1 = bw + 0.004f;
        switch (t.decor()) {
            case DOTS -> {
                for (int r = 0; r < 4; r++) {
                    for (int k = 0; k < 7; k++) {
                        float dx = 0.2f + k * 0.26f + (r % 2) * 0.13f, dy = 0.95f + r * 0.2f;
                        if (dx > 1.85f) continue;
                        int col = (r + k) % 3 == 0 ? t.trim1() : ((r + k) % 3 == 1 ? t.trim2() : 0xFFFFFFFF);
                        d.cylinderZ(dx, dy, z0, z1, 0.03f, 12, col);
                    }
                }
            }
            case OVERWORLD -> {
                // Blocky clouds.
                float px = 0.06f;
                int[][] clouds = {{2, 18, 6, 2}, {3, 17, 4, 1}, {14, 20, 7, 2}, {16, 19, 3, 1}, {24, 17, 5, 2}};
                for (int[] c : clouds) {
                    d.box(0.1f + c[0] * px, fy + c[1] * 0.05f, z0, 0.1f + (c[0] + c[2]) * px, fy + (c[1] + c[3]) * 0.05f, z1, 0xFFFFFFFF);
                }
                // A rolling hill: a grass cap on dirt, one column per pixel.
                for (int i = 0; i < 30; i++) {
                    float x0 = 0.08f + i * (1.84f / 30), x1 = x0 + 1.84f / 30;
                    int h = 4 + (int) Math.round(2.5 * Math.sin(i * 0.45) + 1.2 * Math.sin(i * 1.3));
                    float top = fy + 0.12f + h * 0.045f;
                    d.box(x0, fy + 0.12f, z0, x1, top - 0.045f, z1, 0xFF8B6343);
                    d.box(x0, top - 0.045f, z0, x1, top, z1, (i & 1) == 0 ? 0xFF6DAA45 : 0xFF79B64E);
                    if (i % 7 == 3) d.box(x0, top - 0.16f, z0, x1, top - 0.115f, z1, 0xFF7D7D7D); // a bit of stone
                }
                d.lit(true);
                d.box(1.55f, 1.5f, z0, 1.75f, 1.7f, z1, 0xFFFFF2A8); // the sun
                d.lit(false);
            }
            case NETHER -> {
                d.lit(true);
                float[] falls = {0.32f, 1.05f, 1.62f};
                for (int i = 0; i < falls.length; i++) {
                    float x = falls[i], top = 1.76f, bottom = fy + 0.12f + (i == 1 ? 0.25f : 0.1f);
                    d.box(x, bottom, z0, x + 0.09f, top, z1, 0xFFF08A24);
                    d.box(x + 0.02f, bottom, z0, x + 0.07f, top, z1 + 0.001f, 0xFFFFC23D);
                    d.box(x - 0.05f, bottom - 0.04f, z0, x + 0.14f, bottom, z1, 0xFFF08A24);
                }
                for (int i = 0; i < 18; i++) {
                    float ex = 0.15f + ((i * 37) % 17) / 17f * 1.7f, ey = fy + 0.3f + ((i * 53) % 19) / 19f * 0.9f;
                    int col = i % 3 == 0 ? 0xFFFFE08A : 0xFFFF9C3A;
                    d.box(ex, ey, z0, ex + 0.025f, ey + 0.025f, z1, col);
                }
                d.lit(false);
                // Netherrack ledges.
                d.box(0.08f, 1.62f, z0, 0.6f, 1.76f, z1, t.body());
                d.box(1.3f, 1.66f, z0, 1.92f, 1.76f, z1, t.body());
            }
            case END -> {
                d.lit(true);
                for (int i = 0; i < 40; i++) {
                    float sx = 0.12f + ((i * 41) % 29) / 29f * 1.76f, sy = fy + 0.15f + ((i * 67) % 31) / 31f * 0.95f;
                    float r = i % 5 == 0 ? 0.014f : 0.008f;
                    d.box(sx - r, sy - r, z0, sx + r, sy + r, z1, i % 4 == 0 ? 0xFFE7C8F0 : 0xFFFFFFFF);
                }
                d.lit(false);
                // A floating end island with a little purpur tower.
                d.box(0.62f, 1.05f, z0, 1.38f, 1.13f, z1, t.body());
                d.box(0.74f, 0.97f, z0, 1.26f, 1.05f, z1, t.edge());
                d.box(0.88f, 0.91f, z0, 1.12f, 0.97f, z1, t.edge());
                d.box(1.12f, 1.13f, z0, 1.24f, 1.45f, z1, t.trim1());
                d.box(1.1f, 1.45f, z0, 1.26f, 1.49f, z1, t.trimDark());
                d.lit(true);
                d.box(1.165f, 1.3f, z0, 1.195f, 1.33f, z1 + 0.001f, 0xFF7BF0D0);
                d.lit(false);
            }
            case DEEP_DARK -> {
                // Sculk floor band and veins climbing the wall.
                d.box(0.08f, fy + 0.12f, z0, 1.92f, fy + 0.2f, z1, 0xFF0F2A33);
                d.lit(true);
                for (int v = 0; v < 6; v++) {
                    float x = 0.2f + v * 0.3f;
                    float y = fy + 0.2f;
                    for (int s = 0; s < 7; s++) {
                        float nx = x + (((v * 7 + s * 3) % 5) - 2) * 0.03f, ny = y + 0.1f;
                        d.box(Math.min(x, nx), y, z0, Math.max(x, nx) + 0.015f, ny, z1, 0xFF1F8C94);
                        x = nx;
                        y = ny;
                    }
                    d.box(x - 0.02f, y, z0, x + 0.035f, y + 0.03f, z1, 0xFF52E0E0);
                }
                d.lit(false);
                // Sculk sensors.
                for (int i = 0; i < 3; i++) {
                    float x = 0.35f + i * 0.6f;
                    d.box(x, fy + 0.2f, z0, x + 0.12f, fy + 0.26f, z1, 0xFF0F2A33);
                    d.lit(true);
                    d.box(x + 0.02f, fy + 0.26f, z0, x + 0.035f, fy + 0.33f, z1, 0xFF52E0E0);
                    d.box(x + 0.085f, fy + 0.26f, z0, x + 0.1f, fy + 0.33f, z1, 0xFF52E0E0);
                    d.lit(false);
                }
            }
            case OCEAN -> {
                // Kelp swaying up from the sand, with bubbles rising.
                d.box(0.08f, fy + 0.12f, z0, 1.92f, fy + 0.2f, z1, t.floorA());
                for (int k = 0; k < 5; k++) {
                    float x = 0.2f + k * 0.38f;
                    int segs = 6 + (k * 3) % 4;
                    for (int s = 0; s < segs; s++) {
                        float ox = (s & 1) == 0 ? 0 : 0.025f;
                        d.box(x + ox, fy + 0.2f + s * 0.1f, z0, x + ox + 0.04f, fy + 0.3f + s * 0.1f, z1, s % 2 == 0 ? 0xFF4E8A3A : 0xFF5E9C45);
                    }
                }
                for (int i = 0; i < 14; i++) {
                    float bx = 0.15f + ((i * 29) % 13) / 13f * 1.7f, by = fy + 0.35f + ((i * 43) % 17) / 17f * 0.9f;
                    d.cylinderZ(bx, by, z0, z1, i % 3 == 0 ? 0.03f : 0.018f, 10, 0xFFCFEFF5);
                }
            }
            case CHERRY -> {
                // Grass with fallen petals.
                d.box(0.08f, fy + 0.12f, z0, 1.92f, fy + 0.18f, z1, 0xFF8FC46A);
                for (int i = 0; i < 7; i++) {
                    float px = 0.14f + i * 0.26f + (i % 2) * 0.05f;
                    d.box(px, fy + 0.15f, z0, px + 0.04f, fy + 0.18f, z1 + 0.001f, 0xFFF7B8CB);
                }
                // Three cherry trees: dark trunks under big blocky pink canopies kept high.
                float[] tx = {0.3f, 1.0f, 1.7f}, th = {1.38f, 1.48f, 1.36f};
                for (int i = 0; i < 3; i++) {
                    float x = tx[i], h = th[i];
                    d.box(x - 0.035f, fy + 0.18f, z0, x + 0.035f, h, z1, 0xFF4A2E33);
                    d.box(x + 0.035f, h - 0.12f, z0, x + 0.1f, h - 0.08f, z1, 0xFF4A2E33);
                    d.box(x - 0.18f, h - 0.03f, z0, x + 0.18f, h, z1, 0xFFE48AA6);
                    d.box(x - 0.22f, h, z0, x + 0.22f, h + 0.14f, z1, 0xFFF4A9C0);
                    d.box(x - 0.15f, h + 0.14f, z0, x + 0.15f, h + 0.24f, z1, 0xFFF4A9C0);
                    d.box(x - 0.12f, h + 0.16f, z0, x + 0.02f, h + 0.21f, z1 + 0.001f, 0xFFFFCCDC);
                }
                // Drifting petals.
                for (int i = 0; i < 16; i++) {
                    float px = 0.12f + ((i * 37) % 23) / 23f * 1.74f, py = fy + 0.3f + ((i * 29) % 17) / 17f * 0.6f;
                    d.box(px, py, z0, px + 0.022f, py + 0.022f, z1 + 0.001f, i % 3 == 0 ? 0xFFFFD3E0 : 0xFFF29BB6);
                }
            }
            case MUSHROOM -> {
                // Mycelium ground with a speckled top.
                d.box(0.08f, fy + 0.12f, z0, 1.92f, fy + 0.2f, z1, 0xFF8E7A8E);
                for (int i = 0; i < 12; i++) {
                    float mx = 0.1f + i * 0.155f;
                    d.box(mx, fy + 0.2f, z0, mx + 0.06f, fy + 0.225f, z1, i % 2 == 0 ? 0xFFA893A8 : 0xFF9A859A);
                }
                // A giant red mushroom on the left.
                d.box(0.3f, fy + 0.2f, z0, 0.46f, 1.42f, z1, 0xFFE8DCC8);
                d.box(0.1f, 1.42f, z0, 0.66f, 1.58f, z1, 0xFFD9443B);
                d.box(0.18f, 1.58f, z0, 0.58f, 1.7f, z1, 0xFFD9443B);
                float[][] spots = {{0.16f, 1.47f}, {0.5f, 1.45f}, {0.27f, 1.61f}, {0.44f, 1.63f}, {0.36f, 1.5f}};
                for (float[] s : spots) {
                    d.box(s[0], s[1], z0, s[0] + 0.055f, s[1] + 0.055f, z1 + 0.001f, 0xFFFFFFFF);
                }
                // A giant flat brown mushroom on the right.
                d.box(1.5f, fy + 0.2f, z0, 1.64f, 1.5f, z1, 0xFFE8DCC8);
                d.box(1.2f, 1.5f, z0, 1.92f, 1.6f, z1, 0xFFB58A62);
                d.box(1.28f, 1.6f, z0, 1.84f, 1.645f, z1, 0xFFC79A6B);
                // Little mushrooms in between.
                float[] sx = {0.82f, 1.08f, 1.3f};
                for (int i = 0; i < 3; i++) {
                    float x = sx[i];
                    int cap = i % 2 == 0 ? 0xFFD9443B : 0xFFB58A62;
                    d.box(x + 0.035f, fy + 0.2f, z0, x + 0.065f, fy + 0.3f, z1, 0xFFE8DCC8);
                    d.box(x, fy + 0.3f, z0, x + 0.1f, fy + 0.36f, z1, cap);
                }
                // Floating mycelium spores.
                for (int i = 0; i < 12; i++) {
                    float px = 0.7f + ((i * 31) % 13) / 13f * 0.75f, py = fy + 0.45f + ((i * 47) % 19) / 19f * 0.85f;
                    d.box(px, py, z0, px + 0.018f, py + 0.018f, z1, i % 3 == 0 ? 0xFFE3D3EA : 0xFFC9B8D0);
                }
            }
            case BADLANDS -> {
                // Red sand.
                d.box(0.08f, fy + 0.12f, z0, 1.92f, fy + 0.18f, z1, 0xFFC0692E);
                // Two stepped mesas whose terracotta strata line up across the gap.
                int[] bands = {0xFFA4583A, 0xFFD27F3F, 0xFFE0B46A, 0xFFA4583A, 0xFFD6B9A8,
                        0xFF8E4436, 0xFFD27F3F, 0xFFB0886F, 0xFFE0B46A, 0xFFA4583A};
                for (int k = 0; k < 10; k++) {
                    float y0 = fy + 0.18f + k * 0.07f, y1 = y0 + 0.07f;
                    d.box(0.08f, y0, z0, 0.92f - (k / 2) * 0.07f, y1, z1, bands[k]);
                    if (k < 8) d.box(1.12f + (k / 2) * 0.07f, y0, z0, 1.92f, y1, z1, bands[k]);
                }
                // A cactus in the gap.
                d.box(0.99f, fy + 0.18f, z0, 1.05f, 1.22f, z1, 0xFF5E8F3E);
                d.box(0.95f, 1.06f, z0, 0.99f, 1.09f, z1, 0xFF5E8F3E);
                d.box(0.95f, 1.09f, z0, 0.98f, 1.16f, z1, 0xFF5E8F3E);
                d.box(1.05f, 1.1f, z0, 1.09f, 1.13f, z1, 0xFF5E8F3E);
                d.box(1.06f, 1.13f, z0, 1.09f, 1.19f, z1, 0xFF5E8F3E);
                // A dead bush on the left mesa top.
                d.box(0.3f, 1.58f, z0, 0.315f, 1.66f, z1, 0xFF8A6034);
                d.box(0.27f, 1.63f, z0, 0.355f, 1.645f, z1, 0xFF8A6034);
                d.lit(true);
                d.box(1.56f, 1.56f, z0, 1.76f, 1.74f, z1, 0xFFFFE9A6); // the sun
                d.lit(false);
            }
            case SNOWY_TAIGA -> {
                // Snow on the ground.
                d.box(0.08f, fy + 0.12f, z0, 1.92f, fy + 0.18f, z1, 0xFFFFFFFF);
                // Two snowy spruces, tiers narrowing upward with snow on each ledge.
                float[] tx = {0.32f, 0.86f};
                for (int i = 0; i < 2; i++) {
                    float x = tx[i], base = fy + 0.18f + i * 0.06f;
                    d.box(x - 0.035f, fy + 0.18f, z0, x + 0.035f, base + 0.12f, z1, 0xFF5A3F2A);
                    for (int k = 0; k < 5; k++) {
                        float hw = 0.22f - k * 0.045f, y0 = base + 0.12f + k * 0.12f;
                        d.box(x - hw, y0, z0, x + hw, y0 + 0.12f, z1, k % 2 == 0 ? 0xFF3F6B4C : 0xFF4A7A58);
                        d.box(x - hw, y0 + 0.09f, z0, x + hw - 0.04f, y0 + 0.12f, z1 + 0.001f, 0xFFF4F9FC);
                    }
                }
                // Two packed-ice spikes on the right.
                float[] sx = {1.34f, 1.72f}, seg = {0.135f, 0.11f};
                for (int i = 0; i < 2; i++) {
                    float c = sx[i], step = seg[i];
                    for (int k = 0; k < 6; k++) {
                        float hw = 0.11f - k * 0.018f, y0 = fy + 0.18f + k * step;
                        d.box(c - hw, y0, z0, c + hw, y0 + step, z1, k % 2 == 0 ? 0xFFB3D4F0 : 0xFF9EC6EA);
                    }
                    d.box(c - 0.05f, fy + 0.18f, z0, c - 0.03f, fy + 0.18f + 3 * step, z1 + 0.001f, 0xFFE3F1FB);
                }
                // Falling snowflakes.
                for (int i = 0; i < 12; i++) {
                    float px = 0.12f + ((i * 41) % 19) / 19f * 1.74f, py = fy + 0.35f + ((i * 23) % 13) / 13f * 0.95f;
                    d.box(px, py, z0, px + 0.02f, py + 0.02f, z1 + 0.001f, 0xFFFFFFFF);
                }
            }
            case CREEPER -> {
                // A big 8x8 creeper face high on the wall, in a dark green frame.
                float p = 0.065f, cx0 = 1.0f - 4 * p, cy0 = 1.21f;
                d.box(cx0 - 0.03f, cy0 - 0.03f, z0, cx0 + 8 * p + 0.03f, cy0 + 8 * p + 0.03f, z1, t.trimDark());
                d.box(cx0, cy0, z0, cx0 + 8 * p, cy0 + 8 * p, z1 + 0.001f, t.body());
                // Mottled skin: a few lighter and darker pixels.
                for (int i = 0; i < 10; i++) {
                    int px = (i * 5 + 3) % 8, py = (i * 3 + 1) % 8;
                    float x = cx0 + px * p, y = cy0 + py * p;
                    d.box(x, y, z0, x + p, y + p, z1 + 0.002f, i % 2 == 0 ? 0xFF8ED07A : 0xFF57A047);
                }
                // Eyes, nose-and-mouth, and the mouth's two legs ({col, row, w, h}, rows from the bottom).
                int[][] face = {{1, 4, 2, 2}, {5, 4, 2, 2}, {3, 1, 2, 3}, {2, 0, 1, 3}, {5, 0, 1, 3}};
                for (int[] f : face) {
                    d.box(cx0 + f[0] * p, cy0 + f[1] * p, z0, cx0 + (f[0] + f[2]) * p, cy0 + (f[1] + f[3]) * p, z1 + 0.003f, 0xFF1E2B1C);
                }
                // TNT blocks in the top corners.
                float[] tnt = {0.14f, 1.62f};
                for (float x : tnt) {
                    float y = 1.46f, s = 0.24f;
                    d.box(x, y, z0, x + s, y + s, z1, 0xFFD8443A);
                    d.box(x + 0.08f, y, z0, x + 0.16f, y + s, z1 + 0.001f, 0xFFB8352D);
                    d.box(x, y + 0.08f, z0, x + s, y + 0.16f, z1 + 0.002f, 0xFFF2EEE6);
                    for (int k = 0; k < 3; k++) {
                        float lx = x + 0.035f + k * 0.065f;
                        d.box(lx, y + 0.1f, z0, lx + 0.04f, y + 0.14f, z1 + 0.003f, 0xFF2B2B2B);
                    }
                }
            }
            case HONEY -> {
                // A hanging honeycomb: flat-topped hexes (6-sided discs) in offset columns.
                float r = 0.1f, cw = 0.15f, ch = 0.1732f;
                for (int c = 0; c < 7; c++) {
                    float cx = 0.55f + c * cw;
                    for (int k = 0; k < 2; k++) {
                        float cy = 1.655f - k * ch - (c & 1) * ch / 2;
                        d.cylinderZ(cx, cy, z0, z1, r, 6, t.trimDark());
                        boolean full = (c * 3 + k * 5) % 4 != 0;
                        d.cylinderZ(cx, cy, z0, z1 + 0.001f, r * 0.8f, 6, full ? 0xFFF5B83A : 0xFFFFE7A6);
                    }
                }
                // Honey dripping from the bottom of the even columns.
                float[] drips = {0.12f, 0.2f, 0.08f, 0.16f};
                for (int i = 0; i < drips.length; i++) {
                    float cx = 0.55f + i * 2 * cw, bottom = 1.655f - ch - 0.08f;
                    d.box(cx - 0.015f, bottom - drips[i], z0, cx + 0.015f, bottom, z1 + 0.002f, 0xFFF5B83A);
                    d.cylinderZ(cx, bottom - drips[i], z0, z1 + 0.002f, 0.026f, 8, 0xFFF5B83A);
                }
                // Two blocky bees flying toward the comb. Parts are {u0, u1, v0, v1, color}, u along the body.
                float[][] bee = {
                        {0f, 0.18f, 0f, 0.12f, 0}, {-0.03f, 0f, 0.04f, 0.07f, 1}, {0.06f, 0.13f, 0.12f, 0.19f, 2},
                        {0.16f, 0.175f, 0.12f, 0.16f, 1}, {0.05f, 0.08f, 0f, 0.12f, 1}, {0.11f, 0.14f, 0f, 0.12f, 1},
                        {0.15f, 0.18f, 0.05f, 0.09f, 3}};
                int[] beeCol = {0xFFFFD23F, 0xFF4A3420, 0xFFDDF0F8, 0xFF1C1410};
                float[][] bees = {{0.14f, 1.52f, 1}, {1.66f, 1.42f, -1}};
                for (float[] b : bees) {
                    for (int i = 0; i < bee.length; i++) {
                        float[] q = bee[i];
                        float x0 = b[2] > 0 ? b[0] + q[0] : b[0] + 0.18f - q[1];
                        float x1 = b[2] > 0 ? b[0] + q[1] : b[0] + 0.18f - q[0];
                        d.box(x0, b[1] + q[2], z0, x1, b[1] + q[3], z1 + (i >= 4 ? 0.001f : 0f), beeCol[(int) q[4]]);
                    }
                }
            }
            case REDSTONE -> {
                // Stone-brick seams on the dark wall.
                int seam = 0xFF232327;
                for (int r = 0; r < 4; r++) {
                    float y0 = fy + 0.12f + r * 0.25f, y1 = Math.min(y0 + 0.25f, 1.76f);
                    if (r > 0) d.box(0.08f, y0, z0, 1.92f, y0 + 0.012f, z1, seam);
                    for (int k = 1; k <= 4; k++) {
                        float x = 0.08f + k * 0.46f - (r % 2) * 0.23f;
                        if (x > 1.9f) continue;
                        d.box(x, y0, z0, x + 0.012f, y1, z1, seam);
                    }
                }
                // Specks of redstone ore in the stone.
                for (int i = 0; i < 4; i++) {
                    float ox = 0.3f + ((i * 37) % 11) / 11f * 1.4f, oy = fy + 0.3f + ((i * 23) % 7) / 7f * 0.5f;
                    d.box(ox, oy, z0, ox + 0.03f, oy + 0.03f, z1, 0xFF9E2A24);
                    d.box(ox + 0.04f, oy + 0.035f, z0, ox + 0.06f, oy + 0.055f, z1, 0xFF9E2A24);
                }
                // Glowing dust lines, mirrored left and right, feeding the lamp.
                d.lit(true);
                float[][] wire = {{0.26f, 1.485f, 0.84f, 1.515f}, {0.485f, fy + 0.12f, 0.515f, 1.485f},
                        {0.2f, 1.185f, 0.485f, 1.215f}, {0.185f, fy + 0.12f, 0.215f, 1.215f}};
                float[][] dots = {{0.5f, 1.5f}, {0.5f, 1.2f}, {0.2f, 1.2f}};
                for (int s = 0; s < 2; s++) {
                    for (float[] w : wire) {
                        float x0 = s == 0 ? w[0] : 2 - w[2], x1 = s == 0 ? w[2] : 2 - w[0];
                        d.box(x0, w[1], z0, x1, w[3], z1 + 0.001f, 0xFFE0251B);
                    }
                    for (float[] o : dots) {
                        float x = s == 0 ? o[0] : 2 - o[0];
                        d.box(x - 0.035f, o[1] - 0.035f, z0, x + 0.035f, o[1] + 0.035f, z1 + 0.002f, 0xFFFF4A3A);
                    }
                }
                d.lit(false);
                // Redstone torches powering each wire.
                float[] torches = {0.22f, 1.78f};
                for (float x : torches) {
                    d.box(x - 0.015f, 1.47f, z0, x + 0.015f, 1.6f, z1 + 0.001f, 0xFF7A5634);
                    d.lit(true);
                    d.box(x - 0.025f, 1.6f, z0, x + 0.025f, 1.65f, z1 + 0.001f, 0xFFFF3B2F);
                    d.lit(false);
                }
                // A lit redstone lamp at the top.
                d.lit(true);
                d.box(0.84f, 1.4f, z0, 1.16f, 1.72f, z1, 0xFFB5793A);
                d.box(0.87f, 1.43f, z0, 1.13f, 1.69f, z1 + 0.001f, 0xFFF6C66B);
                d.box(0.985f, 1.43f, z0, 1.015f, 1.69f, z1 + 0.002f, 0xFFFFEBAE);
                d.box(0.87f, 1.545f, z0, 1.13f, 1.575f, z1 + 0.002f, 0xFFFFEBAE);
                d.lit(false);
            }
            case SLIME -> {
                // Slime cubes caught mid-bounce: {x, y, size}.
                float[][] cubes = {{0.8f, 1.36f, 0.36f}, {0.16f, 1.44f, 0.24f}, {1.58f, 1.5f, 0.2f},
                        {0.5f, 1.62f, 0.1f}, {1.32f, 1.66f, 0.08f}};
                for (float[] c : cubes) {
                    float x = c[0], y = c[1], s = c[2];
                    // See-through shell, a darker core, a shine and the face.
                    d.box(x, y, z0, x + s, y + s, z1, 0xFF9EDB7E);
                    d.box(x + 0.2f * s, y + 0.15f * s, z0, x + 0.8f * s, y + 0.75f * s, z1 + 0.001f, 0xFF72C257);
                    d.box(x + 0.06f * s, y + 0.76f * s, z0, x + 0.18f * s, y + 0.92f * s, z1 + 0.001f, 0xFFE4F9D6);
                    d.box(x + 0.28f * s, y + 0.48f * s, z0, x + 0.42f * s, y + 0.62f * s, z1 + 0.002f, 0xFF2E5A2A);
                    d.box(x + 0.58f * s, y + 0.48f * s, z0, x + 0.72f * s, y + 0.62f * s, z1 + 0.002f, 0xFF2E5A2A);
                    d.box(x + 0.46f * s, y + 0.25f * s, z0, x + 0.54f * s, y + 0.32f * s, z1 + 0.002f, 0xFF2E5A2A);
                    // Bounce marks under each cube.
                    d.box(x + 0.25f * s, y - 0.1f, z0, x + 0.25f * s + 0.02f, y - 0.04f, z1, t.trim1());
                    d.box(x + 0.75f * s - 0.02f, y - 0.1f, z0, x + 0.75f * s, y - 0.04f, z1, t.trim1());
                }
                // Little slimeballs stuck to the wall.
                for (int i = 0; i < 4; i++) {
                    float bx = 0.3f + ((i * 41) % 13) / 13f * 1.4f, by = fy + 0.3f + ((i * 29) % 11) / 11f * 0.35f;
                    d.cylinderZ(bx, by, z0, z1, 0.02f + (i % 2) * 0.01f, 8, 0xFF8FD46E);
                }
            }
        }
    }

    // ---- top cabinet ----------------------------------------------------------------

    private static void drawTop(Draw d, ClawTheme t, float time) {
        d.box(0, 1.78f, 0, 2, 1.97f, 2, t.body());
        d.box(-0.012f, 1.97f, -0.012f, 2.012f, 1.985f, 2.012f, t.trimDark());
        d.box(0.0f, 1.985f, 0.0f, 2.0f, 2.0f, 2.0f, t.body());
        d.box(-0.012f, 1.765f, -0.012f, 2.012f, 1.78f, 2.012f, t.edge());
        // Ceiling with a light strip front and back.
        d.box(0.06f, 1.76f, 0.06f, 1.94f, 1.78f, 1.94f, t.edge());
        d.lit(true);
        d.box(0.12f, 1.752f, 1.84f, 1.88f, 1.762f, 1.9f, 0xFFFFFFF4);
        d.box(0.12f, 1.752f, 0.1f, 1.88f, 1.762f, 0.16f, 0xFFFFFFF4);
        d.lit(false);

        // Marquee on all four sides: trim bands with a row of chasing bulbs on the front.
        d.box(0.03f, 1.81f, 1.996f, 1.97f, 1.96f, 2.008f, t.trim1());
        d.box(0.03f, 1.86f, 2.0f, 1.97f, 1.91f, 2.012f, t.trim2());
        d.box(0.03f, 1.81f, -0.008f, 1.97f, 1.96f, 0.004f, t.trim1());
        d.box(-0.008f, 1.81f, 0.03f, 0.004f, 1.96f, 1.97f, t.trim1());
        d.box(1.996f, 1.81f, 0.03f, 2.008f, 1.96f, 1.97f, t.trim1());
        d.box(-0.009f, 1.86f, 0.03f, 0.005f, 1.91f, 1.97f, t.trim2());
        d.box(1.995f, 1.86f, 0.03f, 2.009f, 1.91f, 1.97f, t.trim2());
        int bulbs = 12;
        int step = (int) (time / 3f);
        for (int i = 0; i < bulbs; i++) {
            float bx = 0.12f + i * (1.76f / (bulbs - 1));
            boolean on = (i + step) % 3 == 0;
            d.lit(on);
            int col = on ? (i % 2 == 0 ? 0xFFFFFFFF : 0xFFFFE6EE) : (i % 2 == 0 ? t.edge() : t.accent());
            d.sphere(bx, 1.885f, 2.016f, 0.018f, col, col, null);
        }
        d.lit(false);
        // A little crane-game badge: a claw silhouette on a white disc.
        d.cylinderZ(1.0f, 1.885f, 2.012f, 2.02f, 0.055f, 16, 0xFFFFFFFF);
        d.box(0.985f, 1.88f, 2.02f, 1.015f, 1.925f, 2.026f, STEEL);
        d.box(0.965f, 1.855f, 2.02f, 0.98f, 1.885f, 2.026f, STEEL);
        d.box(1.02f, 1.855f, 2.02f, 1.035f, 1.885f, 2.026f, STEEL);
        d.sphere(1.0f, 1.86f, 2.024f, 0.016f, t.accent(), CAPSULE_BOTTOM, null);
    }

    // ---- capsules -------------------------------------------------------------------

    private static void drawCapsules(Draw d, ClawMachineBlockEntity.ClientView v, BlockPos master, float pt,
                                     float hx, float hy, float hz) {
        Quaternionf q = new Quaternionf();
        for (int i = 0; i < ClawLayout.PRIZE_SLOTS; i++) {
            if (!v.present[i]) continue;
            float cx = Mth.lerp(pt, v.pbx[i], v.bx[i]);
            float cy = Mth.lerp(pt, v.pby[i], v.by[i]);
            float cz = Mth.lerp(pt, v.pbz[i], v.bz[i]);
            if (i == v.held) {
                // A held capsule is drawn locked into the drawn claw, so the two never drift apart.
                float k = Mth.lerp(pt, v.pAttach, v.attach);
                cx = Mth.lerp(k, cx, hx);
                cy = Mth.lerp(k, cy, hy - ClawLayout.HEAD_BOTTOM - ClawLayout.CAPSULE_R - ClawLayout.HOLD_GAP);
                cz = Mth.lerp(k, cz, hz);
            }
            v.pSpin[i].slerp(v.spin[i], pt, q);
            d.sphere(cx, cy, cz, ClawLayout.CAPSULE_R, 0xFF000000 | ClawLayout.capsuleColor(master, i), CAPSULE_BOTTOM, q);
        }
    }

    // ---- gantry and claw --------------------------------------------------------------

    private static void drawClaw(Draw d, ClawTheme t, float x, float y, float z, float grip, float sx, float sz, boolean mini) {
        float railY0 = 1.68f, railY1 = 1.72f, rz = mini ? 1.03f : 0.08f;
        // Rails along the sides, cross bar riding on them, carriage riding on the cross bar.
        d.box(0.07f, railY0, rz, 0.12f, railY1, 1.92f, METAL);
        d.box(1.88f, railY0, rz, 1.93f, railY1, 1.92f, METAL);
        d.box(0.07f, railY0 + 0.04f, rz, 0.12f, railY1 + 0.04f, rz + 0.04f, STEEL);
        d.box(0.07f, railY0 - 0.02f, z - 0.05f, 0.13f, railY1 + 0.01f, z + 0.05f, t.trim2());
        d.box(1.87f, railY0 - 0.02f, z - 0.05f, 1.93f, railY1 + 0.01f, z + 0.05f, t.trim2());
        d.box(0.12f, railY0 - 0.015f, z - 0.025f, 1.88f, railY1 - 0.015f, z + 0.025f, METAL);
        d.box(x - 0.075f, 1.62f, z - 0.065f, x + 0.075f, railY0 - 0.005f, z + 0.065f, t.body());
        d.box(x - 0.078f, 1.635f, z - 0.068f, x + 0.078f, 1.65f, z + 0.068f, t.trim1());

        // Cable from the carriage down to the swaying head.
        float hx = x + sx, hz = z + sz;
        int segs = 8;
        for (int s = 0; s < segs; s++) {
            float a = s / (float) segs, b = (s + 1) / (float) segs;
            float ax = Mth.lerp(a, x, hx), az = Mth.lerp(a, z, hz), ay = Mth.lerp(a, 1.62f, y + 0.07f);
            float bx = Mth.lerp(b, x, hx), bz = Mth.lerp(b, z, hz), by = Mth.lerp(b, 1.62f, y + 0.07f);
            d.box(Math.min(ax, bx) - 0.007f, by, Math.min(az, bz) - 0.007f, Math.max(ax, bx) + 0.007f, ay, Math.max(az, bz) + 0.007f, DARK);
        }

        // Head: a short rounded drum with a pastel band. Its radius matches the physics.
        float hr = ClawLayout.HEAD_R;
        d.cylinder(hx, y + 0.0f, y + 0.075f, hz, hr, 14, METAL);
        d.cylinder(hx, y + 0.03f, y + 0.048f, hz, hr + 0.004f, 14, t.trim1());
        d.cylinder(hx, y + 0.075f, y + 0.088f, hz, 0.032f, 10, STEEL);
        d.cylinder(hx, y - ClawLayout.HEAD_BOTTOM, y + 0.002f, hz, hr - 0.01f, 14, STEEL);

        // Three two-part prongs, drawn from the same points the physics uses: hinge, elbow, curled tip.
        float hy = y - ClawLayout.HEAD_BOTTOM;
        float[] p = d.scratch;
        for (int k = 0; k < 3; k++) {
            ClawLayout.prongPoints(k, grip, p);
            float th = (float) Math.toRadians(k * 120f + 30f);
            float hgx = hx + ClawLayout.PRONG_HINGE * Mth.sin(th), hgz = hz + ClawLayout.PRONG_HINGE * Mth.cos(th);
            float ex = hx + p[0], ey = y + p[1], ez = hz + p[2];
            float tx = hx + p[3], ty = y + p[4], tz = hz + p[5];
            // hinge knuckle
            d.cylinder(hgx, hy - 0.014f, hy + 0.01f, hgz, 0.017f, 8, t.trimDark());
            d.segment(hgx, hy, hgz, ex, ey, ez, 0.013f, th, METAL);
            d.segment(ex, ey, ez, tx, ty, tz, 0.011f, th, METAL);
            // elbow joint and a rubber tip pad
            d.cylinder(ex, ey - 0.012f, ey + 0.012f, ez, 0.014f, 8, STEEL);
            d.segment(tx + (ex - tx) * 0.22f, ty + (ey - ty) * 0.22f, tz + (ez - tz) * 0.22f, tx, ty, tz, 0.0135f, th, t.trimDark());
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
        double h = 1.5;
        return new AABB(c.x - h, c.y, c.z - h, c.x + h, c.y + h * 1.47, c.z + h);
    }

    /** Small helper that emits colored, lit quads. */
    private static final class Draw {
        final PoseStack pose;
        final VertexConsumer vc;
        final int baseLight, overlay, lod;
        final float[] scratch = new float[6];
        final float[] corners = new float[12];
        int light;
        /** Presses z = 0..1.4 into z = 1..1.4, for the mini machine's cabinet. */
        boolean squash;
        static final float SQUASH_Z = 1.4f;

        Draw(PoseStack pose, VertexConsumer vc, int light, int overlay, int lod) {
            this.lod = lod;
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

        /** Emits a quad, flipping the winding if needed so it faces along the given normal. Allocation free. */
        void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                  float dx, float dy, float dz, float nx, float ny, float nz, int argb) {
            float e1x = cx - ax, e1y = cy - ay, e1z = cz - az;
            float e2x = dx - bx, e2y = dy - by, e2z = dz - bz;
            float crx = e1y * e2z - e1z * e2y, cry = e1z * e2x - e1x * e2z, crz = e1x * e2y - e1y * e2x;
            if (crx * crx + cry * cry + crz * crz < 1e-14f) {
                // Degenerate diagonal (triangle): fall back to the first edge pair.
                float fx = bx - ax, fy = by - ay, fz = bz - az;
                crx = fy * e1z - fz * e1y;
                cry = fz * e1x - fx * e1z;
                crz = fx * e1y - fy * e1x;
            }
            if (crx * nx + cry * ny + crz * nz < 0) {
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

        /**
         * A square bar of half-width {@code w} from point a to point b. {@code th} is the prong's heading
         * around the claw, used to keep the bar's flat faces turned toward the center.
         */
        void segment(float ax, float ay, float az, float bx, float by, float bz, float w, float th, int argb) {
            float lx = bx - ax, ly = by - ay, lz = bz - az;
            float len = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
            if (len < 1e-5f) return;
            lx /= len;
            ly /= len;
            lz /= len;
            // side axis: horizontal, perpendicular to the prong's plane
            float sx = Mth.cos(th), sz = -Mth.sin(th);
            // face axis: side x along
            float fx = ly * sz, fy = lz * sx - lx * sz, fz = -ly * sx;
            float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (fl < 1e-5f) return;
            fx /= fl;
            fy /= fl;
            fz /= fl;
            float[] c = corners;
            for (int i = 0; i < 4; i++) {
                float u = (i == 1 || i == 2) ? w : -w, v = i >= 2 ? w : -w;
                c[i * 3] = sx * u + fx * v;
                c[i * 3 + 1] = fy * v;
                c[i * 3 + 2] = sz * u + fz * v;
            }
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) & 3;
                float nx = c[i * 3] + c[j * 3], ny = c[i * 3 + 1] + c[j * 3 + 1], nz = c[i * 3 + 2] + c[j * 3 + 2];
                quad(ax + c[i * 3], ay + c[i * 3 + 1], az + c[i * 3 + 2], ax + c[j * 3], ay + c[j * 3 + 1], az + c[j * 3 + 2],
                        bx + c[j * 3], by + c[j * 3 + 1], bz + c[j * 3 + 2], bx + c[i * 3], by + c[i * 3 + 1], bz + c[i * 3 + 2],
                        nx, ny, nz, argb);
            }
            quad(ax + c[0], ay + c[1], az + c[2], ax + c[3], ay + c[4], az + c[5], ax + c[6], ay + c[7], az + c[8],
                    ax + c[9], ay + c[10], az + c[11], -lx, -ly, -lz, argb);
            quad(bx + c[0], by + c[1], bz + c[2], bx + c[3], by + c[4], bz + c[5], bx + c[6], by + c[7], bz + c[8],
                    bx + c[9], by + c[10], bz + c[11], lx, ly, lz, argb);
        }

        void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, int argb) {
            if (squash && z < SQUASH_Z) z = 1 + z * ((SQUASH_Z - 1) / SQUASH_Z);
            vc.addVertex(pose.last(), x, y, z).setColor(argb).setUv(u, v).setOverlay(overlay).setLight(light)
                    .setNormal(pose.last(), nx, ny, nz);
        }

        /**
         * A two-tone sphere (top color over bottom color, with a thin seam), turned by {@code rot}. The
         * normals follow the turn so the shading stays right. Uses a unit mesh built once per detail level.
         */
        void sphere(float cx, float cy, float cz, float r, int topColor, int bottomColor, Quaternionf rot) {
            boolean wasSquash = squash;
            squash = false;
            pose.pushPose();
            pose.translate(cx, cy, cz);
            if (rot != null) pose.mulPose(rot);
            boolean big = r > 0.05f;
            int level = Math.min(2, lod + (big ? 0 : 1));
            SphereMesh m = SphereMesh.LEVELS[level];
            boolean seam = big && topColor != bottomColor && lod < 2;
            float[] v = m.verts;
            for (int q = 0; q < m.quads; q++) {
                int o = q * 15;
                int band = m.band[q];
                int color = band < 0 ? topColor : (band > 0 ? bottomColor : (seam ? CAPSULE_SEAM : bottomColor));
                quad(v[o] * r, v[o + 1] * r, v[o + 2] * r, v[o + 3] * r, v[o + 4] * r, v[o + 5] * r,
                        v[o + 6] * r, v[o + 7] * r, v[o + 8] * r, v[o + 9] * r, v[o + 10] * r, v[o + 11] * r,
                        v[o + 12], v[o + 13], v[o + 14], color);
            }
            pose.popPose();
            squash = wasSquash;
        }
    }

    /**
     * Unit sphere quads (four corners and a face normal each, 15 floats). {@code band} is -1 for the top
     * half, 1 for the bottom half and 0 for the thin seam strip just under the equator.
     */
    private static final class SphereMesh {
        static final SphereMesh[] LEVELS = {new SphereMesh(10, 16), new SphereMesh(6, 10), new SphereMesh(4, 8)};

        final float[] verts;
        final int[] band;
        final int quads;

        SphereMesh(int stacks, int slices) {
            int seamRows = stacks % 2 == 0 ? 1 : 0;
            quads = stacks * slices + seamRows * slices;
            verts = new float[quads * 15];
            band = new int[quads];
            int q = 0;
            for (int i = 0; i < stacks; i++) {
                float t0 = Mth.PI * i / stacks, t1 = Mth.PI * (i + 1) / stacks;
                for (int j = 0; j < slices; j++) {
                    float p0 = Mth.TWO_PI * j / slices, p1 = Mth.TWO_PI * (j + 1) / slices;
                    float[] a = sph(t0, p0), b = sph(t0, p1), c = sph(t1, p1), e = sph(t1, p0);
                    float[] n = sph((t0 + t1) / 2, (p0 + p1) / 2);
                    if (seamRows > 0 && i == stacks / 2) {
                        // The seam is a thin band squashed toward the equator, then the rest of the row.
                        float[] e2 = lerp3(a, e, 0.35f), c2 = lerp3(b, c, 0.35f);
                        put(q++, a, b, c2, e2, n, 0);
                        put(q++, e2, c2, c, e, n, 1);
                    } else {
                        put(q++, a, b, c, e, n, i < stacks / 2 ? -1 : 1);
                    }
                }
            }
        }

        private void put(int q, float[] a, float[] b, float[] c, float[] e, float[] n, int bandOf) {
            int o = q * 15;
            System.arraycopy(a, 0, verts, o, 3);
            System.arraycopy(b, 0, verts, o + 3, 3);
            System.arraycopy(c, 0, verts, o + 6, 3);
            System.arraycopy(e, 0, verts, o + 9, 3);
            System.arraycopy(n, 0, verts, o + 12, 3);
            band[q] = bandOf;
        }

        private static float[] lerp3(float[] p, float[] q, float t) {
            return new float[]{p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t, p[2] + (q[2] - p[2]) * t};
        }

        private static float[] sph(float theta, float phi) {
            return new float[]{Mth.sin(theta) * Mth.cos(phi), Mth.cos(theta), Mth.sin(theta) * Mth.sin(phi)};
        }
    }
}
