package net.peregrine.client.core.modules;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.peregrine.client.core.Draw;
import net.peregrine.client.core.Platform;

/** Exercise the same repeated measure/draw calls as the HUD and its editor. */
public final class CoordsHudTest {
    private static double x = -0.5;
    private static String world = "minecraft:overworld";
    private static String facing = "South";
    private static final List<String> measured = new ArrayList<>();

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        var hud = new CoordsHud();
        var loader = CoordsHudTest.class.getClassLoader();
        Platform p = (Platform) Proxy.newProxyInstance(loader, new Class<?>[]{Platform.class}, (o, method, a) ->
                switch (method.getName()) {
                    case "x" -> x;
                    case "y" -> 64.0;
                    case "z" -> 16.25;
                    case "dimension" -> world;
                    case "facing" -> facing;
                    case "biome" -> "minecraft:dark_forest";
                    default -> throw new AssertionError(method);
                });
        Draw d = (Draw) Proxy.newProxyInstance(loader, new Class<?>[]{Draw.class}, (o, method, a) -> {
            if (method.getName().equals("lineHeight")) return 9;
            if (!method.getName().equals("width")) throw new AssertionError(method);
            measured.add((String) a[0]);
            return ((String) a[0]).length();
        });
        hud.width(d, p);
        assert measured.equals(List.of("XYZ -0.5  64.0  16.3", "Facing South", "In Overworld"));
        String first = measured.getFirst();
        measured.clear();
        hud.width(d, p);
        assert measured.getFirst() == first;
        x = -1;
        facing = "West";
        hud.settings().stream().filter(s -> s.id.equals("other") || s.id.equals("biome")).forEach(s -> s.load("true"));
        measured.clear();
        hud.width(d, p);
        assert measured.containsAll(List.of("Facing West", "Biome Dark Forest", "Nether -1  2"));
        world = "minecraft:the_end";
        hud.settings().stream().filter(s -> s.id.equals("layout") || s.id.equals("decimals")).forEach(s -> s.load("2"));
        measured.clear();
        hud.width(d, p);
        assert measured.equals(List.of("X -1.00", "Y 64.00", "Z 16.25", "Facing West", "In The End", "Biome Dark Forest"));
        assert hud.height(d, p) == 70;
        System.out.println("Passed HUD text reuse, movement, dimensions and layout checks");
    }
}
