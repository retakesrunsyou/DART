package net.peregrine.client.core.modules;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.HudModule;
import net.peregrine.client.core.Platform;

/** Where you'd come out in the other dimension: overworld / 8 in the Nether, x 8 back. */
public final class NetherCoordsHud extends HudModule {

    public NetherCoordsHud() {
        super("nether_coords", "Nether coordinates", "Matching Nether/Overworld coords",
                false, 0f, 0.66f);
    }

    private boolean inNether(Platform p) {
        return HudText.nether(p.dimension());
    }

    private long lastX, lastZ;
    private String position;

    private String value(Platform p) {
        double k = inNether(p) ? 8 : 0.125;
        long x = (long) Math.floor(p.x() * k), z = (long) Math.floor(p.z() * k);
        if (position == null || lastX != x || lastZ != z) {
            lastX = x;
            lastZ = z;
            position = x + "  " + z;
        }
        return position;
    }

    private String label(Platform p) {
        return inNether(p) ? "Overworld" : "Nether";
    }

    @Override
    public boolean hasContent(Platform p) {
        return HudText.portalDimension(p.dimension());
    }

    @Override
    public int width(Draw d, Platform p) {
        return d.width(label(p) + " " + value(p)) + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return d.lineHeight() + 6;
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        if (!hasContent(p)) {
            return;
        }
        panel(d, x, y, width(d, p), height(d, p));
        labelled(d, x + 4, y + 4, label(p), value(p));
    }
}
