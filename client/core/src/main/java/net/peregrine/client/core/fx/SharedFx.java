package net.peregrine.client.core.fx;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.peregrine.client.core.Module;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.modules.Halo;
import net.peregrine.client.core.modules.Trail;

/**
 * Halos and trails other DART Client players see on you, and you on them. Your halo and trail
 * (style and colour, nothing else) go to the DART Client service along with your cape, as a short
 * code like "h0ffe08a;t01r"; other players' codes come back when the game asks about the players
 * it can see, and their halos and trails are drawn on them here.
 */
public final class SharedFx {

    private SharedFx() {
    }

    /** uuid (no dashes, lower case) -> their code. */
    public static final Map<String, String> REMOTE = new ConcurrentHashMap<String, String>();
    /** Set by the cosmetics settings. */
    public static volatile boolean share = true, showOthers = true;

    /** Your code: what you'd like others to see, or "" for nothing. */
    public static String mine() {
        if (!share) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        Module h = Peregrine.get().module("halo"), t = Peregrine.get().module("trail");
        if (h instanceof Halo && h.enabled()) {
            Halo m = (Halo) h;
            b.append('h').append(m.style.index).append(col(m.color));
        }
        if (t instanceof Trail && t.enabled()) {
            Trail m = (Trail) t;
            if (b.length() > 0) {
                b.append(';');
            }
            b.append('t').append(m.style.index).append(m.height.index).append(col(m.color));
        }
        return b.toString();
    }

    private static String col(net.peregrine.client.core.settings.ColorSetting c) {
        return c.chroma ? "r" : String.format("%06x", c.color & 0xFFFFFF);
    }

    // ------------------------------------------------------------------ telling the service

    private static String sent;
    private static String pending;
    private static long changedAt;
    private static long nextCheck;

    /** A setting is shared once it has settled for a few seconds. */
    public static void tick() {
        long time = System.nanoTime();
        if (nextCheck != 0 && time - nextCheck < 0) {
            return;
        }
        nextCheck = time + 500_000_000L;
        String now = mine();
        if (!now.equals(pending)) {
            pending = now;
            changedAt = time;
        }
        if (!now.equals(sent) && time - changedAt > 4_000_000_000L) {
            sent = now;
            net.peregrine.client.core.modules.Cosmetics.announceEffects();
        }
    }

    // ------------------------------------------------------------------ drawing others

    private static final class Look {
        int halo = -1, haloRgb;
        boolean haloRainbow;
        int trail = -1, trailHeight, trailRgb;
        boolean trailRainbow;
    }

    private static final Map<String, Look> LOOKS = new HashMap<String, Look>();
    private static final Map<String, Trail.Track> TRACKS = new HashMap<String, Trail.Track>();

    /** A code made sense of (anything odd in it is skipped). */
    static Look parse(String code) {
        Look l = LOOKS.get(code);
        if (l != null) {
            return l;
        }
        l = new Look();
        for (String part : code.split(";")) {
            try {
                if (part.matches("h[0-9](r|[0-9a-f]{6})")) {
                    l.halo = Math.min(Halo.STYLES.length - 1, part.charAt(1) - '0');
                    l.haloRainbow = part.charAt(2) == 'r';
                    l.haloRgb = l.haloRainbow ? 0xFFFFFF : Integer.parseInt(part.substring(2, 8), 16);
                } else if (part.matches("t[0-9][0-2](r|[0-9a-f]{6})")) {
                    l.trail = Math.min(Trail.STYLES.length - 1, part.charAt(1) - '0');
                    l.trailHeight = Math.min(2, part.charAt(2) - '0');
                    l.trailRainbow = part.charAt(3) == 'r';
                    l.trailRgb = l.trailRainbow ? 0xFFFFFF : Integer.parseInt(part.substring(3, 9), 16);
                }
            } catch (RuntimeException e) {
                // a bad part: leave it out
            }
        }
        if (LOOKS.size() > 200) {
            LOOKS.clear();
        }
        LOOKS.put(code, l);
        return l;
    }

    private static int rainbow(double t) {
        float h = (float) (t / 4 - Math.floor(t / 4));
        return java.awt.Color.HSBtoRGB(h, 0.75f, 1f) & 0xFFFFFF;
    }

    static void draw(Fx.Frame f) {
        if (!showOthers) {
            return;
        }
        for (int i = 0; i < f.others; i++) {
            String code = REMOTE.get(f.oId[i]);
            if (code == null || code.isEmpty() || f.oHidden[i]) {
                continue;
            }
            Look l = parse(code);
            if (l.halo >= 0) {
                Halo.drawOn(l.halo, l.haloRainbow ? rainbow(f.time) : l.haloRgb, 1f, f.ox[i], f.oy[i], f.oz[i], f.oh[i], f.time + i);
            }
            if (l.trail >= 0) {
                Trail.Track tr = TRACKS.get(f.oId[i]);
                if (tr == null) {
                    tr = new Trail.Track();
                    TRACKS.put(f.oId[i], tr);
                }
                tr.update(f, f.ox[i], f.oy[i], f.oz[i], f.oh[i], l.trailHeight, l.trail, 1.2f, 0.35f, null,
                        l.trailRainbow ? rainbow(f.time) : l.trailRgb, null, false);
            }
        }
        // forget trails of players no longer around
        if (TRACKS.size() > 0) {
            Iterator<Map.Entry<String, Trail.Track>> it = TRACKS.entrySet().iterator();
            while (it.hasNext()) {
                if (f.time - it.next().getValue().seen > 5) {
                    it.remove();
                }
            }
        }
    }
}
