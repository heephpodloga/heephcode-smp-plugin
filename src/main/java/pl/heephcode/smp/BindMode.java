package pl.heephcode.smp;

import org.bukkit.Material;

public enum BindMode {
    F_DOUBLE_SHIFT(
            1,
            "f_2shift",
            "F + 2x Shift (Najłatwiejszy)",
            "F",
            "2x Shift",
            "Slot #1: samo F  |  Slot #2: szybkie 2x Shift",
            "Normalna zmiana ręki: Shift + F (zero przypadkowego wyrzucania!)",
            Material.NETHER_STAR
    ),
    SHIFT_RMB_DOUBLE_SHIFT(
            2,
            "shift_ppm_2shift",
            "Shift+PPM + 2x Shift (PvP)",
            "Shift+PPM",
            "2x Shift",
            "Slot #1: Shift + Prawy (w powietrze)  |  Slot #2: 2x Shift",
            "Klawisz F zostaje w pełni wolny pod totem / tarczę!",
            Material.DIAMOND_SWORD
    ),
    F_SHIFT_F(
            3,
            "f_shiftf",
            "F + Shift+F (Jeden klawisz)",
            "F",
            "Shift+F",
            "Slot #1: samo F  |  Slot #2: Shift + F",
            "Obie moce obsługiwane wygodnie jednym klawiszem F!",
            Material.BLAZE_ROD
    ),
    CLASSIC_SHIFT_F_Q(
            4,
            "klasyczny",
            "Klasyczny (Shift+F / Shift+Q)",
            "Shift+F",
            "Shift+Q",
            "Slot #1: Shift + F  |  Slot #2: Shift + Q",
            "Klasyczny układ bindow z wersji 1.0",
            Material.COMPASS
    ),
    COMMANDS_ONLY(
            5,
            "komendy",
            "Tylko Komendy",
            "/m1",
            "/m2",
            "Bindy na klawiszach wyłączone",
            "Używaj mocy przez /m1, /m2, /moc 1, /moc 2 lub /moc <nazwa>",
            Material.COMMAND_BLOCK
    );

    private final int number;
    private final String id;
    private final String displayName;
    private final String slot1Short;
    private final String slot2Short;
    private final String summary;
    private final String note;
    private final Material icon;

    BindMode(int number, String id, String displayName, String slot1Short, String slot2Short,
             String summary, String note, Material icon) {
        this.number = number;
        this.id = id;
        this.displayName = displayName;
        this.slot1Short = slot1Short;
        this.slot2Short = slot2Short;
        this.summary = summary;
        this.note = note;
        this.icon = icon;
    }

    public int getNumber() { return number; }
    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getSlot1Short() { return slot1Short; }
    public String getSlot2Short() { return slot2Short; }
    public String getSlotShort(int slot) { return slot == 1 ? slot1Short : slot2Short; }
    public String getSummary() { return summary; }
    public String getNote() { return note; }
    public Material getIcon() { return icon; }

    public static BindMode byIdOrNumber(String input) {
        if (input == null || input.isBlank()) return null;
        String clean = input.trim();
        for (BindMode mode : values()) {
            if (mode.id.equalsIgnoreCase(clean) || String.valueOf(mode.number).equals(clean)) {
                return mode;
            }
        }
        return null;
    }
}
