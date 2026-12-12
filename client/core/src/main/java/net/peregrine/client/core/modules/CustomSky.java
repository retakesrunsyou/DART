package net.peregrine.client.core.modules;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
    public final ChoiceSetting detail = add(new ChoiceSetting("detail", "Texture detail", 1, "Low", "Balanced", "High"));
    public final SliderSetting brightness = add(new SliderSetting("brightness", "Brightness", 30f, 150f, 5f, 100f, "%.0f%%"));
    public final SliderSetting speed = add(new SliderSetting("speed", "Animation speed", 10f, 300f, 5f, 50f, "%.0f%%"));
    public final BoolSetting turning = add(new BoolSetting("turning", "Rotate with time", false));
    public final BoolSetting moon = add(new BoolSetting("moon", "Realistic moon", true));
    public final BoolSetting sun = add(new BoolSetting("sun", "Realistic sun by day", true));
    public final BoolSetting clouds = add(new BoolSetting("clouds", "Sky clouds", true));
    public final BoolSetting daytime = add(new BoolSetting("daytime", "Show during day", false));

    private final Map<String, String> loaded = new HashMap<String, String>();
    private int preloaded;
    private int previewArt = -1;
    private String previewImage, previewFeatureImage;
    private Platform platform;
    private int shownArt = -1, shownSize;
    private int nextPart;
    private String[] paintedTextures;
    private Future<Path> paintJob;
    private Path paintedDirectory;
    private boolean paintFailed;
    private static final int[] FACE_SIZES = {768, 1024, 1536};
    private static final ExecutorService SKY_PAINTER = Executors.newSingleThreadExecutor(job -> {
        Thread worker = new Thread(job, "DART sky preparation");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        return worker;
    });

    private static final java.util.Set<Path> REQUESTED_PREVIEWS = new java.util.HashSet<Path>();
    private static final java.util.concurrent.ExecutorService PREVIEW_PAINTER =
            java.util.concurrent.Executors.newSingleThreadExecutor(job -> {
                Thread worker = new Thread(job, "DART sky preview");
                worker.setDaemon(true);
                worker.setPriority(Thread.MIN_PRIORITY);
                return worker;
            });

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
        if (platform != p || Skies.loader == null) {
            platform = p;
            Skies.loader = name -> load(p, name);
        }
        int art = sky.index - Skies.OWN.length;
        int faceSize = FACE_SIZES[detail.index];
        if (art != shownArt || art >= 0 && faceSize != shownSize) {
            releasePainted(p);
            shownArt = art;
            shownSize = faceSize;
        }
        if (art < 0) {
            Skies.sky = sky.index;
            return;
        }
        if (preparePainted(p, art, faceSize)) {
            Skies.paintedParts = paintedTextures;
            Skies.sky = sky.index;
        }
    }

    /** Keeps Minecraft's own sky visible until every part is ready. Uploads one texture per tick. */
    private boolean preparePainted(Platform p, int art, int faceSize) {
        if (paintFailed) {
            return false;
        }
        if (paintJob == null) {
            paintedTextures = new String[SkyArt.FEATURE + 1];
            Path folder = p.configFile().resolveSibling("peregrine-sky").resolve("faces-" + faceSize);
            paintJob = SKY_PAINTER.submit(() -> {
                SkyArt.paint(art, folder, faceSize);
                return folder;
            });
            return false;
        }
        if (paintedDirectory == null) {
            if (!paintJob.isDone()) {
                return false;
            }
            try {
                paintedDirectory = paintJob.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                paintFailed = true;
                return false;
            } catch (ExecutionException e) {
                System.err.println("[DART Client] Couldn't paint the sky: " + e.getCause());
                paintFailed = true;
                return false;
            }
        }
        while (nextPart <= SkyArt.FEATURE && !SkyArt.hasPart(art, nextPart)) {
            nextPart++;
        }
        if (nextPart > SkyArt.FEATURE) {
            return true;
        }
        String id = p.loadImage(paintedDirectory.resolve(SkyArt.fileName(art, nextPart)));
        if (id == null) {
            paintFailed = true;
            return false;
        }
        paintedTextures[nextPart++] = id;
        return false;
    }

    private void releasePainted(Platform p) {
        Skies.sky = -1;
        Skies.paintedParts = null;
        if (paintJob != null) {
            paintJob.cancel(false);
        }
        if (paintedTextures != null && p != null) {
            for (String id : paintedTextures) {
                if (id != null) {
                    p.unloadImage(id);
                }
            }
        }
        paintJob = null;
        paintedTextures = null;
        paintedDirectory = null;
        nextPart = 0;
        paintFailed = false;
    }

    @Override
    protected void onEnable() {
        preloaded = 0;
    }

    @Override
    protected void onDisable() {
        releasePainted(platform);
        shownArt = -1;
    }

    /** A sky picture as a texture, loaded from DART Client's own files (never a resource pack's). */
    private String load(Platform p, String name) {
        if (loaded.containsKey(name)) {
            return loaded.get(name);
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
     * Show a small horizon panorama for painted skies, or the actual animated atlas for built skies.
     */
    @Override
    public void preview(Draw d, Platform p, int x, int y, int w, int h, float t) {
        d.roundRect(x, y, w, h, 4, 0xFF07080C);
        int art = sky.index - Skies.OWN.length;
        try {
            t *= speed.value / 100f;
            if (art >= 0) {
                drawPaintedPreview(d, p, art, x, y, w, h, t);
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
                    case 3:
                        Skies.previewBlackHole(d, x, y, w, h, t);
                        break;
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

    private void drawPaintedPreview(Draw d, Platform p, int art, int x, int y, int w, int h, float t) {
        if (art != previewArt) {
            if (previewImage != null) {
                p.unloadImage(previewImage);
            }
            if (previewFeatureImage != null) {
                p.unloadImage(previewFeatureImage);
            }
            previewArt = art;
            previewImage = previewFeatureImage = null;
        }
        Path directory = p.configFile().resolveSibling("peregrine-sky").resolve("previews");
        if (previewImage == null) {
            Path file = directory.resolve(SkyArt.previewName(art));
            if (Files.isRegularFile(file)) {
                previewImage = p.loadImage(file);
                Path feature = directory.resolve(SkyArt.previewFeatureName(art));
                if (previewImage != null && Files.isRegularFile(feature)) {
                    previewFeatureImage = p.loadImage(feature);
                }
            } else if (REQUESTED_PREVIEWS.add(file)) {
                PREVIEW_PAINTER.execute(() -> {
                    try {
                        SkyArt.paintPreview(art, file);
                    } catch (java.io.IOException | RuntimeException failure) {
                        System.err.println("[DART Client] Couldn't paint the sky preview: " + failure.getMessage());
                    }
                });
            }
        }
        if (previewImage == null) {
            String title = SkyArt.NAMES[art];
            d.text(d.trim(title, w - 14), x + 8, y + h / 2 - 4, Theme.MUTED, false);
            return;
        }

        float span = Math.max(0.35f, Math.min(0.9f, (w - 2f) / (h - 2f) / 4f));
        float start = SkyArt.DAY[art] ? (1f - span) / 2f : (t * 0.012f) % 1f;
        int tint = net.peregrine.client.core.fx.Fx.rgba(0xFFFFFF, Math.min(1f, brightness.value / 100f));
        int width = w - 2;
        if (start + span <= 1f) {
            d.texture(previewImage, x + 1, y + 1, width, h - 2, start, 0, start + span, 1, tint);
        } else {
            int left = Math.round(width * (1f - start) / span);
            if (left > 0) {
                d.texture(previewImage, x + 1, y + 1, left, h - 2, start, 0, 1, 1, tint);
            }
            if (left < width) {
                d.texture(previewImage, x + 1 + left, y + 1, width - left, h - 2, 0, 0, start + span - 1f, 1, tint);
            }
        }
        if (previewFeatureImage != null) {
            previewFeature(d, previewFeatureImage, art, x, y, w, h, t);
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

}
