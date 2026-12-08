package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Peregrine;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.fx.Fx;
import net.peregrine.client.core.fx.Preview;
import net.peregrine.client.core.settings.ChoiceSetting;
import net.peregrine.client.core.settings.ColorSetting;

/**
 * Whole looks in one press: each preset turns on the effects that suit it and sets their style
 * and colors to match (halo, trail, jump rings, hits, kills, hand aura, target ring, ambience).
 * Every effect can still be changed by hand afterwards.
 */
public final class EffectPresets extends Module {

    /** A look: its name, its main and second colors, and a style for each effect. */
    private static final class Look {
        final String name;
        final int main, second;
        final int halo, trail, jump, hit, kill, aura, target, ambience;

        Look(String name, int main, int second, int halo, int trail, int jump, int hit, int kill, int aura, int target, int ambience) {
            this.name = name;
            this.main = main;
            this.second = second;
            this.halo = halo;
            this.trail = trail;
            this.jump = jump;
            this.hit = hit;
            this.kill = kill;
            this.aura = aura;
            this.target = target;
            this.ambience = ambience;
        }
    }

    //                         name       main        second      halo trail jump hit kill aura target amb
    private static final Look[] LOOKS = {
        new Look("Angel", 0xFFFFE6A8, 0xFFFFFFFF, 0, 1, 4, 1, 1, 3, 1, 3),
        new Look("Inferno", 0xFFFF7A2E, 0xFFFFD06A, 2, 3, 3, 0, 3, 0, 2, 1),
        new Look("Frost", 0xFF8FE3FF, 0xFFE6FBFF, 2, 2, 2, 3, 0, 2, 0, 2),
        new Look("Void", 0xFFA45CFF, 0xFFFF6AD5, 3, 0, 1, 4, 2, 1, 3, 3),
    };

    public final ChoiceSetting look = add(new ChoiceSetting("look", "Look", 0, names()));

    /** The look last put on the effects (-1: none yet), so a new pick is put on while this is on. */
    private int applied = -1;

    public EffectPresets() {
        super("effect_presets", "Effect presets", "Whole looks in one switch: Angel, Inferno, Frost or Void", Category.VISUALS, false);
    }

    private static String[] names() {
        String[] n = new String[LOOKS.length];
        for (int i = 0; i < n.length; i++) {
            n[i] = LOOKS[i].name;
        }
        return n;
    }

    @Override
    protected void onEnable() {
        use(LOOKS[look.index]);
        applied = look.index;
    }

    @Override
    protected void onDisable() {
        allOff();
        applied = -1;
    }

    @Override
    public void tick(Platform p) {
        if (applied != look.index) {
            use(LOOKS[look.index]);
            applied = look.index;
        }
    }

    private static final String[] EFFECTS = {"halo", "trail", "jump_circles", "hit_effects", "kill_effects", "hand_aura", "target_ring", "ambience"};

    private void use(Look l) {
        Peregrine pg = Peregrine.get();
        int[] styles = {l.halo, l.trail, l.jump, l.hit, l.kill, l.aura, l.target, l.ambience};
        for (int i = 0; i < EFFECTS.length; i++) {
            Module m = pg.module(EFFECTS[i]);
            if (m == null) {
                continue;
            }
            for (net.peregrine.client.core.settings.Setting s : m.settings()) {
                if (s instanceof ChoiceSetting && "style".equals(s.id)) {
                    ChoiceSetting c = (ChoiceSetting) s;
                    c.index = Math.max(0, Math.min(c.options.length - 1, styles[i]));
                } else if (s instanceof ColorSetting) {
                    ColorSetting c = (ColorSetting) s;
                    // the main color for most things; critical hits and second colors get the second
                    c.color = "crit_color".equals(s.id) || "color2".equals(s.id) ? l.second : l.main;
                    c.chroma = false;
                }
            }
            if (!m.enabled()) {
                m.setEnabled(true);
            }
        }
        pg.markDirty();
    }

