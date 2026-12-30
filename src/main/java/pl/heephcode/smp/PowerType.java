package pl.heephcode.smp;

import org.bukkit.Material;

import java.util.List;

public enum PowerType {
    // ===== RZĄD 1: MOBILNOŚĆ I KONTROLA (7) =====
    DASH(7001, "zryw", List.of("dash"), "Zryw Wiatru", "✦", "Mobilność", "&#7DF9FF",
            "Wystrzał do przodu + brak obrażeń od upadku (3.5s)", 10, Material.FEATHER),
    BLINK(7002, "cien", List.of("blink"), "Skok Cienia", "◈", "Mobilność", "&#B57EDC",
            "Natychmiastowy teleport do 7 kratek przed siebie", 14, Material.ENDER_PEARL),
    PHANTOM(7003, "widmo", List.of("phantom"), "Krok Widma", "☁", "Mobilność", "&#C8D6E5",
            "Niewidzialność + Szybkość II na 4.5s w chmurze dymu", 22, Material.PHANTOM_MEMBRANE),
    TIME_RECALL(7004, "czas", List.of("cofniecie", "time_recall"), "Cofnięcie Czasu", "⏳", "Mobilność", "&#48DBFB",
            "Cofa Cię o 4s wstecz, gasi ogień i leczy +4 HP", 25, Material.CLOCK),
    GRAPPLE(7005, "hak", List.of("grapple", "linka"), "Linka Cienia", "⚓", "Mobilność", "&#8395A7",
            "Przyciąga Cię szybko w stronę bloku lub wroga (18m)", 12, Material.FISHING_ROD),
    SWAP(7006, "zamiana", List.of("swap"), "Zamiana Miejsc", "⇄", "Kontrola", "&#FF9FF3",
            "Zamienia Cię miejscami z celem, na który patrzysz (15m)", 22, Material.ENDER_EYE),
    GRAVITY(7007, "wir", List.of("grawitacja", "gravity"), "Wir Grawitacji", "◎", "Kontrola", "&#A29BFE",
            "Przyciąga wrogów w promieniu 8m prosto przed Ciebie", 20, Material.CHORUS_FRUIT),

    // ===== RZĄD 2: OFENSYWA (7) =====
    SHOCKWAVE(7008, "fala", List.of("shockwave"), "Fala Uderzeniowa", "❖", "Ofensywa", "&#FFA502",
            "Odrzuca wrogów wokół (5.5m) i zadaje 4 obr.", 15, Material.WIND_CHARGE),
    LIGHTNING(7009, "piorun", List.of("lightning"), "Gniew Pioruna", "⚡", "Ofensywa", "&#FFD32A",
            "Uderza piorunem w cel (14m), zadaje 6 obr. i oślepia", 18, Material.LIGHTNING_ROD),
    FIREBALL(7010, "ogien", List.of("kula_ognia", "fireball"), "Ognista Kula", "🔥", "Ofensywa", "&#FF6348",
            "Wystrzeliwuje kulę ognia (5 obr. + podpalenie, bez griefu)", 12, Material.FIRE_CHARGE),
    METEOR(7011, "tytan", List.of("meteor"), "Skok Tytana", "☄", "Ofensywa", "&#FF4757",
            "Skok w górę + potężne uderzenie o ziemię (5 obr. w 5m)", 20, Material.ANVIL),
    SONIC_BOOM(7012, "sonik", List.of("sonic_boom", "warden"), "Fala Wardena", "✧", "Ofensywa", "&#00D2D3",
            "Przebijający promień soniczny (14m) zadający 6 obr.", 22, Material.ECHO_SHARD),
    NOVA(7013, "nova", List.of("pierscien"), "Pierścień Ognia", "✹", "Ofensywa", "&#FF7F50",
            "Wybuch ognistego pierścienia wokół (6m) + 4.5 obr.", 18, Material.BLAZE_POWDER),
    SHARPSHOOT(7014, "strzaly", List.of("sharpshoot", "deszcz"), "Deszcz Strzał", "➳", "Ofensywa", "&#ECCC68",
            "Wystrzeliwuje salwę 5 ognistych strzał przed siebie", 15, Material.CROSSBOW),

