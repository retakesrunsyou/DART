package net.peregrine.client.core;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;

/** GUI-scaled coordinates, independent of Minecraft and the window system. */
public final class TitleMenuTest {
    private static int width = 480;
    private static Platform.Screen opened;
    private static int clicks;

    public static void main(String[] args) throws Exception {
        defaults();
        transitions();
        Path dir = Files.createTempDirectory("dart-title-test");
        try {
            Path config = dir.resolve("config/client.json");
            Files.createDirectories(config.getParent());
            persistence(config);
            input(config);
        } finally {
            try (var files = Files.walk(dir)) {
                for (Path f : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
            }
        }
    }

    private static void defaults() {
        TitleGrid grid = new TitleGrid(new TitleLayout());
        for (int w : new int[]{256, 296, 320, 343, 427, 640, 854, 1280, 1680}) {
            for (int h : new int[]{144, 180, 210, 229, 230, 240, 277, 278, 360, 540, 720}) {
                for (int flags = 0; flags < 16; flags++) {
                    grid.arrange(w, h, 114, 24, 96, 201, (flags & 1) == 0 ? 0 : 128, (flags & 8) == 0 ? 0 : 112,
                            (flags & 2) != 0, (flags & 4) != 0, false, 0f);
                    for (int i = 0; i < grid.ids.size(); i++) {
                        String id = grid.ids.get(i);
                        int[] a = grid.get(id).box;
                        if (a[2] == 0) continue;
                        assert a[0] >= 0 && a[1] >= 0 && a[0] + a[2] <= w && a[1] + a[3] <= h : id;
                        assert a[3] >= 8 && grid.get(id).textScale() > 0 : id;
                        for (int j = 0; j < i; j++) {
                            String other = grid.ids.get(j);
                            int[] b = grid.get(other).box;
                            assert b[2] == 0 || a[0] + a[2] <= b[0] || b[0] + b[2] <= a[0]
                                    || a[1] + a[3] <= b[1] || b[1] + b[3] <= a[1]
                                    : w + "x" + h + " " + id + Arrays.toString(a) + other + Arrays.toString(b);
                        }
                    }
                    for (String id : new String[]{"header", "singleplayer", "multiplayer"}) {
                        int[] a = grid.get(id).box;
                        assert Math.abs(2 * a[0] + a[2] - w) <= 1 : id;
                    }
                    int[] first = grid.get("header").box, last = grid.get("edit").box;
                    if (h >= 278) assert Math.abs(first[1] + last[1] + last[3] - h) <= 1;
                }
            }
        }
    }

    private static void transitions() {
        TitleLayout layout = new TitleLayout();
        TitleGrid grid = new TitleGrid(layout);
        int[] button = grid.get("singleplayer").box;
        grid.arrange(480, 300, 152, 26, 118, 174, 0, 0, true, false, true, 0);
        assert button[0] + button[2] / 2 == 240;
        layout.get("menu").anchor(5, 5, 10, 10);
        layout.get("settings").anchor(10, 10, 10, 10);
        int previous = 0;
        for (int i = 0; i < 40; i++) {
            grid.arrange(960, 540, 152, 26, 118, 174, 0, 0, true, false, true, 0.016f);
            int cx = button[0] + button[2] / 2;
            assert cx >= previous && cx <= 480;
            if (i == 0) assert cx < 480;
            previous = cx;
        }
        assert previous == 480;
        assert grid.get("menu").contains(480, 270);
        assert grid.get("settings").contains(959, 539);
        grid.arrange(480, 300, 152, 26, 118, 174, 0, 0, true, false, false, 0);
        assert button[0] + button[2] / 2 == 240;
    }

    private static void persistence(Path config) throws Exception {
        Path file = config.resolveSibling("title-layout.txt");
        Files.writeString(file, "logo 0 0.25 0.5\nnews 1 -1 -1\nmenu 0 NaN Infinity -8 40 travel\n");
        TitleLayout old = new TitleLayout();
        old.load(config, 480, 300);
        assert old.moved("header") && old.get("header").fx == 0.25f && !old.get("header").travel;
        assert !old.moved("menu") && old.get("menu").sx == 0.6f && old.get("menu").sy == 2.5f;
        old.get("singleplayer").size(1.25f, 0.75f);
        old.get("singleplayer").anchor(10, 30, 20, 40);
        old.save();
        TitleLayout saved = new TitleLayout();
        saved.load(config, 960, 540);
        TitleLayout.Entry e = saved.get("singleplayer");
        assert e.sx == 1.25f && e.sy == 0.75f && e.fx == 0.5f && e.fy == 0.75f && e.travel;
        assert saved.hidden("news");
        saved.reset("singleplayer");
        assert !saved.get("singleplayer").changed() && saved.customised();
        saved.reset();
        assert !Files.exists(file);
    }

    private static void input(Path config) throws Exception {
        Platform p = (Platform) Proxy.newProxyInstance(Platform.class.getClassLoader(), new Class<?>[]{Platform.class},
                (o, method, a) -> switch (method.getName()) {
                    case "configFile" -> config;
                    case "gameDir" -> config.getParent().getParent();
                    case "minecraftVersion" -> "1.21.11";
                    case "screenWidth" -> width;
                    case "screenHeight" -> 300;
                    case "windowActive" -> true;
                    case "isModLoaded", "supportsJoin" -> false;
                    case "openScreen" -> opened = (Platform.Screen) a[0];
                    case "playUiSound" -> clicks++;
                    case "setCursor" -> null;
                    default -> throw new AssertionError(method);
                });
        Peregrine pc = Peregrine.init(p);
        pc.setAnimations(false);
        TitleMenu menu = pc.titleMenu();
        int[] c = menu.centerOf(Platform.Screen.SINGLEPLAYER);
        assert menu.mouseClicked(c[0], c[1], 0);
        assert opened == null && clicks == 0;
        assert menu.mouseDragged(0, 0) && menu.mouseReleased(0, 0);
        assert opened == null && clicks == 0;
        assert menu.mouseClicked(c[0], c[1], 0);
        width = 500;
        assert menu.mouseReleased(c[0], c[1]) && opened == null && clicks == 0;
        width = 480;
        assert menu.mouseClicked(c[0], c[1], 0) && menu.mouseReleased(c[0], c[1]);
        assert opened == Platform.Screen.SINGLEPLAYER && clicks == 1;
        TitleGrid grid = new TitleGrid(new TitleLayout());
        grid.arrange(width, 300, 152, 26, 118, 174, 0, 0, true, false, false, 0);
        int[] edit = grid.get("edit").box;
        int x = edit[0] + 5, y = edit[1] + 5;
        assert menu.mouseClicked(x, y, 0) && menu.mouseReleased(x, y);
        assert menu.mouseScrolled(c[0], c[1], 1);
        assert menu.mouseClicked(c[0], c[1], 1);
        int[] r = grid.get("singleplayer").box;
        x = r[0] + r[2] - 2;
        y = r[1] + r[3] - 2;
        assert menu.mouseClicked(x, y, 0) && menu.mouseDragged(x + 35, y + 2);
        assert menu.mouseReleased(x + 35, y + 2);
        assert menu.mouseClicked(c[0], c[1], 0) && menu.mouseDragged(c[0] - 60, c[1]);
        width = 640;
        assert menu.mouseReleased(c[0], c[1]) && menu.keyPressed(Menu.KEY_ESCAPE);
        TitleLayout saved = new TitleLayout();
        saved.load(config, width, 300);
        TitleLayout.Entry entry = saved.get("singleplayer");
        assert entry.sx > 1.15f && entry.sy > 1f && entry.travel && entry.fx < 0.4f;
        assert clicks == 2;
    }
}