    private void allOff() {
        Peregrine pg = Peregrine.get();
        for (String id : EFFECTS) {
            Module m = pg.module(id);
            if (m != null && m.enabled()) {
                m.setEnabled(false);
            }
        }
        pg.markDirty();
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /** The chosen look (each in turn while this is off): you with its halo, trail and jump ring, and sparks round you. */
    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        float cycle = 3.2f;
        float in = (t % cycle) / cycle;
        Look l;
        float fade;
        if (enabled()) {
            l = LOOKS[look.index];
            fade = 1f;
        } else {
            l = LOOKS[(int) Math.floor(t / cycle) % LOOKS.length];
            fade = Math.min(1f, Math.min(in * 6f, (1 - in) * 6f));
        }
        Preview.backdrop(d, bx, by, w, h, l.main);
        float gy = Preview.floor(by, h), cx = bx + w * 0.42f, ph = h * 0.6f, u = ph / 1.8f;
        // the look's light pooled on the floor round you
        Preview.sprite(d, Fx.GLOW, cx, gy, Math.min(w * 0.7f, 2.4f * u), 0.6f * u, 0, Fx.rgba(l.main, 0.35f * fade));
        // a hop, with a ring on take off and on landing
        float hop = in * 2 % 1f;
        float lift = (float) Math.max(0, Math.sin(hop * Math.PI)) * 0.18f * u;
        for (int j = 0; j < 2; j++) {
            float age = ((hop + j * 0.5f) % 1f);
            float r = (0.3f + age * 0.9f) * u;
            Preview.ring(d, Fx.RING, cx, gy, Math.min(r, w * 0.38f), 0.28f, Fx.rgba(l.main, (1 - age) * 0.85f * fade));
        }
        // the trail behind
        for (int i = 0; i < 10; i++) {
            float f = i / 10f;
            float tx = cx - 0.35f * u - f * 0.9f * u, ty = gy - 0.5f * u + (float) Math.sin(t * 3 + f * 4) * 0.05f * u;
            if (tx < bx + 6) {
                break;
            }
            Preview.sprite(d, Fx.GLOW, tx, ty, 0.34f * u * (1 - f), 0.34f * u * (1 - f), 0, Fx.rgba(l.main, (1 - f) * 0.95f * fade));
        }
        Preview.figure(d, p, cx, gy - lift, ph, 30f * (float) Math.sin(t * 0.5), t);
        // the halo
        float top = gy - lift - ph;
        Preview.sprite(d, Fx.GLOW, cx, top - 0.12f * u, 0.9f * u, 0.4f * u, 0, Fx.rgba(l.main, 0.5f * fade));
        Preview.ring(d, Fx.RING, cx, top - 0.12f * u, 0.3f * u, 0.3f, Fx.rgba(l.main, fade));
        Preview.ring(d, Fx.RING, cx, top - 0.12f * u, 0.3f * u, 0.3f, Fx.rgba(l.second, 0.6f * fade));
        // sparks drifting up round you
        for (int i = 0; i < 9; i++) {
            float life = (t * 0.4f + Preview.r(i)) % 1f;
            float sx = cx + (Preview.r(i + 20) - 0.5f) * 1.6f * u, sy = gy - life * ph * 1.1f;
            if (sy < by + 4) {
                continue;
            }
            Preview.sprite(d, Fx.STAR, sx, sy, 0.12f * u, 0.12f * u, t + i, Fx.rgba(i % 2 == 0 ? l.main : l.second,
                    (float) Math.sin(life * Math.PI) * 0.9f * fade));
        }
        // the look's name and colors on the right
        int tx = bx + Math.round(w * 0.66f);
        int ty = by + h / 2 - 8;
        if (tx + d.width(l.name) < bx + w - 4) {
            d.text(l.name, tx, ty, Fx.rgba(0xFFFFFF, fade), true);
            d.rect(tx, ty + 12, 14, 4, (l.main & 0xFFFFFF) | (Math.round(255 * fade) << 24));
            d.rect(tx + 16, ty + 12, 14, 4, (l.second & 0xFFFFFF) | (Math.round(255 * fade) << 24));
        }
    }
}
