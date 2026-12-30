package pl.heephcode.smp;

import org.bukkit.Material;

import java.util.List;

public enum PowerType {
    // ===== RZĄD 1: MOBILNOŚĆ I KONTROLA (7) =====
    DASH(7001, "\uE001", "zryw", List.of("dash"), "Zryw Wiatru", "✦", "Mobilność", "&#7DF9FF",
            "Wystrzał do przodu + brak obrażeń od upadku (3.5s)", 10, Material.FEATHER),
    BLINK(7002, "\uE002", "cien", List.of("blink"), "Skok Cienia", "◈", "Mobilność", "&#B57EDC",
            "Natychmiastowy teleport do 7 kratek przed siebie", 14, Material.ENDER_PEARL),
    PHANTOM(7003, "\uE003", "widmo", List.of("phantom"), "Krok Widma", "☁", "Mobilność", "&#C8D6E5",
            "Niewidzialność + Szybkość II na 4.5s w chmurze dymu", 22, Material.PHANTOM_MEMBRANE),
    TIME_RECALL(7004, "\uE004", "czas", List.of("cofniecie", "time_recall"), "Cofnięcie Czasu", "⏳", "Mobilność", "&#48DBFB",
            "Cofa Cię o 4s wstecz, gasi ogień i leczy +4 HP", 25, Material.CLOCK),
    GRAPPLE(7005, "\uE005", "hak", List.of("grapple", "linka"), "Linka Cienia", "⚓", "Mobilność", "&#A4B0BE",
            "Przyciąga Cię szybko w stronę bloku lub wroga (18m)", 12, Material.FISHING_ROD),
    SWAP(7006, "\uE006", "zamiana", List.of("swap"), "Zamiana Miejsc", "⇄", "Kontrola", "&#FF9FF3",
            "Zamienia Cię miejscami z celem, na który patrzysz (15m)", 22, Material.ENDER_EYE),
    GRAVITY(7007, "\uE007", "wir", List.of("grawitacja", "gravity"), "Wir Grawitacji", "◎", "Kontrola", "&#A29BFE",
            "Przyciąga wrogów w promieniu 8m prosto przed Ciebie", 20, Material.CHORUS_FRUIT),

    // ===== RZĄD 2: OFENSYWA (7) =====
    SHOCKWAVE(7008, "\uE008", "fala", List.of("shockwave"), "Fala Uderzeniowa", "❖", "Ofensywa", "&#FFA502",
            "Odrzuca wrogów wokół (5.5m) i zadaje 4 obr.", 15, Material.WIND_CHARGE),
    LIGHTNING(7009, "\uE009", "piorun", List.of("lightning"), "Gniew Pioruna", "⚡", "Ofensywa", "&#FFD32A",
            "Uderza piorunem w cel (14m), zadaje 6 obr. i oślepia", 18, Material.LIGHTNING_ROD),
    FIREBALL(7010, "\uE00A", "ogien", List.of("kula_ognia", "fireball"), "Ognista Kula", "🔥", "Ofensywa", "&#FF6348",
            "Wystrzeliwuje kulę ognia (5 obr. + podpalenie, bez griefu)", 12, Material.FIRE_CHARGE),
    METEOR(7011, "\uE00B", "tytan", List.of("meteor"), "Skok Tytana", "☄", "Ofensywa", "&#FF4757",
            "Skok w górę + potężne uderzenie o ziemię (5 obr. w 5m)", 20, Material.ANVIL),
    SONIC_BOOM(7012, "\uE00C", "sonik", List.of("sonic_boom", "warden"), "Fala Wardena", "✧", "Ofensywa", "&#00D2D3",
            "Przebijający promień soniczny (14m) zadający 6 obr.", 22, Material.ECHO_SHARD),
    NOVA(7013, "\uE00D", "nova", List.of("pierscien"), "Pierścień Ognia", "✹", "Ofensywa", "&#FF7F50",
            "Wybuch ognistego pierścienia wokół (6m) + 4.5 obr.", 18, Material.BLAZE_POWDER),
    SHARPSHOOT(7014, "\uE00E", "strzaly", List.of("sharpshoot", "deszcz"), "Deszcz Strzał", "➳", "Ofensywa", "&#ECCC68",
            "Wystrzeliwuje salwę 5 ognistych strzał przed siebie", 15, Material.CROSSBOW),

