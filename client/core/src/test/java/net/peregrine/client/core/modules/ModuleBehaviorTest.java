package net.peregrine.client.core.modules;

import java.lang.reflect.Proxy;
import net.peregrine.client.core.Module;
import net.peregrine.client.core.Platform;

/** Regressions for lighting, readout units, timers and reconnects. Run with assertions enabled. */
public final class ModuleBehaviorTest {
    private static int hurt, ping = 35;
    private static double x;
    private static final Platform p = (Platform) Proxy.newProxyInstance(Platform.class.getClassLoader(),
            new Class<?>[]{Platform.class}, (o, method, args) -> switch (method.getName()) {
                case "x" -> x;
                case "z" -> 0.0;
                case "yaw" -> 365.5f;
                case "pitch" -> -20f;
                case "inWorld", "zoomKeyDown" -> true;
                case "worldTime", "worldDay" -> 0L;
                case "hurtTime" -> hurt;
                case "targetHealth", "targetMaxHealth" -> 20f;
                case "targetDistance" -> 2.5;
                case "targetName" -> "Zombie";
                case "ping" -> ping;
                default -> throw new AssertionError("Unexpected platform call " + method);
            });

    private static void set(Module m, String key, String value) {
        m.settings().stream().filter(s -> key.equals(s.id)).findFirst().orElseThrow().load(value);
    }

    private static void lightmap() {
        Fullbright light = new Fullbright();
        light.setEnabled(true);
        light.tick(p); // The platform fails if gamma is read or written.
        for (int component = 0; component < 256; component++) {
            int c = 0x7f000000 | component << 16 | (255 - component) << 8 | component;
            assert Fullbright.pixel(c) == 0x7fffffff;
        }
        assert Fullbright.gamma(0.4f) == 0.4f;
        set(light, "brightness", "0");
        light.tick(p);
        assert Fullbright.pixel(0xff123456) == 0xff123456;
        set(light, "brightness", "50");
        light.tick(p);
        assert Fullbright.pixel(0xff000000) == 0xff808080;
        set(light, "dark", "false");
        light.tick(p);
        assert Fullbright.amount() == 0;
        assert Math.abs(Fullbright.gamma(0.4f) - 0.7f) < 1e-6;
        light.setEnabled(false);
        assert Fullbright.gamma(0.4f) == 0.4f;
        set(light, "dark", "true");
        set(light, "brightness", "100");
        set(light, "fade", "50");
        light.setEnabled(true);
        for (int i = 1; i <= 8; i++) {
            light.tick(p);
            assert Fullbright.amount() == i / 8f;
        }
        light.onDisconnect();
        assert Fullbright.amount() == 0;
        light.tick(p);
        assert Fullbright.amount() == 0.125f;
        light.shutdown(p);
        assert Fullbright.amount() == 0;
    }

    private static void readouts() {
        assert HudText.coordinate(-0.05, 0).equals("-1");
        assert HudText.coordinate(8.99, 0).equals("8");
        assert HudText.coordinate(-0.004, 2).equals("0.00");
        assert HudText.fixed(-2.65, 1).equals("-2.7");
        assert HudText.portal(-0.1, 8, false).equals("-1  1");
        assert HudText.portal(-0.1, 8, true).equals("-1  64");
        assert !HudText.portalDimension("custom:the_nether");
        assert !HudText.portalDimension("minecraft:the_end");
        assert HudText.duration(0).equals("0:00");
        assert HudText.duration(3601).equals("1:00:01");
        assert DayHud.time(-7000).equals("23:00");
        assert DayHud.time(18000).equals("00:00");
        assert DayHud.time(24000).equals("06:00");
        DayHud clock = new DayHud();
        assert clock.value(p) == clock.value(p);
        RotationHud rotation = new RotationHud();
        assert rotation.value(p).equals("5.5 / -20.0");
        assert rotation.value(p) == rotation.value(p);
        assert new TargetHud().value(p).equals("Zombie  20.0 hp  2.5m");
        PingHud latency = new PingHud();
        set(latency, "refresh", "1000");
        assert latency.sample(p).equals("35 ms");
        ping = 300;
        assert latency.rate(p) == 0;
        latency.onDisconnect();
        assert latency.sample(p).equals("300 ms") && latency.rate(p) == 2;
        ReachHud reach = new ReachHud();
        reach.hit(Double.NaN);
        assert reach.value(p).equals("-");
        reach.hit(2.5);
        assert reach.value(p).equals("2.5 blocks");
        reach.onDisconnect();
        assert reach.value(p).equals("-");
    }

    private static void events() {
        ComboHud combo = new ComboHud();
        combo.hit();
        hurt = 10;
        combo.tick(p);
        assert combo.value(p).equals("0");
        combo.hit();
        hurt--;
        combo.tick(p);
        assert combo.value(p).equals("1 hit");
        combo.onDisconnect();
        assert combo.value(p).equals("0");

        SpeedHud speed = new SpeedHud();
        speed.tick(p);
        x = 1;
        speed.tick(p);
        assert speed.value(p).equals("6.0 b/s");
        x += 50;
        speed.tick(p);
        assert speed.value(p).equals("0.0 b/s");
        x++;
        speed.tick(p);
        speed.onDisconnect();
        assert speed.value(p).equals("0.0 b/s");

        Zoom zoom = new Zoom();
        zoom.setEnabled(true);
        assert zoom.divisor(p) > 1;
        assert !zoom.scroll(Double.NaN);
        assert zoom.scroll(1);
        zoom.onDisconnect();
        assert zoom.current() == 1 && !zoom.scroll(1);

        CooldownsHud timers = new CooldownsHud();
        assert timers.left("pearl", 1f, 0).isEmpty();
        assert timers.left("pearl", 0.5f, 500_000_000L).equals("0.5s");
        assert timers.left("pearl", 0.9f, 600_000_000L).isEmpty();
        timers.onDisconnect();
        assert timers.left("pearl", 0.3f, 1_000_000_000L).isEmpty();
    }

    public static void main(String[] args) {
        lightmap();
        readouts();
        events();
        System.out.println("Passed lightmap, timer, readout and reconnect checks");
    }
}
