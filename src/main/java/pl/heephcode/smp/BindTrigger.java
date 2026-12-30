package pl.heephcode.smp;

import org.bukkit.Material;

import java.util.List;

/**
 * Dowolny przycisk/gest, pod który gracz może zbindować Moc #1 (Overworld) lub Moc #2 (Nether).
 */
public enum BindTrigger {
    F("f", List.of("swap"), "F", "Samo naciśnięcie klawisza F", Material.FEATHER),
    SHIFT_F("shift+f", List.of("sf", "shiftf"), "Shift+F", "Kucnięcie (Shift) + klawisz F", Material.BLAZE_ROD),
    DOUBLE_SHIFT("2xshift", List.of("shift2", "podwojnyshift", "doubleshift"), "2x Shift", "Szybkie podwójne kliknięcie Shift", Material.NETHER_STAR),
    SHIFT_RMB("shift+ppm", List.of("sppm", "shiftppm", "shift+prawy"), "Shift+PPM", "Shift + Prawy przycisk myszy w powietrze", Material.DIAMOND_SWORD),
    SHIFT_LMB("shift+lpm", List.of("slpm", "shiftlpm", "shift+lewy"), "Shift+LPM", "Shift + Lewy przycisk myszy w powietrze", Material.IRON_SWORD),
    Q("q", List.of("drop"), "Q", "Samo naciśnięcie klawisza Q (blokuje wyrzucanie)", Material.DROPPER),
    SHIFT_Q("shift+q", List.of("sq", "shiftq"), "Shift+Q", "Kucnięcie (Shift) + klawisz Q", Material.HOPPER),
    RMB_EMPTY("ppm", List.of("prawy", "rmb"), "PPM (Pusta ręka)", "Prawy przycisk myszy pustą ręką w powietrze", Material.GLOW_ITEM_FRAME),
    HOTBAR_ITEM("pasek", List.of("item", "hotbar"), "Pasek", "Tylko prawy klik na przedmiot mocy na pasku (/pasek)", Material.PAPER),
    NONE("brak", List.of("off", "komenda", "none"), "Brak (/m)", "Bind klawiszowy wyłączony — tylko komendy /m1, /m2", Material.BARRIER);

    private final String id;
    private final List<String> aliases;
    private final String shortLabel;
    private final String description;
    private final Material icon;

    BindTrigger(String id, List<String> aliases, String shortLabel, String description, Material icon) {
        this.id = id;
        this.aliases = aliases;
        this.shortLabel = shortLabel;
        this.description = description;
        this.icon = icon;
    }

    public String getId() { return id; }
    public String getShortLabel() { return shortLabel; }
    public String getDescription() { return description; }
    public Material getIcon() { return icon; }

    public static BindTrigger parse(String input) {
        if (input == null || input.isBlank()) return null;
        String clean = input.trim().toLowerCase();
        for (BindTrigger t : values()) {
            if (t.id.equalsIgnoreCase(clean) || t.name().equalsIgnoreCase(clean)) return t;
            for (String a : t.aliases) {
                if (a.equalsIgnoreCase(clean)) return t;
            }
        }
        return null;
    }
}
