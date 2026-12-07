package net.peregrine.client.core.modules;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.SkyArt;
import net.peregrine.client.core.Skies;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.SliderSetting;

/**
 * Custom sky: replaces the night sky with one of Light Client's skies, and Minecraft's square sun
 * and moon with real-looking ones. The pictures are
 * loaded straight from Peregrine's own files (copied once to Peregrine's folder), not through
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
        for (int f = 0; f < 7; f++) {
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
                    System.err.println("[Peregrine] couldn't paint the sky: " + e);
                } finally {
                    painting.remove(art);
                }
            }, "Light Client sky painter");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        }
        return null;
    }

    /** A sky picture as a texture, loaded from Peregrine's own files (never a resource pack's). */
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
}
