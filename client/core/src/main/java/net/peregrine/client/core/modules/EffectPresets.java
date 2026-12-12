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
        new Look("Angel", 0xFFE9CFAA, 0xFFFFF0D8, 0, -1, 0, 0, -1, -1, -1, -1),
        new Look("Inferno", 0xFFCC653B, 0xFFF5BB78, -1, 3, -1, 0, 0, -1, -1, -1),
        new Look("Frost", 0xFF85B5CE, 0xFFE0F0F2, -1, 0, 0, 3, -1, -1, 0, -1),
        new Look("Void", 0xFF8876AE, 0xFFD4A4BE, -1, 0, -1, 4, 2, -1, 0, -1),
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
        if (applied >= 0) {
            turnOff(LOOKS[applied]);
        }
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

    private static int[] styles(Look l) {
        return new int[] {l.halo, l.trail, l.jump, l.hit, l.kill, l.aura, l.target, l.ambience};
    }

    private void use(Look l) {
        Peregrine pg = Peregrine.get();
        int[] styles = styles(l);
        for (int i = 0; i < EFFECTS.length; i++) {
            Module m = pg.module(EFFECTS[i]);
            if (m == null) {
                continue;
            }
            if (styles[i] < 0) {
                m.setEnabled(false);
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

    private void turnOff(Look l) {
        Peregrine pg = Peregrine.get();
        int[] styles = styles(l);
        for (int i = 0; i < EFFECTS.length; i++) {
            Module m = pg.module(EFFECTS[i]);
            if (styles[i] >= 0 && m != null && m.enabled()) {
                m.setEnabled(false);
            }
        }
        pg.markDirty();
    }

    @Override
    public boolean hasPreview() {
        return true;
    }

    /** Shows the movement and contact effects in the selected look. */
    @Override
    public void preview(Draw d, Platform p, int bx, int by, int w, int h, float t) {
        Look l = LOOKS[look.index];
        Preview.backdrop(d, bx, by, w, h, l.main);
        float gy = Preview.floor(by, h), cx = bx + w * 0.47f, ph = h * 0.6f, u = ph / 1.8f;
        float phase = (t % 2.4f) / 2.4f;
        float hop = Math.min(1, phase * 3);
        float lift = l.jump < 0 ? 0 : (float) Math.sin(hop * Math.PI) * 0.16f * u;
        if (l.jump >= 0 && hop < 1) {
            float r = (0.28f + hop * 0.83f) * u;
            Preview.ring(d, Fx.RING, cx, gy, r, 0.28f, Fx.rgba(l.main, (1 - hop) * 0.72f));
        }
        if (l.trail >= 0) {
            for (int i = 7; i >= 0; i--) {
                float k = i / 8f;
                float tailX = cx - u * (0.25f + k);
                float tailY = gy - lift - u * (0.6f - 0.2f * k) + (float) Math.sin(t * 2 + k * 4) * 0.06f * u;
                if (tailX > bx + 7) {
                    boolean ember = l.trail == 3;
                    Preview.sprite(d, ember ? Fx.GLOW : Fx.TRAIL, tailX, tailY, (ember ? 0.12f : 0.18f) * u,
                            (0.05f + (1 - k) * 0.08f) * u, ember ? 0 : -0.12f,
                            Fx.rgba(l.main, (1 - k) * 0.72f));
                }
            }
        }
        Preview.figure(d, p, cx, gy - lift, ph, -22 + 10f * (float) Math.sin(t * 0.7), t);
        if (l.halo >= 0) {
            Preview.ring(d, Fx.RING, cx, gy - lift - ph - 0.13f * u, 0.32f * u, 0.32f, Fx.rgba(l.main, 0.9f));
        }
        float impact = (phase - 0.47f) * 5f;
        if (impact >= 0 && impact < 1) {
            float x = Math.min(bx + w - 14, cx + 0.73f * u), y = gy - 0.90f * u;
            if (l.hit == 4) {
                float s = 0.95f * u;
                Preview.sprite(d, Fx.SLASH, x, y, s, s, -0.55f, Fx.rgba(l.second, 1 - impact));
            } else {
                for (int i = 0; i < 5; i++) {
                    float a = 0.6f + i * 1.16f, r = impact * 0.48f * u;
                    Preview.sprite(d, l.hit == 3 ? Fx.PIXEL : Fx.SPARK,
                            x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r,
                            0.17f * u, 0.07f * u, a, Fx.rgba(l.second, (1 - impact) * 0.85f));
                }
            }
        }
    }
}
