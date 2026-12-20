package net.peregrine.client.core;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.peregrine.client.core.modules.Fullbright;
import net.peregrine.client.core.modules.VoiceHud;
import net.peregrine.client.core.settings.Setting;

/** The real module registry and HUD layout against a counting platform. */
public final class ModuleLifecycleTest {
    private static final Map<String, Integer> reads = new HashMap<>();
    private static final List<String> text = new ArrayList<>();
    private static final List<Object> inventory = new ArrayList<>(Collections.nCopies(36, null));
    private static Path dir;
    private static int ping = 40, depth, camera;
    private static boolean down, world = true, visible = true, failText, unsupported;
    private static final Platform p = (Platform) Proxy.newProxyInstance(Platform.class.getClassLoader(),
            new Class<?>[]{Platform.class}, (o, method, a) -> {
                String name = method.getName();
                reads.merge(name, 1, Integer::sum);
                return switch (name) {
                    case "configFile" -> dir.resolve("config/client.json");
                    case "minecraftVersion" -> "1.21.11";
                    case "dimension" -> "minecraft:overworld";
                    case "gameDir" -> dir;
                    case "inWorld" -> world;
                    case "showing" -> visible;
                    case "supports" -> !unsupported;
                    case "isModLoaded" -> false;
                    case "screenWidth" -> 640;
                    case "screenHeight" -> 360;
                    case "keyDown" -> down && (int) a[0] == 86;
                    case "cameraMode" -> camera;
                    case "setCameraMode" -> camera = (int) a[0];
                    case "ping" -> ping;
                    case "health", "maxHealth" -> 19f;
                    case "effects" -> List.of(new Platform.EffectInfo("Speed", 1, 180, false),
                            new Platform.EffectInfo("Jump", -1, 0, true));
                    case "inventory" -> inventory;
                    case "icon" -> a[0];
                    case "countItem" -> 1728;
                    case "itemCount", "potionCount" -> 64;
                    case "resourcePacks" -> List.of("Default", "Pack A");
                    case "armor" -> List.of(new Platform.ItemInfo("chest", 99, 100));
                    case "cooldowns" -> Collections.singletonList(new Object[]{"pearl", 1f, "pearl"});
                    case "targetDistance" -> 2.5;
                    default -> throw new AssertionError(method);
                };
            });
    private static final Draw draw = (Draw) Proxy.newProxyInstance(Draw.class.getClassLoader(),
            new Class<?>[]{Draw.class}, (o, method, a) -> {
                switch (method.getName()) {
                    case "width" -> { return ((String) a[0]).length() * 5; }
                    case "lineHeight" -> { return 9; }
                    case "hasTextures" -> { return false; }
                    case "trim" -> { return a[0]; }
                    case "pushScale" -> depth++;
                    case "popScale" -> depth--;
                    case "text" -> {
                        if (failText) throw new IllegalStateException("draw failed");
                        text.add((String) a[0]);
                    }
                }
                return null;
            });

    private static void set(Module m, String id, String value) {
        m.settings().stream().filter(s -> s.id.equals(id)).findFirst().orElseThrow().load(value);
    }

    private static void render(HudModule hud, boolean editing) {
        reads.clear();
        text.clear();
        hud.renderAt(draw, p, editing);
        assert depth == 0;
    }

    private static void widgets(Peregrine pc) {
        for (String key : List.of("ping", "effects", "cooldowns", "armor", "inventory")) {
            HudModule hud = (HudModule) pc.module(key.equals("inventory") ? "inventory_hud" : key);
            hud.valueColors = true;
            render(hud, false);
            assert reads.get(key) == 1 : key + " " + reads;
            if (key.equals("effects")) assert text.containsAll(List.of("Speed II", "0:09", "∞"));
        }
        reads.clear();
        pc.module("effects").preview(draw, p, 0, 0, 180, 56, 0);
        assert reads.get("effects") == 1 && depth == 0;
        HudModule pingHud = (HudModule) pc.module("ping");
        pingHud.brackets = true;
        ping = -1;
        render(pingHud, false);
        assert pingHud.lastX == -1 && text.isEmpty() && !reads.containsKey("screenWidth");
        render(pingHud, true);
        assert pingHud.lastX >= 0 && pingHud.lastW > 0 && text.isEmpty();
        ping = 80;
        failText = true;
        try {
            render(pingHud, false);
            throw new AssertionError("expected draw failure");
        } catch (IllegalStateException expected) {
            assert depth == 0 && "draw failed".equals(expected.getMessage());
        } finally {
            failText = false;
        }
        ping = 100;
        render(pingHud, false);
        assert reads.get("ping") == 1 && text.contains("100 ms");
        HudModule inv = (HudModule) pc.module("inventory_hud");
        set(inv, "hide_empty", "true");
        inventory.set(0, "pickaxe");
        render(inv, false);
        assert inv.lastX < 0;
        set(inv, "rows", "1");
        set(inv, "counts", "false");
        set(inv, "bars", "false");
        render(inv, false);
        assert inv.lastX >= 0 && !reads.containsKey("stackInfo");
        set(inv, "rows", "2");
        inventory.set(18, "axe");
        render(inv, false);
        assert inv.height(draw, p) == 26;
        HudModule tracker = (HudModule) pc.module("item_tracker");
        set(tracker, "items", "IRON_INGOT, minecraft:iron_ingot, iron_ingot");
        render(tracker, false);
        assert reads.get("countItem") == 1 && reads.get("icon") == 1;
        assert text.equals(List.of("1728"));
        for (String id : List.of("totems", "arrows", "potion_count", "packs")) {
            render((HudModule) pc.module(id), false);
            String method = id.equals("packs") ? "resourcePacks" : id.equals("potion_count") ? "potionCount" : "itemCount";
            assert reads.get(method) == 1 : id;
        }
        render((HudModule) pc.module("health"), false);
        assert text.contains("9.5 / 9.5");
    }

