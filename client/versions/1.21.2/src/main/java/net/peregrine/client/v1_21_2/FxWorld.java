package net.peregrine.client.v1_21_2;

import java.lang.ref.WeakReference;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.knife.Out;

/**
 * DART Client's world effects (trails, jump circles, hit and kill effects, halo, target ring,
 * motes) drawn into the world after the see-through pass, so blocks in front hide them. The
 * shared code builds the glowing quads; this only tells it where you, the camera and the player
 * you're fighting are, and hands the quads to the game. If anything here ever fails it turns
 * itself off for the session and the game carries on.
 */
public final class FxWorld {

    private static WeakReference<Entity> target = new WeakReference<Entity>(null);
    private static long targetAt;
    private static float lastHealth = -1;
    private static boolean lastCrit, counted;
    private static int lastTick = -1;
    private static long tickNs;
    private static boolean broken;
    private static net.minecraft.client.renderer.MultiBufferSource.BufferSource own;

    private FxWorld() {
    }

    /** You hit something (from the attack hook). */
    public static void attacked(Player player, Entity e) {
        if (broken || e == null) {
            return;
        }
        try {
            target = new WeakReference<Entity>(e);
            targetAt = System.currentTimeMillis();
            counted = false;
            lastHealth = e instanceof LivingEntity ? ((LivingEntity) e).getHealth() : -1;
            lastCrit = player.fallDistance > 0 && !player.onGround() && !player.onClimbable() && !player.isInWater()
                    && !player.isPassenger() && e instanceof LivingEntity;
            if (Fx.wanted()) {
                Fx.hit(e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), lastCrit);
            }
        } catch (Throwable t) {
            off(t);
        }
    }

    private static void off(Throwable t) {
        broken = true;
        System.err.println("[DART Client] world effects turned off: " + t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** Fills in this frame and builds the quads: false when there's nothing to draw. */
    private static boolean frame(double cx, double cy, double cz) {
        if (broken || !Fx.wanted()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return false;
        }
        // how far into the game tick this frame is, for smooth movement (ticks are 50 ms)
        long ns = System.nanoTime();
        if (p.tickCount != lastTick) {
            lastTick = p.tickCount;
            tickNs = ns;
        }
        double k = Math.max(0, Math.min(1, (ns - tickNs) / 5e7));
        Fx.Frame f = Fx.FRAME;
        f.camX = cx;
        f.camY = cy;
        f.camZ = cz;
        f.x = lerp(p.xo, p.getX(), k);
        f.y = lerp(p.yo, p.getY(), k);
        f.z = lerp(p.zo, p.getZ(), k);
        f.height = p.getBbHeight();
        f.onGround = p.onGround();
        f.firstPerson = mc.options.getCameraType().isFirstPerson();
        f.alive = p.isAlive() && !p.isSpectator();
        f.sneaking = p.isShiftKeyDown();
        f.lookYaw = (float) lerp(p.yRotO, p.getYRot(), k);
        f.lookPitch = (float) lerp(p.xRotO, p.getXRot(), k);
        f.fov = mc.options.fov().get();
        f.aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        f.leftHanded = p.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        f.handHidden = mc.options.hideGui;
        net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
        f.vx = v.x;
        f.vy = v.y;
        f.vz = v.z;
        // the player you're fighting
        Entity e = target.get();
        long since = System.currentTimeMillis() - targetAt;
        f.hasTarget = false;
        if (e != null && since < 5000 && e.level() == mc.level) {
            if (e instanceof LivingEntity) {
                LivingEntity le = (LivingEntity) e;
                float h = le.getHealth();
                if (lastHealth >= 0 && h < lastHealth - 0.01f && since < 3000) {
                    Fx.damage(e.getX(), e.getY() + e.getBbHeight() + 0.35, e.getZ(), lastHealth - h, lastCrit);
                }
                lastHealth = h;
                if (le.isDeadOrDying()) {
                    if (!counted) {
                        counted = true;
                        Fx.kill(e.getX(), e.getY(), e.getZ(), e.getBbWidth(), e.getBbHeight());
                    }
                } else if (!e.isRemoved()) {
                    f.hasTarget = true;
                }
            } else if (!e.isRemoved()) {
                f.hasTarget = true;
            }
            if (f.hasTarget) {
                f.tx = lerp(e.xo, e.getX(), k);
                f.ty = lerp(e.yo, e.getY(), k);
                f.tz = lerp(e.zo, e.getZ(), k);
                f.tw = e.getBbWidth();
                f.th = e.getBbHeight();
            }
        }
        // other players nearby, for their halos and trails (DART Client players who share them)
        f.others = 0;
        if (Fx.otherPlayersWanted()) {
            for (Player o : mc.level.players()) {
                if (o == p || f.others >= f.oId.length) {
                    continue;
                }
                double ddx = o.getX() - p.getX(), ddz = o.getZ() - p.getZ();
                if (ddx * ddx + ddz * ddz > 64 * 64) {
                    continue;
                }
                int i = f.others++;
                f.oId[i] = o.getUUID().toString().replace("-", "");
                f.ox[i] = lerp(o.xo, o.getX(), k);
                f.oy[i] = lerp(o.yo, o.getY(), k);
                f.oz[i] = lerp(o.zo, o.getZ(), k);
                f.oh[i] = o.getBbHeight();
                f.oHidden[i] = o.isInvisible() || o.isSpectator() || !o.isAlive();
            }
        }
        Out o = Fx.build();
        return o.verts > 0;
    }

    /** Draws this frame's effects; the pose is the camera's turn with the camera at 0, 0, 0. */
    public static void drawInto(PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, double cx, double cy, double cz) {
        try {
            if (!frame(cx, cy, cz)) {
                return;
            }
            PoseStack.Pose p = pose.last();
            Out out = Fx.OUT;
            // our own buffer, drawn right away: wherever this is called from, nothing waits on it
            if (own == null) {
                own = net.minecraft.client.renderer.MultiBufferSource.immediate(new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 18));
            }
            for (Out.Batch b : out.batches) {
                if (b.count == 0) {
                    continue;
                }
                boolean add = b.layer == Out.ADD;
                var rt = KnifeHand.type(b.texture, add);
                emit(p, own.getBuffer(rt), out, b.start, b.start + b.count, add);
                own.endBatch(rt);
            }
        } catch (Throwable t) {
            off(t);
        }
    }

    private static void emit(PoseStack.Pose p, com.mojang.blaze3d.vertex.VertexConsumer vc, Out out, int start, int end, boolean add) {
        float[] v = out.v;
        int[] c = out.c;
        for (int i = start; i < end; i++) {
            int o = i * 8;
            int argb = c[i];
            if (add) {   // added as light: the strength goes into the colour
                float a = (argb >>> 24) / 255f;
                argb = 0xFF000000 | Math.round(((argb >> 16) & 255) * a) << 16 | Math.round(((argb >> 8) & 255) * a) << 8
                        | Math.round((argb & 255) * a);
            }
            vc.addVertex(p, v[o], v[o + 1], v[o + 2])
                    .setColor(argb)
                    .setUv(v[o + 6], v[o + 7])
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(0xF000F0)
                    .setNormal(p, v[o + 3], v[o + 4], v[o + 5]);
        }
    }

}
