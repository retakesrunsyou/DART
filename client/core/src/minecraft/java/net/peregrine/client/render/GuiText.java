package net.peregrine.client.render;

import java.util.function.Function;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** Keep visual order across frames. The active font still measures and draws each sequence. */
public final class GuiText {
    private Language language;
    private final GuiCache<FormattedCharSequence> plain = new GuiCache<>(
            s -> language.getVisualOrder(FormattedText.of(s)));
    private final GuiCache<FormattedCharSequence> labels;

    public GuiText(Function<String, FormattedCharSequence> labelStyle) {
        labels = new GuiCache<>(labelStyle);
    }

    private void checkLanguage() {
        Language current = Language.getInstance();
        if (current != language) {
            language = current;
            plain.clear();
            labels.clear();
        }
    }

    /** Matches Minecraft's String overload from 1.21.6 onward. */
    public FormattedCharSequence plain(String text) {
        checkLanguage();
        return plain.get(text);
    }

    public FormattedCharSequence label(String text) {
        checkLanguage();
        return labels.get(text);
    }
}
