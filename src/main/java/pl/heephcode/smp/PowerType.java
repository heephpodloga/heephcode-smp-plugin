package pl.heephcode.smp;

import org.bukkit.Material;

public enum PowerType {
    // 6 oryginalnych mocy
    DASH("dash", "Zryw (Dash)", "Mobilność", "§b",
            "Wystrzał do przodu + brak obrażeń od upadku (3.5s)", 10, Material.FEATHER),
    BLINK("blink", "Skok Cienia", "Mobilność", "§5",
            "Natychmiastowy teleport do 7 kratek przed siebie", 14, Material.ENDER_PEARL),
    SHOCKWAVE("shockwave", "Fala Uderzeniowa", "Ofensywa", "§6",
            "Odrzuca wrogów wokół (5.5m) i zadaje 4 obr.", 15, Material.WIND_CHARGE),
    FROST("frost", "Zamrożenie", "Kontrola", "§3",
            "Spowalnia i osłabia wrogów w promieniu 6m (4s)", 18, Material.PACKED_ICE),
    BLOOD("blood", "Krwawy Szał", "Wzmocnienie", "§c",
            "Siła I, Szybkość I oraz Regeneracja II (6s)", 22, Material.REDSTONE),
    AEGIS("aegis", "Tarcza Energii", "Obrona", "§e",
            "Dodaje +4 złote serca i Odporność I (5s)", 20, Material.SHIELD),

    // 8 nowych mocy w v2.0.0
    LIGHTNING("piorun", "Gniew Pioruna", "Ofensywa", "§e",
            "Uderza piorunem w cel (do 14m), zadaje 6 obr. i oślepia", 18, Material.LIGHTNING_ROD),
    FIREBALL("kula_ognia", "Kula Ognia", "Ofensywa", "§6",
            "Wystrzeliwuje ognistą kulę (5 obr. + podpalenie, bez niszczenia bloków)", 12, Material.FIRE_CHARGE),
    GRAVITY("grawitacja", "Wir Grawitacji", "Kontrola", "§d",
            "Przyciąga wszystkich wrogów w promieniu 8m prosto przed Ciebie", 20, Material.CHORUS_FRUIT),
    PHANTOM("widmo", "Krok Widma", "Mobilność", "§7",
            "Niewidzialność + Szybkość II na 4.5s w chmurze dymu", 22, Material.PHANTOM_MEMBRANE),
    METEOR("meteor", "Skok Tytana", "Ofensywa", "§c",
            "Wysoki skok w górę + potężne uderzenie o ziemię (5 obr. w 5m)", 20, Material.ANVIL),
    VAMPIRE("wampir", "Wyssanie Życia", "Wzmocnienie", "§4",
            "Wysysa po 4 obr. z wrogów w 6m i leczy Cię o +3 HP za cel", 18, Material.GHAST_TEAR),
    VENOM("jad", "Chmura Jadu", "Kontrola", "§2",
            "Trująca mgła (6m): Trucizna II + Mdłości i oczyszcza Twoje efekty", 16, Material.SPIDER_EYE),
    TIME_RECALL("cofniecie", "Cofnięcie Czasu", "Specjalna", "§b",
            "Cofa Cię na pozycję sprzed 4 sekund, gasi ogień i leczy +4 HP", 25, Material.CLOCK);

    private final String id;
    private final String displayName;
    private final String category;
    private final String color;
    private final String description;
    private final int cooldownSeconds;
    private final Material icon;

    PowerType(String id, String displayName, String category, String color,
              String description, int cooldownSeconds, Material icon) {
        this.id = id;
        this.displayName = displayName;
        this.category = category;
        this.color = color;
        this.description = description;
        this.cooldownSeconds = cooldownSeconds;
        this.icon = icon;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getCategory() { return category; }
    public String getColor() { return color; }
    public String getDescription() { return description; }
    public int getCooldownSeconds() { return cooldownSeconds; }
    public long getCooldownMillis() { return cooldownSeconds * 1000L; }
    public Material getIcon() { return icon; }

    public static PowerType byId(String id) {
        if (id == null || id.isBlank()) return null;
        String clean = id.trim().toLowerCase();
        for (PowerType p : values()) {
            if (p.id.equalsIgnoreCase(clean) || p.name().equalsIgnoreCase(clean)) {
                return p;
            }
        }
        return null;
    }
}
