package net.peregrine.client.core.modules;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.Theme;
import net.peregrine.client.core.Draw;
import net.peregrine.client.core.SkyArt;
import net.peregrine.client.core.Skies;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.SliderSetting;

/**
 * Custom sky: replaces the night sky with one of DART Client's skies, and Minecraft's square sun
 * and moon with real-looking ones. The pictures are
 * loaded straight from DART Client's own files (copied once to DART Client's folder), not through
 * Minecraft's resources, so no resource pack can replace or break them.
 */
public final class CustomSky extends Module {

    public final ChoiceSetting sky = add(new ChoiceSetting("sky", "Sky", 0, Skies.NAMES));
    public final SliderSetting brightness = add(new SliderSetting("brightness", "Brightness", 30f, 150f, 5f, 100f, "%.0f%%"));
    public final SliderSetting speed = add(new SliderSetting("speed", "Animation speed", 10f, 300f, 5f, 50f, "%.0f%%"));
    public final BoolSetting turning = add(new BoolSetting("turning", "Rotate with time", false));
    public final BoolSetting moon = add(new BoolSetting("moon", "Realistic moon", true));
    public final BoolSetting sun = add(new BoolSetting("sun", "Realistic sun by day", true));
    public final BoolSetting clouds = add(new BoolSetting("clouds", "Night clouds", true));
    public final BoolSetting daytime = add(new BoolSetting("daytime", "Show during day", false));

    private final Map<String, String> loaded = new HashMap<String, String>();
    private int preloaded;

    public CustomSky() {
        super("custom_sky", "Custom sky", "Painted skies, stars, sun, moon and sky effects",
                Category.VISUALS, false);
    }

    @Override
    public void tick(Platform p) {
        apply(p);
        // load the pictures a couple per tick, so turning it on never freezes the game
        if (preloaded < Skies.TEXTURES.length) {
            for (int i = 0; i < 2 && preloaded < Skies.TEXTURES.length; i++) {
                load(p, Skies.TEXTURES[preloaded++]);
            }
        }
    }

    private void apply(final Platform p) {
        Skies.brightness = brightness.value / 100f;
        Skies.speed = speed.value / 100f;
        Skies.moon = moon.value;
        Skies.sun = sun.value;
        Skies.clouds = clouds.value;
        Skies.daytime = daytime.value;
        Skies.turning = turning.value;
        Skies.moonPhase = (int) Math.floorMod(p.worldDay() - 1, 8L);
        Skies.day = p.worldDay();
        Skies.loader = name -> load(p, name);
        Skies.sky = sky.index;
        // switched to another painted sky (or away from one): let the old one's pictures go
        int art = Skies.painted();
        if (art != shownArt) {
            release(p, shownArt);
            shownArt = art;
        }
    }

    private int shownArt = -1;

    /** Frees a painted sky's pictures (they're big): they're loaded again from disk if it's picked again. */
    private void release(Platform p, int art) {
        if (art < 0) {
            return;
        }
        for (int f = 0; f <= SkyArt.FEATURE; f++) {
            String id = loaded.remove("painted:" + art + ":" + f);
            if (id != null) {
                p.unloadImage(id);
            }
        }
    }

    @Override
    protected void onEnable() {
        preloaded = 0;
    }

    @Override
    protected void onDisable() {
        Skies.sky = -1;
        Platform p = net.peregrine.client.core.Peregrine.get().platform();
        if (p != null) {
            release(p, shownArt);
        }
        shownArt = -1;
    }

    /** Painted skies being painted in the background, and ones that failed. */
    private static final java.util.Set<Integer> painting = java.util.Collections.synchronizedSet(new java.util.HashSet<Integer>());
    private static final java.util.Set<Integer> failed = java.util.Collections.synchronizedSet(new java.util.HashSet<Integer>());
    private static final int FACE = 1536;

