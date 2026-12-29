package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

public final class Text {
    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.builder()
            .character('&')
            .hexColors()
            .build();

    private Text() {}

    public static Component cc(String raw) {
        if (raw == null || raw.isEmpty()) return Component.empty();
        return SERIALIZER.deserialize(raw).decoration(TextDecoration.ITALIC, false);
    }
}
