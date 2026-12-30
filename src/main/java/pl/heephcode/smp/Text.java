package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.Locale;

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

    public static void title(Player p, String title, String subtitle, int fadeInMs, int stayMs, int fadeOutMs) {
        p.showTitle(Title.title(
                cc(title),
                cc(subtitle),
                Title.Times.times(Duration.ofMillis(fadeInMs), Duration.ofMillis(stayMs), Duration.ofMillis(fadeOutMs))
        ));
    }

    public static long parseDurationSeconds(String raw) {
        if (raw == null || raw.isBlank()) return 0L;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.equals("perm") || s.equals("forever") || s.equals("0") || s.equals("zawsze")) return 0L;
        char unit = s.charAt(s.length() - 1);
        String numPart = Character.isDigit(unit) ? s : s.substring(0, s.length() - 1);
        long val;
        try {
            val = Long.parseLong(numPart);
        } catch (NumberFormatException e) {
            return -1L;
        }
        if (val <= 0) return -1L;
        return switch (unit) {
            case 's' -> val;
            case 'm' -> val * 60L;
            case 'h', 'g' -> val * 3600L;
            case 'd' -> val * 86400L;
            case 'w', 't' -> val * 604800L;
            default -> Character.isDigit(unit) ? val * 60L : -1L;
        };
    }

    public static String formatDuration(long totalSeconds) {
        if (totalSeconds <= 0) return "NA ZAWSZE";
        long d = totalSeconds / 86400;
        long h = (totalSeconds % 86400) / 3600;
        long m = (totalSeconds % 3600) / 60;
        long s = totalSeconds % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (s > 0 || sb.isEmpty()) sb.append(s).append("s");
        return sb.toString().trim();
    }
}
