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
import org.joml.Vector3f;

/**
 * Draws the whole 2x2x2 machine: a white cabinet with mint and sky-blue trim in the style of Japanese
 * crane games, a glass case, the gantry and claw, and the capsules on the floor. Capsules are solid
 * pastel balls, so nobody can see what's inside.
 */
public class ClawMachineRenderer implements BlockEntityRenderer<ClawMachineBlockEntity> {
    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.fromNamespaceAndPath(ClawMachineMod.MODID, "textures/entity/white.png");

    private static final int WHITE = 0xFFF4F4F0;
    private static final int OFF_WHITE = 0xFFE4E6E2;
    private static final int MINT = 0xFF9CCFB8;
    private static final int SKY = 0xFF94BCD9;
    private static final int SAKURA = 0xFFF2BCCB;
    private static final int FLOOR = 0xFFD6ECE2;
    private static final int METAL = 0xFFC9CED2;
    private static final int STEEL = 0xFF8D969C;
    private static final int DARK = 0xFF2F363B;
    private static final int GLASS = 0x30D8EEF8;
    private static final int ACRYLIC = 0x55FFFFFF;

    public ClawMachineRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(ClawMachineBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int packedLight, int packedOverlay) {
        Direction facing = be.facing();
        BlockPos master = be.getBlockPos();
        Vec3 c = ClawLayout.footprintCenter(master, facing);
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), 12), LightTexture.sky(packedLight));

        pose.pushPose();
        pose.translate(c.x - master.getX(), 0, c.z - master.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-1, 0, -1);

        float x = Mth.lerp(partialTick, be.prevX, be.getClawX());
        float y = Mth.lerp(partialTick, be.prevY, be.getClawY());
        float z = Mth.lerp(partialTick, be.prevZ, be.getClawZ());
        float grip = Mth.lerp(partialTick, be.prevGrip, be.getGrip());

        VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE_TEX));
        Draw d = new Draw(pose, solid, light, packedOverlay);
        drawCabinet(d);
        drawCapsules(d, be, master);
        drawClaw(d, be, master, x, y, z, grip);

        VertexConsumer glass = buffers.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
        drawGlass(new Draw(pose, glass, light, packedOverlay));

        pose.popPose();
    }

    private static void drawCabinet(Draw d) {
        // lower cabinet
        d.box(0, 0, 0, 2, 0.72f, 2, WHITE);
        d.box(-0.01f, 0, -0.01f, 2.01f, 0.05f, 2.01f, STEEL);                 // kick plate
        d.box(0.05f, 0.1f, 1.995f, 1.95f, 0.16f, 2.006f, MINT);               // front stripe
        d.box(0.05f, 0.17f, 1.995f, 1.95f, 0.2f, 2.006f, SKY);
        d.box(-0.006f, 0.1f, 0.05f, 0.005f, 0.16f, 1.95f, MINT);              // side stripes
        d.box(1.995f, 0.1f, 0.05f, 2.006f, 0.16f, 1.95f, MINT);
        d.box(-0.006f, 0.17f, 0.05f, 0.005f, 0.2f, 1.95f, SKY);
        d.box(1.995f, 0.17f, 0.05f, 2.006f, 0.2f, 1.95f, SKY);

        // prize door (front-left) with a sky-blue frame
        d.box(0.1f, 0.24f, 1.995f, 0.58f, 0.58f, 2.008f, SKY);
        d.box(0.13f, 0.27f, 2.0f, 0.55f, 0.55f, 2.012f, DARK);
        d.box(0.13f, 0.5f, 2.0f, 0.55f, 0.55f, 2.016f, OFF_WHITE);            // flap

        // control panel
        d.box(0.7f, 0.6f, 2.0f, 1.9f, 0.72f, 2.2f, MINT);
        d.box(0.7f, 0.72f, 2.0f, 1.9f, 0.73f, 2.2f, WHITE);
        d.box(1.04f, 0.73f, 2.08f, 1.07f, 0.85f, 2.11f, STEEL);               // joystick
        d.box(1.015f, 0.85f, 2.055f, 1.095f, 0.93f, 2.135f, SAKURA);
        d.box(1.42f, 0.73f, 2.06f, 1.56f, 0.76f, 2.15f, SAKURA);              // drop button
        d.box(1.62f, 0.73f, 2.08f, 1.74f, 0.75f, 2.14f, SKY);
        d.box(1.2f, 0.4f, 1.995f, 1.5f, 0.5f, 2.008f, DARK);                   // coin slot plate
        d.box(1.33f, 0.42f, 2.0f, 1.37f, 0.48f, 2.012f, SAKURA);

        // play-field floor and prize chute
        d.box(0.0f, 0.72f, 0.0f, 2, ClawLayout.FLOOR_Y, 2, FLOOR);
        d.box(ClawLayout.CHUTE_X0, 0.745f, ClawLayout.CHUTE_Z0, ClawLayout.CHUTE_X1, 0.752f, ClawLayout.CHUTE_Z1, DARK);

        // corner posts
        float p = 0.08f, y0 = 0.72f, y1 = 1.78f;
        d.box(0, y0, 0, p, y1, p, WHITE);
        d.box(2 - p, y0, 0, 2, y1, p, WHITE);
        d.box(0, y0, 2 - p, p, y1, 2, WHITE);
        d.box(2 - p, y0, 2 - p, 2, y1, 2, WHITE);

        // top cabinet and marquee
        d.box(0, 1.78f, 0, 2, 2, 2, WHITE);
        d.box(0.05f, 1.82f, 1.995f, 1.95f, 1.96f, 2.006f, MINT);
        d.box(0.05f, 1.87f, 1.997f, 1.95f, 1.91f, 2.01f, SKY);
        for (int i = 0; i < 6; i++) {                                         // little marquee lights
            float lx = 0.2f + i * 0.32f;
            d.box(lx, 1.875f, 2.0f, lx + 0.06f, 1.905f, 2.014f, i % 2 == 0 ? WHITE : SAKURA);
        }
        d.box(-0.006f, 1.82f, 0.05f, 0.005f, 1.96f, 1.95f, MINT);
        d.box(1.995f, 1.82f, 0.05f, 2.006f, 1.96f, 1.95f, MINT);
        d.box(0.08f, 1.77f, 0.08f, 1.92f, 1.78f, 1.92f, OFF_WHITE);          // ceiling
    }

    private static void drawCapsules(Draw d, ClawMachineBlockEntity be, BlockPos master) {
        int carried = be.getCarried();
        for (int i = 0; i < ClawLayout.PRIZE_SLOTS; i++) {
            if (!be.hasCapsule(i) || i == carried) continue;
            d.capsule(ClawLayout.capsuleX(i), ClawLayout.CAPSULE_Y, ClawLayout.capsuleZ(i),
                    0xFF000000 | ClawLayout.capsuleColor(master, i), i * 40f);
        }
    }

    private static void drawClaw(Draw d, ClawMachineBlockEntity be, BlockPos master, float x, float y, float z, float grip) {
        float railY0 = 1.7f, railY1 = 1.74f;
        // gantry rails (left/right) and the moving cross bar
        d.box(0.1f, railY0, 0.1f, 0.15f, railY1, 1.9f, METAL);
        d.box(1.85f, railY0, 0.1f, 1.9f, railY1, 1.9f, METAL);
        d.box(0.1f, railY0 - 0.01f, z - 0.03f, 1.9f, railY1 - 0.01f, z + 0.03f, METAL);
        // carriage, cable, head
        d.box(x - 0.07f, 1.64f, z - 0.07f, x + 0.07f, railY0 - 0.01f, z + 0.07f, SKY);
        d.box(x - 0.008f, y + 0.05f, z - 0.008f, x + 0.008f, 1.64f, z + 0.008f, DARK);
        d.box(x - 0.065f, y - ClawLayout.HEAD_BOTTOM, z - 0.065f, x + 0.065f, y + 0.07f, z + 0.065f, METAL);
        d.box(x - 0.07f, y + 0.02f, z - 0.07f, x + 0.07f, y + 0.035f, z + 0.07f, MINT);

        // three prongs; open wide when grip = 0, closed around a capsule when grip = 1
        float open = Mth.lerp(grip, 32f, 4f);
        for (int k = 0; k < 3; k++) {
            d.pose.pushPose();
            d.pose.translate(x, y - ClawLayout.HEAD_BOTTOM, z);
            d.pose.mulPose(Axis.YP.rotationDegrees(k * 120f + 30f));
            d.pose.translate(0, 0, 0.05f);
            d.pose.mulPose(Axis.XP.rotationDegrees(-open));
            d.box(-0.012f, -ClawLayout.PRONG_LEN, -0.012f, 0.012f, 0.0f, 0.012f, STEEL);
            d.box(-0.012f, -ClawLayout.PRONG_LEN, -0.06f, 0.012f, -ClawLayout.PRONG_LEN + 0.025f, 0.012f, STEEL);
            d.pose.popPose();
        }

        int carried = be.getCarried();
        if (carried >= 0) {
            d.capsule(x, y - ClawLayout.HEAD_BOTTOM - ClawLayout.CAPSULE_R, z,
                    0xFF000000 | ClawLayout.capsuleColor(master, carried), carried * 40f);
        }
    }

    private static void drawGlass(Draw d) {
        float y0 = ClawLayout.FLOOR_Y, y1 = 1.77f, t = 0.006f;
        d.box(0.08f, y0, 2 - 0.02f, 1.92f, y1, 2 - 0.02f + t, GLASS);   // front
        d.box(0.08f, y0, 0.014f, 1.92f, y1, 0.014f + t, GLASS);         // back
        d.box(0.014f, y0, 0.08f, 0.014f + t, y1, 1.92f, GLASS);         // left
        d.box(2 - 0.02f, y0, 0.08f, 2 - 0.02f + t, y1, 1.92f, GLASS);   // right
        // acrylic walls around the chute so capsules can't roll in
        d.box(ClawLayout.CHUTE_X1, y0, ClawLayout.CHUTE_Z0, ClawLayout.CHUTE_X1 + t, y0 + 0.22f, ClawLayout.CHUTE_Z1, ACRYLIC);
        d.box(ClawLayout.CHUTE_X0, y0, ClawLayout.CHUTE_Z0, ClawLayout.CHUTE_X1, y0 + 0.22f, ClawLayout.CHUTE_Z0 + t, ACRYLIC);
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
        final int light, overlay;

        Draw(PoseStack pose, VertexConsumer vc, int light, int overlay) {
            this.pose = pose;
            this.vc = vc;
            this.light = light;
            this.overlay = overlay;
        }

        void box(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
            quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, argb);   // up
            quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, argb);  // down
            quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, argb);   // front (+z)
            quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, argb);  // back (-z)
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, argb);   // right (+x)
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, argb);  // left (-x)
        }

        /** Emits a quad, flipping the winding if needed so it faces along the given normal. */
        void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                  float dx, float dy, float dz, float nx, float ny, float nz, int argb) {
            Vector3f e1 = new Vector3f(cx - ax, cy - ay, cz - az);
            Vector3f e2 = new Vector3f(dx - bx, dy - by, dz - bz);
            Vector3f cr = e1.cross(e2);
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

        /** A two-tone sphere: colored top half, white bottom half. */
        void capsule(float cx, float cy, float cz, int topColor, float spin) {
            float r = ClawLayout.CAPSULE_R;
            int stacks = 8, slices = 12;
            for (int i = 0; i < stacks; i++) {
                float t0 = (float) Math.PI * i / stacks, t1 = (float) Math.PI * (i + 1) / stacks;
                int color = i < stacks / 2 ? topColor : 0xFFF8F8F6;
                for (int j = 0; j < slices; j++) {
                    float p0 = (float) (2 * Math.PI * j / slices + Math.toRadians(spin));
                    float p1 = (float) (2 * Math.PI * (j + 1) / slices + Math.toRadians(spin));
                    float[] a = sph(t0, p0), b = sph(t0, p1), c = sph(t1, p1), e = sph(t1, p0);
                    float tm = (t0 + t1) / 2, pm = (p0 + p1) / 2;
                    float[] n = sph(tm, pm);
                    quad(cx + a[0] * r, cy + a[1] * r, cz + a[2] * r, cx + b[0] * r, cy + b[1] * r, cz + b[2] * r,
                            cx + c[0] * r, cy + c[1] * r, cz + c[2] * r, cx + e[0] * r, cy + e[1] * r, cz + e[2] * r,
                            n[0], n[1], n[2], color);
                }
            }
        }

        private static float[] sph(float theta, float phi) {
            return new float[]{(float) (Math.sin(theta) * Math.cos(phi)), (float) Math.cos(theta), (float) (Math.sin(theta) * Math.sin(phi))};
        }
    }
}
