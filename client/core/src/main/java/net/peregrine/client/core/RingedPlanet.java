package net.peregrine.client.core;

/** Lighting and material for the ringed planet, in coordinates centred on its sky direction. */
final class RingedPlanet {
    static final double RADIUS = 0.146;
    static final double GLOBE_HALF = 0.18;
    static final double INNER_RING = 0.192, OUTER_RING = 0.373;
    static final double OPENING = 0.34, DEPTH = Math.sqrt(1 - OPENING * OPENING);
    static final double TILT = 0.24;
    private static final double COS_TILT = Math.cos(TILT), SIN_TILT = Math.sin(TILT);
    private static final double NX = SIN_TILT * DEPTH, NY = -COS_TILT * DEPTH, NZ = OPENING;
    private static final double LX = -0.73, LY = 0.35, LZ = -Math.sqrt(1 - LX * LX - LY * LY);
    private static final double LIGHT_NORMAL = NX * LX + NY * LY + NZ * LZ;

    private RingedPlanet() {
    }

    /** Left half is the ray-lit globe. Right half is the ring material, radius by orbital angle. */
    static byte[] atlas(int width, int height) {
        byte[] rgba = new byte[width * height * 4];
        int half = width / 2;
        for (int j = 0; j < height; j++) {
            double v = (j + 0.5) / height;
            double angle = v * 2 * Math.PI;
            double c = Math.cos(angle), s = Math.sin(angle);
            for (int i = 0; i < half; i++) {
                double u = (i + 0.5) / half;
                int globe = globe((2 * u - 1) * GLOBE_HALF, (1 - 2 * v) * GLOBE_HALF);
                write(rgba, (j * width + i) * 4, globe);
                double r = INNER_RING + (OUTER_RING - INNER_RING) * u;
                write(rgba, (j * width + i + half) * 4, rings(r, c, s));
            }
        }
        return rgba;
    }

    static int preview(double x, double y) {
        // The preview intersects the same plane, then composites the two surfaces in view order.
        double dx = x * 0.44, dy = y * 0.44;
        int globe = globe(dx, dy);
        double t = NZ / (NX * dx + NY * dy + NZ);
        if (t <= 0) {
            return globe;
        }
        double rx = t * (COS_TILT * dx + SIN_TILT * dy);
        double ry = (t - 1) / DEPTH;
        double r = Math.hypot(rx, ry);
        if (r <= INNER_RING || r >= OUTER_RING) {
            return globe;
        }
        int ring = rings(r, rx / r, ry / r);
        return t < 1 ? over(ring, globe) : over(globe, ring);
    }

    private static int globe(double dx, double dy) {
        double a = 1 + dx * dx + dy * dy;
        double hit = 1 - a * (1 - RADIUS * RADIUS);
        if (hit <= 0) {
            double edge = Math.hypot(dx, dy) - RADIUS / Math.sqrt(1 - RADIUS * RADIUS);
            double limb = Math.exp(-edge / 0.0018) * Math.max(0.13, 0.37 - 2.3 * dx + dy);
            return color(0.51, 0.66, 0.78, limb);
        }
        double t = (1 - Math.sqrt(hit)) / a;
        double px = t * dx, py = t * dy, pz = t - 1;
        double x = px / RADIUS, y = py / RADIUS, z = pz / RADIUS;
        double lat = -(NX * x + NY * y + NZ * z);
        double lon = Math.atan2(x, -z);
        double flow = lat * 29 + 0.34 * Math.sin(lon * 4 + lat * 9) + 0.16 * Math.sin(lon * 11 - lat * 6);
        double bands = 0.53 + 0.20 * Math.sin(flow) + 0.09 * Math.sin(flow * 2.8) + 0.14 * Math.cos(lat * 9);
        double storm = Math.exp(-Math.pow((lon + 0.37) / 0.16, 2) - Math.pow((lat + 0.29) / 0.061, 2));
        double lambert = Math.max(0, x * LX + y * LY + z * LZ);
        double lit = 0.085 + 0.915 * Math.pow(lambert, 0.72);
        double toRings = -(NX * px + NY * py + NZ * pz) / LIGHT_NORMAL;
        if (toRings > 0) {
            double sx = px + toRings * LX, sy = py + toRings * LY, sz = pz + toRings * LZ;
            lit *= 1 - 0.70 * ringOpacity(Math.sqrt(sx * sx + sy * sy + sz * sz));
        }
        double limb = Math.pow(Math.max(0, 1 + z), 3) * (0.05 + 0.23 * lambert);
        double edge = smooth(0, 0.00032, hit);
        return color((0.63 + 0.31 * bands + 0.05 * storm) * lit + 0.44 * limb,
                (0.43 + 0.39 * bands - 0.10 * storm) * lit + 0.62 * limb,
                (0.30 + 0.39 * bands - 0.08 * storm) * lit + 0.96 * limb, 0.42 + 0.58 * edge);
    }

    private static double ringOpacity(double radius) {
        double r = (radius - INNER_RING) / (OUTER_RING - INNER_RING);
        if (r <= 0 || r >= 1) {
            return 0;
        }
        double gap = smooth(0.61, 0.63, r) * (1 - smooth(0.66, 0.69, r));
        double strata = 0.51 + 0.16 * Math.sin(r * 39) + 0.09 * Math.sin(r * 105 + Math.sin(r * 14));
        return strata * smooth(0, 0.08, r) * (1 - smooth(0.89, 1, r)) * (1 - 0.95 * gap);
    }

    private static int rings(double radius, double c, double s) {
        double x = radius * (COS_TILT * c - SIN_TILT * OPENING * s);
        double y = radius * (SIN_TILT * c + COS_TILT * OPENING * s);
        double z = radius * DEPTH * s;
        double toLight = x * LX + y * LY + z * LZ;
        double light = toLight >= 0 ? 1
                : 0.20 + 0.80 * smooth(RADIUS - 0.012, RADIUS + 0.007, Math.sqrt(radius * radius - toLight * toLight));
        double frost = smooth(0.25, 0.39, radius);
        return color((0.89 - 0.15 * frost) * light, (0.76 - 0.06 * frost) * light,
                (0.61 + 0.13 * frost) * light, ringOpacity(radius));
    }

    private static int over(int top, int bottom) {
        double a = (top >>> 24) / 255.0, b = (1 - a) * (bottom >>> 24) / 255.0, sum = a + b;
        if (sum == 0) {
            return 0;
        }
        int result = (int) Math.round(255 * sum) << 24;
        for (int shift = 0; shift <= 16; shift += 8) {
            int c = (int) Math.round(((top >> shift & 255) * a + (bottom >> shift & 255) * b) / sum);
            result |= c << shift;
        }
        return result;
    }

    private static double smooth(double lo, double hi, double x) {
        double t = Math.max(0, Math.min(1, (x - lo) / (hi - lo)));
        return t * t * (3 - 2 * t);
    }

    private static int color(double r, double g, double b, double a) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }

    private static int channel(double x) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, x)));
    }

    static void write(byte[] rgba, int offset, int argb) {
        rgba[offset] = (byte) (argb >> 16);
        rgba[offset + 1] = (byte) (argb >> 8);
        rgba[offset + 2] = (byte) argb;
        rgba[offset + 3] = (byte) (argb >>> 24);
    }
}