    /** A face of a painted sky: loaded once it's on disk, otherwise painted in the background first (null until then). */
    private String painted(final Platform p, String name) {
        String[] part = name.split(":");
        final int art = Integer.parseInt(part[1]);
        int face = Integer.parseInt(part[2]);
        final Path dir = p.configFile().resolveSibling("peregrine-sky");
        Path f = dir.resolve(SkyArt.fileName(art, face));
        if (Files.exists(f) && !painting.contains(art)) {
            String id = p.loadImage(f);
            if (id != null) {
                loaded.put(name, id);
            }
            return id;
        }
        if (!failed.contains(art) && painting.add(art)) {
            Thread t = new Thread(() -> {   // paints a few faces at once on its own helpers
                try {
                    SkyArt.paint(art, dir, FACE);
                } catch (Throwable e) {
                    failed.add(art);
                    System.err.println("[DART Client] couldn't paint the sky: " + e);
                } finally {
                    painting.remove(art);
                }
            }, "DART Client sky painter");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        }
        return null;
    }

    /** A sky picture as a texture, loaded from DART Client's own files (never a resource pack's). */
    private String load(Platform p, String name) {
        if (loaded.containsKey(name)) {
            return loaded.get(name);
        }
        if (name.startsWith("painted:")) {
            return painted(p, name);
        }
        String id = null;
        try (InputStream in = CustomSky.class.getResourceAsStream("/assets/peregrine-client/textures/sky/" + name)) {
            if (in != null) {
                Path dir = p.configFile().resolveSibling("peregrine-sky");
                Files.createDirectories(dir);
                Path f = dir.resolve(name);
                byte[] data = readAll(in);
                if (!Files.exists(f) || Files.size(f) != data.length) {
                    Path tmp = dir.resolve(name + ".tmp");
                    Files.write(tmp, data);
                    Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
                }
                id = p.loadImage(f);
            }
        } catch (Exception e) {
            id = null;  // fall back to the picture's resource id
        }
        loaded.put(name, id);
        return id;
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /**
     * The chosen sky. A painted one is shown as a strip round the horizon, slowly turning, with
     * its clouds drifting over it; the built ones show their main picture over a starry dark.
     */
    @Override
    public void preview(Draw d, Platform p, int x, int y, int w, int h, float t) {
        d.roundRect(x, y, w, h, 4, 0xFF07080C);
        int art = sky.index - Skies.OWN.length;
        try {
            if (art >= 0) {
                String[] ids = new String[SkyArt.FEATURE + 1];
                boolean ready = true;
                boolean band = SkyArt.CLOUDS[art], wisps = SkyArt.WISPS[art], feat = SkyArt.feature(art);
                for (int f = 0; f <= SkyArt.FEATURE; f++) {
                    boolean side = f == 0 || f == 1 || f == 4 || f == 5;
                    boolean need = side || (f == SkyArt.BAND && band) || (wisps && f - SkyArt.WISP0 >= 0 && f - SkyArt.WISP0 < 6
                            && side(f - SkyArt.WISP0)) || (f == SkyArt.FEATURE && feat);
                    if (!need) {
                        continue;
                    }
                    ids[f] = load(p, "painted:" + art + ":" + f);
                    ready &= ids[f] != null;
                }
                if (!ready) {
                    String msg = "Painting this sky\u2026";
                    d.text(msg, x + (w - d.width(msg)) / 2, y + h / 2 - 4, Theme.MUTED, false);
                    return;
                }
                // round the horizon: +x, +z, -x, -z, each a square, the top part (sky) shown
                int[] ring = {0, 4, 1, 5};
                float fw = h / 0.56f;                       // a face's width on screen
                float v0 = 0.02f, v1 = 0.58f;
                float off = SkyArt.DAY[art] ? 0.6f : (t * 0.03f) % 4f;   // night skies turn
                strip(d, ids, 0, ring, x, y, w, h, fw, off, v0, v1, 0xFFFFFFFF);
                if (wisps) {
                    // the gas flows over it at its own pace, breathing
                    float flow = (t * (art == 1 ? 0.09f : art == 7 ? -0.06f : 0.05f)) % 4f;
                    float breathe = 0.78f + 0.22f * (float) Math.sin(t * (art == 1 ? 0.35 : 0.22));
                    strip(d, ids, SkyArt.WISP0, ring, x, y, w, h, fw, off + flow + 4f, v0, v1,
                            net.peregrine.client.core.fx.Fx.rgba(0xFFFFFF, breathe));
                }
                if (band) {
                    float drift = (t * 0.0016f * (art == 10 ? 20 : 5)) % 1f;
                    float top = y + h * (0.05f - v0) / (v1 - v0), bot = y + h * (0.535f - v0) / (v1 - v0);
                    for (int k = -1; k <= (int) (w / fw) + 5; k++) {
                        float fx = x + (k - off) * fw;
                        float l = Math.max(fx, x + 1), r = Math.min(fx + fw, x + w - 1);
                        if (r - l < 1) {
                            continue;
                        }
                        float ua = (l - fx) / fw, ub = (r - fx) / fw;
                        float u0 = (((((k % 4) + 4) % 4) + 1) * 0.25f) - 0.125f;
                        bandSlice(d, ids[SkyArt.BAND], l, r - l, top, bot, u0 - drift + ua * 0.25f, (ub - ua) * 0.25f);
                    }
                }
                if (feat) {
                    previewFeature(d, ids[SkyArt.FEATURE], art, x, y, w, h, t);
                }
            } else {
                // a few faint stars, then the sky's own picture
                for (int i = 0; i < 70; i++) {
                    float sx = net.peregrine.client.core.fx.Preview.r(i), sy = net.peregrine.client.core.fx.Preview.r(i + 70);
                    float tw = 0.5f + 0.5f * (float) Math.sin(t * (1 + sx * 3) + i);
                    int a = Math.round(255 * (0.25f + 0.6f * net.peregrine.client.core.fx.Preview.r(i + 140)) * tw);
                    d.rect(x + Math.round(sx * w), y + Math.round(sy * h), 1, 1, (a << 24) | 0xFFFFFF);
                }
                String main = sky.index == 0 ? "milkyway.png" : sky.index == 1 ? "aurora.png" : sky.index == 2 ? "meteor.png"
                        : sky.index == 3 ? "blackhole.png" : "train.png";
                String id = Skies.T + main;
                switch (sky.index) {
                    case 1: {   // aurora curtains swaying
                        for (int i = 0; i < 3; i++) {
                            float sway = (float) Math.sin(t * 0.6 + i * 2) * 6;
                            d.texture(id, Math.round(x + 8 + i * (w - 16) / 3f + sway), y + 4, Math.round((w - 16) / 3f), h - 10, 0, 0, 1, 1, 0xA0FFFFFF);
                        }
                        break;
                    }
                    case 3: {   // the black hole in the middle
                        int s = h - 8;
                        net.peregrine.client.core.fx.Preview.sprite(d, id, x + w / 2f, y + h / 2f, Math.min(w - 4, s * 1.6f), s, 0, 0xFFFFFFFF);
                        break;
                    }
                    case 2:
                    case 4: {   // streaks crossing now and then
                        for (int i = 0; i < 3; i++) {
                            float q = ((t * 0.5f + i * 0.37f) % 1f);
                            float sx = x + w * (0.2f + 0.6f * net.peregrine.client.core.fx.Preview.r(i + (int) (t * 0.5f + i * 0.37f) * 3));
                            net.peregrine.client.core.fx.Preview.sprite(d, id, Math.min(x + w - 24, sx + q * 40), y + 10 + q * (h - 20), 40, 6, 0.6f,
                                    net.peregrine.client.core.fx.Fx.rgba(0xFFFFFF, (1 - q) * 0.9f));
                        }
                        break;
                    }
                    default:
                        float o = (t * 0.01f) % 1f;   // the band drifting across
                        d.texture(id, x + 1, y + 1, w - 2, h - 2, o, 0, o + 0.6f, 1, 0xFFFFFFFF);
                        break;
                }
            }
        } finally {
            d.roundOutline(x, y, w, h, 4, Theme.HAIRLINE);
        }
    }

    private static boolean side(int f) {
        return f == 0 || f == 1 || f == 4 || f == 5;
    }

    /** One ring of four faces (from first) round the horizon, turned by off faces, clamped to the box. */
    private static void strip(Draw d, String[] ids, int first, int[] ring, int x, int y, int w, int h, float fw, float off,
            float v0, float v1, int argb) {
        off = ((off % 4f) + 4f) % 4f;
        for (int k = -1; k <= (int) (w / fw) + 5; k++) {
            float fx = x + (k - off) * fw;
            float l = Math.max(fx, x + 1), r = Math.min(fx + fw, x + w - 1);
            if (r - l < 1) {
                continue;
            }
            float ua = (l - fx) / fw, ub = (r - fx) / fw;
            int face = ring[((k % 4) + 4) % 4];
            d.texture(ids[first + face], Math.round(l), y + 1, Math.round(r - l), h - 2, ua, v0, ub, v1, argb);
        }
    }

    /** The newer skies' own picture in the preview: the planet, the eclipse, lightning, the two moons. */
    private static void previewFeature(Draw d, String id, int art, int x, int y, int w, int h, float t) {
        switch (art) {
            case 8: {
                float s = h * 0.95f;
                net.peregrine.client.core.fx.Preview.sprite(d, id, x + w * 0.62f + (float) Math.sin(t * 0.1) * 3, y + h * 0.45f, s, s,
                        (float) Math.sin(t * 0.2) * 0.03f, 0xFFFFFFFF);
                break;
            }
            case 9: {
                float s = h * 0.8f;
                net.peregrine.client.core.fx.Preview.sprite(d, id, x + w / 2f, y + h * 0.42f, s * 1.1f, s * 1.1f, -t * 0.1f, 0x99FFFFFF);
                net.peregrine.client.core.fx.Preview.sprite(d, id, x + w / 2f, y + h * 0.42f, s, s, t * 0.15f, 0xFFFFFFFF);
                break;
            }
            case 10: {
                long ms = (long) (t * 1000);
                long into = ms % 3200;
                if (into < 260) {
                    float f = into < 60 ? 1f : into < 120 ? 0.3f : 0.8f * (1 - (into - 120) / 140f);
                    d.rect(x + 1, y + 1, w - 2, h - 2, net.peregrine.client.core.fx.Fx.rgba(0xC8D8FF, Math.max(0, f) * 0.3f));
                    float bx = x + w * (0.2f + 0.6f * net.peregrine.client.core.fx.Preview.r((int) (ms / 3200)));
                    d.texture(id, Math.round(bx), y + 2, Math.round(h * 0.25f), Math.round(h * 0.6f), 0, 0, 1, 1,
                            net.peregrine.client.core.fx.Fx.rgba(0xFFFFFF, Math.min(1f, Math.max(0, f) * 1.4f)));
                }
                break;
            }
            case 11: {
                float a = h * 0.34f, b = h * 0.2f;
                net.peregrine.client.core.fx.Preview.sprite(d, id, x + w * 0.3f + (float) Math.sin(t * 0.06) * w * 0.08f, y + h * 0.3f, a, a,
                        0.4f, 0xFFBFF6EE);
                net.peregrine.client.core.fx.Preview.sprite(d, id, x + w * 0.7f + (float) Math.sin(t * 0.045 + 2) * w * 0.06f, y + h * 0.45f, b, b,
                        -0.8f, 0xFFFFC4E1);
                break;
            }
            default:
                break;
        }
    }

    /** The part of the cloud band from u0, span long (wrapping round), over x .. x + width. */
    private static void bandSlice(Draw d, String id, float fx, float fw, float top, float bot, float u0, float span) {
        u0 = ((u0 % 1f) + 1f) % 1f;
        float u1 = u0 + span;
        if (u1 <= 1f) {
            d.texture(id, Math.round(fx), Math.round(top), Math.round(fw), Math.round(bot - top), u0, 0, u1, 1, 0xFFFFFFFF);
        } else {
            float split = (1f - u0) / span;
            d.texture(id, Math.round(fx), Math.round(top), Math.round(fw * split), Math.round(bot - top), u0, 0, 1, 1, 0xFFFFFFFF);
            d.texture(id, Math.round(fx + fw * split), Math.round(top), Math.round(fw * (1 - split)), Math.round(bot - top), 0, 0,
                    u1 - 1f, 1, 0xFFFFFFFF);
        }
    }
}