    // ===== RZĄD 3: OBRONA, KONTROLA I WZMOCNIENIE (7) =====
    FROST(7015, "\uE00F", "mroz", List.of("frost"), "Lodowa Fala", "❄", "Kontrola", "&#70A1FF",
            "Zamraża i spowalnia wrogów w promieniu 6m (4s)", 18, Material.PACKED_ICE),
    VENOM(7016, "\uE010", "jad", List.of("venom"), "Chmura Jadu", "☠", "Kontrola", "&#2ED573",
            "Trucizna II + Mdłości na wrogów (6m) i oczyszcza Ciebie", 16, Material.SPIDER_EYE),
    BLOOD(7017, "\uE011", "szal", List.of("blood"), "Krwawy Szał", "⚔", "Wzmocnienie", "&#FF3838",
            "Siła I, Szybkość I oraz Regeneracja II (6s)", 22, Material.REDSTONE),
    AEGIS(7018, "\uE012", "tarcza", List.of("aegis"), "Złota Tarcza", "🛡", "Obrona", "&#FFC312",
            "Dodaje +4 złote serca i Odporność I (5s)", 20, Material.SHIELD),
    VAMPIRE(7019, "\uE013", "wampir", List.of("vampire"), "Wyssanie Życia", "❤", "Wzmocnienie", "&#EA2027",
            "Wysysa 4 obr. od wrogów w 6m i leczy Cię o +3 HP/cel", 18, Material.GHAST_TEAR),
    REFLECT(7020, "\uE014", "odbicie", List.of("reflect", "lustro"), "Lustro Mocy", "❂", "Obrona", "&#1E90FF",
            "Przez 4s odbija 60% otrzymanych obrażeń w atakującego", 24, Material.AMETHYST_SHARD),
    EARTH_WALL(7021, "\uE015", "mur", List.of("earth_wall", "bariera"), "Skalna Bariera", "⛰", "Obrona", "&#D2B48C",
            "Stawia tymczasowy mur (5x3) przed Tobą na 5 sekund", 18, Material.DEEPSLATE_BRICKS),

    // ===== RZĄD 4: 7 NOWYCH ELITARNYCH UMIEJĘTNOŚCI (7) =====
    BLACK_HOLE(7023, "\uE017", "czarnadziura", List.of("blackhole", "dziura"), "Czarna Dziura", "◉", "Kontrola", "&#9B59B6",
            "Tworzy wir (3s), który wciąga wrogów w 7m i zadaje obrażenia", 26, Material.OBSIDIAN),
    TORNADO(7024, "\uE018", "tornado", List.of("wicher", "cyklon"), "Tornado", "🌀", "Ofensywa", "&#DFF9FB",
            "Wypuszcza wirujące tornado (10m) podrzucające wrogów (4 obr.)", 20, Material.BREEZE_ROD),
    HEAL_AURA(7025, "\uE019", "leczenie", List.of("heal", "swiatlo"), "Krąg Światła", "✚", "Wzmocnienie", "&#FFEAA7",
            "Leczy +6 HP, daje Regenerację II (4s) i gasi ogień", 24, Material.GOLDEN_APPLE),
    STUN(7026, "\uE01A", "ogluszenie", List.of("stun", "dzwon"), "Fala Ogłuszenia", "✹", "Kontrola", "&#FDCB6E",
            "Ogłusza wrogów w promieniu 6m (Slowness IV + Oślepienie, 2.5s)", 22, Material.BELL),
    METEOR_RAIN(7027, "\uE01B", "deszczognia", List.of("meteory", "rain"), "Deszcz Meteorów", "☄", "Ofensywa", "&#FF7675",
            "Zrzuca z nieba 5 ognistych meteorów w punkt (14m, bez griefu)", 26, Material.MAGMA_CREAM),
    CLONE_DASH(7028, "\uE01C", "kopia", List.of("clone", "zmylka"), "Zmyłka Cienia", "◈", "Mobilność", "&#74B9FF",
            "Odskok + niewidzialność (2s), zostawia wybuchową kopię (4.5 obr.)", 18, Material.ARMOR_STAND),
    BERSERK_LEAP(7029, "\uE01D", "skok", List.of("leap", "lowca"), "Skok Łowcy", "⚔", "Ofensywa", "&#55EFC4",
            "Błyskawiczny doskok prosto do wroga (12m) + 4 obr. + Wither", 14, Material.RABBIT_FOOT);

    public static final int OP_ULTIMATE_CMD = 7022;
    public static final String HUD_READY = "\uE020";
    public static final String HUD_CD = "\uE021";
    public static final String HUD_PIP_FULL = "\uE022";
    public static final String HUD_PIP_EMPTY = "\uE023";
    public static final String HUD_OP = "\uE024";
    public static final String HUD_DIV = "\uE025";

    private final int customModelData;
    private final String hudGlyph;
    private final String id;
    private final List<String> aliases;
    private final String displayName;
    private final String symbol;
    private final String category;
    private final String hexColor;
    private final String description;
    private final int cooldownSeconds;
    private final Material icon;

    PowerType(int customModelData, String hudGlyph, String id, List<String> aliases, String displayName, String symbol, String category,
              String hexColor, String description, int cooldownSeconds, Material icon) {
        this.customModelData = customModelData;
        this.hudGlyph = hudGlyph;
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
    public String getHudGlyph() { return hudGlyph; }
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
            if (p.id.equalsIgnoreCase(clean) || p.name().equalsIgnoreCase(clean)) return p;
            for (String alias : p.aliases) {
                if (alias.equalsIgnoreCase(clean)) return p;
            }
        }
        return null;
    }
}