    private static void input(Peregrine pc) {
        VoiceHud voice = (VoiceHud) pc.module("voice");
        voice.talkKey.reset();
        assert voice.talkKey.key == 86;
        voice.muteKey.key = 86;
        Module bright = pc.module("fullbright");
        bright.key = 86;
        down = true;
        boolean muted = VoiceChat.micMuted;
        pc.pollKeys();
        pc.pollKeys();
        assert bright.enabled() && VoiceChat.micMuted != muted;
        voice.tick(p);
        assert VoiceChat.pttHeld;
        voice.onDisconnect();
        assert !VoiceChat.pttHeld;
        world = false;
        pc.pollKeys();
        world = true;
        pc.pollKeys();
        assert !bright.enabled() && VoiceChat.micMuted == muted;
        unsupported = true;
        pc.onKey(86);
        assert !bright.enabled() && VoiceChat.micMuted == muted;
        unsupported = false;
        visible = false;
        pc.onMouseButton(0);
        assert pc.cps(0) == 0;
        visible = true;
        reads.clear();
        pc.onMouseButton(0);
        assert pc.cps(0) == 1 && !reads.containsKey("targetDistance");
        Module snap = pc.module("snaplook");
        snap.setEnabled(true);
        snap.tick(p);
        assert camera == 2;
        snap.onDisconnect();
        assert camera == 0;
        bright.setEnabled(true);
        bright.tick(p);
        pc.modules().forEach(Module::onDisconnect);
        assert Fullbright.amount() == 0;
    }

    private static void profiles(Peregrine pc) throws Exception {
        Path file = dir.resolve("example.json");
        Files.writeString(file, """
                {"version":2,"modules":{"fullbright":{"enabled":false},"fps":{"x":9,"y":-4,"key":999},
                "clock":{"x":0.25,"chromaSpeed":"NaN","scale":"NaN","settings":{"24h":true}}}}
                """);
        Module light = pc.module("fullbright");
        light.setEnabled(true);
        light.tick(p);
        assert Fullbright.amount() > 0;
        Config.loadFrom(pc, file);
        assert Fullbright.amount() == 0 && !light.enabled() && light.key == Keys.NONE;
        HudModule fps = (HudModule) pc.module("fps"), clock = (HudModule) pc.module("clock");
        assert fps.fx == 1 && fps.fy == 0 && fps.key == Keys.NONE;
        assert clock.fx == 0.25f && Float.isFinite(clock.chromaSpeed) && clock.scale == HudModule.DEFAULT_SCALE;
        assert clock.settings().getFirst().save().equals(true);
        set(clock, "24h", "garbage");
        assert clock.settings().getFirst().save().equals(true);
    }

    public static void main(String[] args) throws Exception {
        dir = Files.createTempDirectory("dart-modules");
        Peregrine pc = Peregrine.init(p);
        Set<String> ids = new HashSet<>();
        int options = 0;
        assert pc.modules() == pc.modules();
        for (Module m : pc.modules()) {
            assert ids.add(m.id) && pc.module(m.id) == m;
            Set<String> keys = new HashSet<>();
            for (Setting setting : m.settings()) {
                assert keys.add(setting.id) : m.id + " duplicates " + setting.id;
                options++;
            }
        }
        assert ids.size() > 100;
        widgets(pc);
        input(pc);
        profiles(pc);
        SessionStatsTest.main(args);
        System.out.println("Passed " + ids.size() + " module registrations, " + options + " setting IDs, HUD sampling and input checks");
    }
}
