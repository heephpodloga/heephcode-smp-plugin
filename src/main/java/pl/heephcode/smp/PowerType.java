package pl.heephcode.smp;

import org.bukkit.Material;

public enum PowerType {
    DASH("dash", "Zryw (Dash)", "Wystrzal do przodu + brak obrazen od upadku (3s)", 10, Material.FEATHER),
    BLINK("blink", "Skok Cienia", "Teleport do 7 kratek przed siebie", 14, Material.ENDER_PEARL),
    SHOCKWAVE("shockwave", "Fala Uderzeniowa", "Odrzuca wrogow wokol (5.5m) i zadaje 4 obr.", 15, Material.WIND_CHARGE),
    FROST("frost", "Zamrozenie", "Spowalnia i oslabia wrogow w promieniu 6m (4s)", 18, Material.PACKED_ICE),
    BLOOD("blood", "Krwawy Szal", "Sila I, Szybkosc I oraz Regeneracja II (6s)", 22, Material.REDSTONE),
    AEGIS("aegis", "Tarcza Energii", "Dodaje +4 zlote serca i Odpornosc I (5s)", 20, Material.SHIELD);

    private final String id;
    private final String displayName;
    private final String description;
    private final int cooldownSeconds;
    private final Material icon;

    PowerType(String id, String displayName, String description, int cooldownSeconds, Material icon) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.cooldownSeconds = cooldownSeconds;
        this.icon = icon;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getDescription() { return description; }
    public int getCooldownSeconds() { return cooldownSeconds; }
    public long getCooldownMillis() { return cooldownSeconds * 1000L; }
    public Material getIcon() { return icon; }

    public static PowerType byId(String id) {
        if (id == null || id.isEmpty()) return null;
        for (PowerType p : values()) {
            if (p.id.equalsIgnoreCase(id)) return p;
        }
        return null;
    }
}