    // ===== RZĄD 3: OBRONA, KONTROLA I WZMOCNIENIE (7) =====
    FROST(7015, "mroz", List.of("frost"), "Lodowa Fala", "❄", "Kontrola", "&#70A1FF",
            "Zamraża i spowalnia wrogów w promieniu 6m (4s)", 18, Material.PACKED_ICE),
    VENOM(7016, "jad", List.of("venom"), "Chmura Jadu", "☠", "Kontrola", "&#2ED573",
            "Trucizna II + Mdłości na wrogów (6m) i oczyszcza Ciebie", 16, Material.SPIDER_EYE),
    BLOOD(7017, "szal", List.of("blood"), "Krwawy Szał", "⚔", "Wzmocnienie", "&#FF3838",
            "Siła I, Szybkość I oraz Regeneracja II (6s)", 22, Material.REDSTONE),
    AEGIS(7018, "tarcza", List.of("aegis"), "Złota Tarcza", "🛡", "Obrona", "&#FFC312",
            "Dodaje +4 złote serca i Odporność I (5s)", 20, Material.SHIELD),
    VAMPIRE(7019, "wampir", List.of("vampire"), "Wyssanie Życia", "❤", "Wzmocnienie", "&#EA2027",
            "Wysysa 4 obr. od wrogów w 6m i leczy Cię o +3 HP/cel", 18, Material.GHAST_TEAR),
    REFLECT(7020, "odbicie", List.of("reflect", "lustro"), "Lustro Mocy", "❂", "Obrona", "&#1E90FF",
            "Przez 4s odbija 60% otrzymanych obrażeń w atakującego", 24, Material.AMETHYST_SHARD),
    EARTH_WALL(7021, "mur", List.of("earth_wall", "bariera"), "Skalna Bariera", "⛰", "Obrona", "&#D2B48C",
            "Stawia tymczasowy mur (5x3) przed Tobą na 5 sekund", 18, Material.DEEPSLATE_BRICKS);

    public static final int OP_ULTIMATE_CMD = 7022;

    private final int customModelData;
    private final String id;
    private final List<String> aliases;
    private final String displayName;
    private final String symbol;
    private final String category;
    private final String hexColor;
    private final String description;
    private final int cooldownSeconds;
    private final Material icon;

    PowerType(int customModelData, String id, List<String> aliases, String displayName, String symbol, String category,
              String hexColor, String description, int cooldownSeconds, Material icon) {
        this.customModelData = customModelData;
        this.id = id;
        this.aliases = aliases;
        this.displayName = displayName;
        this.symbol = symbol;
        this.category = category;
        this.hexColor = hexColor;
        this.description = description;
        this.cooldownSeconds = cooldownSeconds;
        this.icon = icon;
    }

    public int getCustomModelData() { return customModelData; }
    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getSymbol() { return symbol; }
    public String getCategory() { return category; }
    public String getHexColor() { return hexColor; }
    public String getStyledName() { return hexColor + symbol + " " + displayName; }
    public String getDescription() { return description; }
    public int getCooldownSeconds() { return cooldownSeconds; }
    public long getCooldownMillis() { return cooldownSeconds * 1000L; }
    public Material getIcon() { return icon; }

    public static PowerType byId(String input) {
        if (input == null || input.isBlank()) return null;
        String clean = input.trim().toLowerCase();
        for (PowerType p : values()) {
            if (p.id.equalsIgnoreCase(clean) || p.name().equalsIgnoreCase(clean)) {
                return p;
            }
            for (String alias : p.aliases) {
                if (alias.equalsIgnoreCase(clean)) return p;
            }
        }
        return null;
    }
}
