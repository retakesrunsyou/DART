package net.peregrine.client.v1_21_9;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.peregrine.client.render.GuiCache;
import net.peregrine.client.render.GuiText;

public final class GuiTextTest {
    private record Glyph(int index, Style style, int codePoint) {}

    private static List<Glyph> glyphs(FormattedCharSequence sequence) {
        var out = new ArrayList<Glyph>();
        sequence.accept((index, style, cp) -> out.add(new Glyph(index, style, cp)));
        return out;
    }

    static Language language(boolean rtl) {
        return new Language() {
            public String getOrDefault(String key, String fallback) { return fallback; }
            public boolean has(String key) { return false; }
            public boolean isDefaultRightToLeft() { return rtl; }
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return FormattedBidiReorder.reorder(text, rtl);
            }
        };
    }

    public static void main(String[] args) {
        var cache = new GuiCache<>(String::new);
        assert cache.get("FPS") == cache.get(new String("FPS"));
        assert "FB".hashCode() == "Ea".hashCode();
        assert cache.get("FB").equals("FB");
        assert cache.get("Ea").equals("Ea");
        assert cache.get("FB").equals("FB");
        String longText = "x".repeat(1024);
        assert cache.get(longText) != cache.get(longText);

        var text = new GuiText(s -> WorldTextDraw.seq(s, 1));
        Language before = Language.getInstance();
        try {
            String mixed = "123 שלום FPS";
            FormattedCharSequence plain = null, label = null;
            for (boolean rtl : new boolean[]{false, true, false}) {
                Language current = language(rtl);
                Language.inject(current);
                assert text.plain(mixed) != plain;
                assert text.label(mixed) != label;
                plain = text.plain(mixed);
                label = text.label(mixed);
                for (String s : List.of(mixed, "", "FPS", "208", "209", "§aABC§r123", "Arabic العربية 42", "a😀b", "FB", "Ea")) {
                    var expected = current.getVisualOrder(FormattedText.of(s));
                    var heading = WorldTextDraw.seq(s, 1);
                    assert glyphs(text.plain(s)).equals(glyphs(expected)) : s;
                    assert glyphs(text.label(s)).equals(glyphs(heading)) : s;
                    assert text.plain(s) == text.plain(new String(s));
                    assert text.label(s) == text.label(new String(s));
                }
            }
        } finally {
            Language.inject(before);
        }
        System.out.println("Passed GUI text, styling, language switching and cache checks");
    }
}
