package net.peregrine.client.core.modules;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import net.peregrine.client.core.Draw;
import net.peregrine.client.core.HudModule;
import net.peregrine.client.core.Platform;
import net.peregrine.client.core.settings.BoolSetting;
import net.peregrine.client.core.settings.ChoiceSetting;

/**
 * Position and facing, in every dimension (and on any server or Realm: it reads
 * your own position, so servers that hide F3 coordinates don't affect it).
 * Stacked or on one line, with each part switchable.
 */
public final class CoordsHud extends HudModule {

    private final ChoiceSetting layout = add(new ChoiceSetting("layout", "Layout", 0,
            "Stacked", "One line", "X Y Z on separate lines"));
    private final BoolSetting labels = add(new BoolSetting("labels", "Show labels", true));
    private final BoolSetting facing = add(new BoolSetting("facing", "Show facing", true));
    private final BoolSetting dimension = add(new BoolSetting("dimension", "Show dimension", true));
    private final BoolSetting biome = add(new BoolSetting("biome", "Show biome", false));
    private final BoolSetting other = add(new BoolSetting("other", "Show other dimension", false));
    private final ChoiceSetting decimals = add(new ChoiceSetting("decimals", "Decimals", 1, "None", "One", "Two"));

    public CoordsHud() {
        super("coords", "Coordinates", "XYZ, facing and dimension", true, 0f, 0.04f);
    }

    private static String dimensionName(String d) {
        if (d.endsWith("the_nether")) {
            return "Nether";
        }
        if (d.endsWith("the_end")) {
            return "The End";
        }
        if (d.endsWith("overworld") || d.isEmpty()) {
            return "Overworld";
        }
        String id = d.contains(":") ? d.substring(d.indexOf(':') + 1) : d;  // a modded dimension
        return id.isEmpty() ? "Overworld" : Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' ');
    }

    private record Part(String label, String value, String line) {
        Part(String label, String value) {
            this(label, value, label + " " + value);
        }
    }

    // Layout, panel and text all ask for the same values. Keep formatted text
    // while the inputs match, but always measure with the current font.
    private final List<Part> rows = new ArrayList<>(7);
    private double lastX, lastY, lastZ;
    private int precision;
    private boolean split, translated, showDimension;
    private String direction, world, area;

    private List<Part> parts(Platform p) {
        double x = p.x(), y = p.y(), z = p.z();
        String face = facing.value ? p.facing() : null;
        String dim = dimension.value || other.value ? p.dimension() : null;
        String region = biome.value ? p.biome() : null;
        boolean axes = layout.index == 2;
        if (!rows.isEmpty() && Double.compare(x, lastX) == 0 && Double.compare(y, lastY) == 0
                && Double.compare(z, lastZ) == 0 && precision == decimals.index && axes == split
                && translated == other.value && showDimension == dimension.value
                && Objects.equals(direction, face) && Objects.equals(world, dim) && Objects.equals(area, region)) {
            return rows;
        }
        rows.clear();
        lastX = x;
        lastY = y;
        lastZ = z;
        precision = decimals.index;
        split = axes;
        translated = other.value;
        showDimension = dimension.value;
        direction = face;
        world = dim;
        area = region;

        String f = precision == 0 ? "%.0f" : precision == 1 ? "%.1f" : "%.2f";
        if (axes) {
            rows.add(new Part("X", String.format(f, x)));
            rows.add(new Part("Y", String.format(f, y)));
            rows.add(new Part("Z", String.format(f, z)));
        } else {
            rows.add(new Part("XYZ", String.format(f + "  " + f + "  " + f, x, y, z)));
        }
        if (face != null) rows.add(new Part("Facing", face));
        if (showDimension) rows.add(new Part("In", dimensionName(dim)));
        if (region != null) rows.add(new Part("Biome", BiomeHud.pretty(region)));
        if (translated && !dim.endsWith("the_end")) {
            boolean nether = dim.endsWith("the_nether");
            double k = nether ? 8 : 1 / 8.0;
            rows.add(new Part(nether ? "Overworld" : "Nether",
                    String.format("%.0f  %.0f", Math.floor(x * k), Math.floor(z * k))));
        }
        return rows;
    }

    private int partWidth(Draw d, Part part) {
        return d.width(labels.value ? part.line : part.value);
    }

    private static final int SEP = 10;  // space between parts on one line

    @Override
    public int width(Draw d, Platform p) {
        return width(d, parts(p));
    }

    private int width(Draw d, List<Part> parts) {
        int w = 0;
        if (layout.index == 1) {
            for (Part part : parts) {
                w += partWidth(d, part) + SEP;
            }
            w -= SEP;
        } else {
            for (Part part : parts) {
                w = Math.max(w, partWidth(d, part));
            }
        }
        return w + 8;
    }

    @Override
    public int height(Draw d, Platform p) {
        return height(d, parts(p).size());
    }

    private int height(Draw d, int count) {
        int lines = layout.index == 1 ? 1 : count;
        return lines * (d.lineHeight() + 2) + 4;
    }

    private void part(Draw d, int x, int y, Part part) {
        if (labels.value) {
            labelled(d, x, y, part.label, part.value);
        } else {
            d.text(part.value, x, y, net.peregrine.client.core.Theme.TEXT, true);
        }
    }

    @Override
    public void render(Draw d, Platform p, int x, int y) {
        List<Part> parts = parts(p);
        panel(d, x, y, width(d, parts), height(d, parts.size()));
        if (layout.index == 1) {
            int lx = x + 4;
            for (Part part : parts) {
                part(d, lx, y + 4, part);
                lx += partWidth(d, part) + SEP;
            }
            return;
        }
        int ly = y + 4;
        for (Part part : parts) {
            part(d, x + 4, ly, part);
            ly += d.lineHeight() + 2;
        }
    }
}
