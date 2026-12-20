package net.peregrine.client.core.modules;

/** Small HUD values have at most two decimal places. No format parsing or varargs per frame. */
final class HudText {
    private HudText() {}

    static String two(long value) {
        return value < 10 ? "0" + value : Long.toString(value);
    }

    static String fixed(double value, int decimals) {
        if (!Double.isFinite(value)) return "–";
        int scale = decimals == 2 ? 100 : 10;
        long n = Math.round(Math.abs(value) * scale);
        String fraction = decimals == 2 ? two(n % scale) : Long.toString(n % scale);
        return (value < 0 && n != 0 ? "-" : "") + n / scale + "." + fraction;
    }

    static String coordinate(double value, int decimals) {
        return decimals == 0 ? Long.toString((long) Math.floor(value)) : fixed(value, decimals);
    }

    static String duration(long seconds) {
        String tail = ":" + two(seconds % 60);
        return seconds < 3600 ? seconds / 60 + tail : seconds / 3600 + ":" + two(seconds / 60 % 60) + tail;
    }

    static String portal(double x, double z, boolean nether) {
        double k = nether ? 8 : 0.125;
        return (long) Math.floor(x * k) + "  " + (long) Math.floor(z * k);
    }

    static boolean nether(String id) {
        return "minecraft:the_nether".equals(id) || "the_nether".equals(id);
    }

    static boolean portalDimension(String id) {
        return nether(id) || "minecraft:overworld".equals(id) || "overworld".equals(id);
    }
}
