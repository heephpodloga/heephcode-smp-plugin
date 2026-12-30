/*
 * Copyright (c) 2026 HeephCode (Heeph_). All Rights Reserved.
 * Unauthorized copying, redistribution, or rebranding of this plugin is prohibited.
 */
package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Boss;
import org.bukkit.entity.ElderGuardian;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * System motywacji i progresji SMP ("żeby było po co grać!"):
 * - Kryształy Mocy (⚡) za rudy, potwory, bossy, PvP, misje i Zrzuty Skarbca
 * - Ulepszanie Mocy (Poziom I → V: aż -32% czasu odnowienia!)
 * - 8 Misji SMP z nagrodami (/misje)
 * - 6 Rang Progresji zdobywanych za grę
 * - Ranking Top 10 Graczy (/top)
 * - Event Zrzut Skarbca / Airdrop co 45 min + /event zrzut
 */
public class ProgressionManager implements Listener {

    public enum ProgMenu {
        HUB,
        QUESTS,
        TOP
    }

    public static class ProgHolder implements InventoryHolder {
        private final ProgMenu menu;
        private Inventory inventory;

        public ProgHolder(ProgMenu menu) { this.menu = menu; }
        public ProgMenu getMenu() { return menu; }
        void setInventory(Inventory inv) { this.inventory = inv; }
        @Override
        public Inventory getInventory() { return inventory; }
    }

    public record QuestDef(
            String id, String title, String statKey, int target,
            int crystalReward, Material rewardMat, int rewardAmount, String rewardLabel, Material icon
    ) {}

    private static final List<QuestDef> QUESTS = List.of(
            new QuestDef("q_powers_10", "Pierwsze Kroki", "powers_used", 10,
                    60, Material.GOLDEN_APPLE, 4, "4x Złote Jabłko", Material.FEATHER),
            new QuestDef("q_ores_20", "Górnik Głębin", "ores", 20,
                    100, Material.DIAMOND, 5, "5x Diament", Material.DIAMOND_PICKAXE),
            new QuestDef("q_mobs_35", "Pogromca Potworów", "mobs", 35,
                    120, Material.EXPERIENCE_BOTTLE, 16, "16x Butelka XP", Material.IRON_SWORD),
            new QuestDef("q_powers_75", "Mistrz Mocy", "powers_used", 75,
                    180, Material.DIAMOND, 8, "8x Diament", Material.NETHER_STAR),
            new QuestDef("q_pvp_3", "Wojownik Areny", "kills", 3,
                    200, Material.ENCHANTED_GOLDEN_APPLE, 2, "2x Kox (Zaklęte Jabłko)", Material.DIAMOND_SWORD),
            new QuestDef("q_airdrop_1", "Łowca Zrzutów", "airdrops", 1,
                    220, Material.NETHERITE_SCRAP, 2, "2x Odłamek Netherytu", Material.CHEST),
            new QuestDef("q_boss_1", "Zabójca Bossa", "bosses", 1,
                    350, Material.NETHERITE_SCRAP, 3, "3x Odłamek Netherytu", Material.DRAGON_HEAD),
            new QuestDef("q_max_lvl", "Maksymalna Potęga", "power_level", 5,
                    400, Material.TOTEM_OF_UNDYING, 1, "1x Totem Nieśmiertelności", Material.BEACON)
    );

    private static final int[] UPGRADE_COSTS = {0, 100, 250, 500, 1000}; // index = current level (1..4)
    private static final int[] QUEST_SLOTS = {10, 12, 14, 16, 28, 30, 32, 34};

    private final HeephCodeSmpPlugin plugin;
    private final File file;
    private FileConfiguration cfg;
    private final Random rng = new Random();

    // Ochrona anty-farm: bloki rud postawione przez graczy + cooldown PvP na tego samego gracza
    private final Set<Block> playerPlacedOres = new HashSet<>();
    private final Map<String, Long> pvpFarmCooldown = new HashMap<>();

    // Aktywny event Zrzut Skarbca (Airdrop)
    private Location activeAirdropLoc = null;
    private long activeAirdropExpiresAt = 0L;
    private boolean activeAirdropClaimed = false;

    public ProgressionManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "progression.yml");
        reload();

        // Co 2 sekundy: efekt cząsteczek nad aktywnym Zrzutem Skarbca + sprzątanie po wygaśnięciu
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickAirdrop, 40L, 40L);

        // Automatyczny Zrzut Skarbca co X minut (domyślnie 45 min)
        long intervalMin = Math.max(10L, plugin.getConfig().getLong("airdrop.interval-minutes", 45L));
        long intervalTicks = intervalMin * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("airdrop.enabled", true)) return;
            int minPlayers = Math.max(1, plugin.getConfig().getInt("airdrop.min-players", 1));
            if (Bukkit.getOnlinePlayers().size() >= minPlayers && activeAirdropLoc == null) {
                spawnAirdrop(null);
            }
        }, intervalTicks, intervalTicks);
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
        this.cfg = YamlConfiguration.loadConfiguration(file);
    }

    public void save() {
        try { cfg.save(file); } catch (IOException e) {
            plugin.getLogger().severe("Nie udalo sie zapisac progression.yml: " + e.getMessage());
        }
    }

    // ==================== STATYSTYKI, KRYSZTAŁY, POZIOM MOCY, RANGI ====================

    public int getCrystals(UUID u) { return cfg.getInt(u + ".crystals", 0); }
    public int getTotalEarned(UUID u) { return cfg.getInt(u + ".total_crystals", getCrystals(u)); }
    public int getPowerLevel(UUID u) { return Math.max(1, Math.min(5, cfg.getInt(u + ".power_level", 1))); }
    public int getStat(UUID u, String key) {
        if ("power_level".equals(key)) return getPowerLevel(u);
        return cfg.getInt(u + "." + key, 0);
    }

    public void addCrystals(Player p, int amount, String reason) {
        if (amount <= 0) return;
        UUID u = p.getUniqueId();
        cfg.set(u + ".name", p.getName());
        cfg.set(u + ".crystals", getCrystals(u) + amount);
        cfg.set(u + ".total_crystals", getTotalEarned(u) + amount);
        save();
        if (reason != null && !reason.isBlank()) {
            p.sendActionBar(Text.cc("&#FFD32A+" + amount + " ⚡ Kryształów Mocy &8(" + reason + ")"));
        }
    }

    private void incStat(Player p, String statKey) {
        UUID u = p.getUniqueId();
        cfg.set(u + ".name", p.getName());
        cfg.set(u + "." + statKey, cfg.getInt(u + "." + statKey, 0) + 1);
        save();
    }

    public void onPowerUsed(Player p) {
        incStat(p, "powers_used");
    }

    /** -8% cooldownu za każdy poziom powyżej I (Poziom V = -32% czasu odnowienia!). */
    public long getEffectiveCooldownMillis(UUID u, PowerType power) {
        int lvl = getPowerLevel(u);
        double mult = 1.0 - (lvl - 1) * 0.08;
        return Math.max(1500L, Math.round(power.getCooldownMillis() * mult));
    }

    public String getRankName(UUID u) {
        int total = getTotalEarned(u);
        if (total >= 4500) return "&#FFD32A&l★ Legenda HeephCode";
        if (total >= 2200) return "&#E056FD&lWładca Mocy";
        if (total >= 1000) return "&#FF4757&lWojownik SMP";
        if (total >= 450)  return "&#00D2D3Łowca Jaskiń";
        if (total >= 150)  return "&#2ED573Odkrywca";
        return "&7Nowicjusz";
    }

    public String romanLevel(int lvl) {
        return switch (lvl) {
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> "I";
        };
    }

    public boolean isQuestClaimed(UUID u, String questId) {
        return cfg.getBoolean(u + ".claimed." + questId, false);
    }

    public int countClaimedQuests(UUID u) {
        int c = 0;
        for (QuestDef q : QUESTS) if (isQuestClaimed(u, q.id())) c++;
        return c;
    }

    // ==================== EVENTY ROZGRYWKI (RUDY, MOBY, BOSSY, PVP, AIRDROP) ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlaceOre(BlockPlaceEvent e) {
        if (oreCrystalValue(e.getBlock().getType()) > 0) {
            playerPlacedOres.add(e.getBlock());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMineOre(BlockBreakEvent e) {
        Block b = e.getBlock();
        int val = oreCrystalValue(b.getType());
        if (val <= 0) return;
        if (playerPlacedOres.remove(b)) return; // Anty-exploit z Silk Touch!

        Player p = e.getPlayer();
        incStat(p, "ores");
        addCrystals(p, val, "Ruda");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, 1.55f);
    }

    private int oreCrystalValue(Material m) {
        return switch (m) {
            case ANCIENT_DEBRIS -> 25;
            case EMERALD_ORE, DEEPSLATE_EMERALD_ORE -> 12;
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> 8;
            case GOLD_ORE, DEEPSLATE_GOLD_ORE -> 3;
            default -> 0;
        };
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player killer = dead.getKiller();
        if (killer == null || killer.equals(dead)) return;

        if (dead instanceof Player victim) {
            String key = killer.getUniqueId() + "->" + victim.getUniqueId();
            long now = System.currentTimeMillis();
            if (now - pvpFarmCooldown.getOrDefault(key, 0L) < 10 * 60_000L) return;
            pvpFarmCooldown.put(key, now);
            incStat(killer, "kills");
            addCrystals(killer, 30, "PvP: " + victim.getName());
            killer.sendMessage(Text.cc("&8» &#FFD32A+30 ⚡ Kryształów Mocy &7za pokonanie &f" + victim.getName() + "&7!"));
            return;
        }

        if (dead instanceof EnderDragon) {
            incStat(killer, "bosses");
            addCrystals(killer, 350, "Smok Kresu");
            Bukkit.broadcast(Text.cc("&8» &#FFD32A&lBOSS POKONANY &8| &f" + killer.getName() + " &7zgarnął &#FFD32A+350 ⚡ &7za Smoka Kresu!"));
        } else if (dead instanceof Wither) {
            incStat(killer, "bosses");
            addCrystals(killer, 250, "Wither");
            Bukkit.broadcast(Text.cc("&8» &#FFD32A&lBOSS POKONANY &8| &f" + killer.getName() + " &7zgarnął &#FFD32A+250 ⚡ &7za Withera!"));
        } else if (dead instanceof Warden) {
            incStat(killer, "bosses");
            addCrystals(killer, 200, "Warden");
            Bukkit.broadcast(Text.cc("&8» &#FFD32A&lBOSS POKONANY &8| &f" + killer.getName() + " &7zgarnął &#FFD32A+200 ⚡ &7za Wardena!"));
        } else if (dead instanceof ElderGuardian) {
            incStat(killer, "bosses");
            addCrystals(killer, 100, "Elder Guardian");
        } else if (dead instanceof Boss) {
            incStat(killer, "bosses");
            addCrystals(killer, 100, "Boss");
        } else if (dead instanceof Monster) {
            incStat(killer, "mobs");
            EntityType t = dead.getType();
            int reward = (t == EntityType.ENDERMAN || t == EntityType.BLAZE || t == EntityType.BREEZE || t == EntityType.WITCH) ? 5 : 2;
            addCrystals(killer, reward, null);
        }
    }

    // ==================== EVENT SERWEROWY: ZRZUT SKARBCA (AIRDROP) ====================

    public boolean spawnAirdrop(Player triggerer) {
        World overworld = null;
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == World.Environment.NORMAL) { overworld = w; break; }
        }
        if (overworld == null) return false;

        clearActiveAirdrop();

        Location spawn = overworld.getSpawnLocation();
        int radius = Math.max(100, plugin.getConfig().getInt("airdrop.radius", 600));
        Location chosen = null;
        for (int attempt = 0; attempt < 25; attempt++) {
            int dx = rng.nextInt(radius * 2 + 1) - radius;
            int dz = rng.nextInt(radius * 2 + 1) - radius;
            int x = spawn.getBlockX() + dx;
            int z = spawn.getBlockZ() + dz;
            int y = overworld.getHighestBlockYAt(x, z);
            Block ground = overworld.getBlockAt(x, y, z);
            if (!ground.isLiquid() && ground.getType().isSolid()) {
                chosen = new Location(overworld, x, y + 1, z);
                break;
            }
        }
        if (chosen == null) return false;

        Block chestBlock = chosen.getBlock();
        chestBlock.setType(Material.CHEST);
        if (chestBlock.getState() instanceof Chest chest) {
            Inventory inv = chest.getBlockInventory();
            inv.setItem(4, new ItemStack(Material.DIAMOND, 4 + rng.nextInt(5)));
            inv.setItem(11, new ItemStack(Material.GOLDEN_APPLE, 3 + rng.nextInt(4)));
            inv.setItem(13, new ItemStack(Material.NETHERITE_SCRAP, 1 + rng.nextInt(2)));
            inv.setItem(15, new ItemStack(Material.ENDER_PEARL, 4 + rng.nextInt(5)));
            inv.setItem(22, new ItemStack(Material.EXPERIENCE_BOTTLE, 16 + rng.nextInt(17)));
            if (rng.nextInt(100) < 40) {
                inv.setItem(2, new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 1));
            }
            if (rng.nextInt(100) < 35) {
                inv.setItem(6, new ItemStack(Material.TOTEM_OF_UNDYING, 1));
            }
            inv.setItem(20, new ItemStack(Material.WIND_CHARGE, 8 + rng.nextInt(9)));
            inv.setItem(24, new ItemStack(Material.GOLD_INGOT, 8 + rng.nextInt(9)));
        }

        this.activeAirdropLoc = chosen;
        this.activeAirdropClaimed = false;
        this.activeAirdropExpiresAt = System.currentTimeMillis() + 15 * 60_000L; // 15 min

        // Fajerwerk na miejscu zrzutu
        launchFirework(chosen.clone().add(0.5, 1.2, 0.5));

        Bukkit.broadcast(Text.cc("&8&m----------------------------------------------"));
        Bukkit.broadcast(Text.cc("&#FFD32A&l☄ ZRZUT SKARBCA HEEPHCODE!"));
        Bukkit.broadcast(Text.cc("&7Na świecie spadła legendarna skrzynia z lootem i &#FFD32A+120 ⚡&7!"));
        Bukkit.broadcast(Text.cc("&7Koordynaty: &#7DF9FF&lX: " + chosen.getBlockX() + "  Y: " + chosen.getBlockY() + "  Z: " + chosen.getBlockZ()));
        Bukkit.broadcast(Text.cc("&8Kto pierwszy dobiegnie i ją otworzy, zgarnia nagrodę!"));
        Bukkit.broadcast(Text.cc("&8&m----------------------------------------------"));
        for (Player pl : Bukkit.getOnlinePlayers()) {
            pl.playSound(pl.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.3f);
        }
        return true;
    }

    private void tickAirdrop() {
        if (activeAirdropLoc == null) return;
        if (System.currentTimeMillis() > activeAirdropExpiresAt
                || activeAirdropLoc.getBlock().getType() != Material.CHEST) {
            clearActiveAirdrop();
            return;
        }
        Location pLoc = activeAirdropLoc.clone().add(0.5, 1.0, 0.5);
        if (pLoc.getWorld() != null && pLoc.getWorld().isChunkLoaded(pLoc.getBlockX() >> 4, pLoc.getBlockZ() >> 4)) {
            pLoc.getWorld().spawnParticle(Particle.END_ROD, pLoc, 10, 0.4, 1.6, 0.4, 0.02);
            pLoc.getWorld().spawnParticle(Particle.FLAME, pLoc, 6, 0.5, 0.4, 0.5, 0.02);
        }
    }

    public void clearActiveAirdrop() {
        if (activeAirdropLoc != null && activeAirdropLoc.getBlock().getType() == Material.CHEST) {
            if (activeAirdropLoc.getBlock().getState() instanceof Chest c) {
                c.getBlockInventory().clear();
            }
            activeAirdropLoc.getBlock().setType(Material.AIR);
        }
        activeAirdropLoc = null;
        activeAirdropClaimed = false;
        activeAirdropExpiresAt = 0L;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpenAirdropChest(PlayerInteractEvent e) {
        if (activeAirdropLoc == null || activeAirdropClaimed) return;
        if (e.getClickedBlock() == null) return;
        if (!e.getClickedBlock().getLocation().equals(activeAirdropLoc)) return;

        activeAirdropClaimed = true;
        Player p = e.getPlayer();
        incStat(p, "airdrops");
        addCrystals(p, 120, "Zrzut Skarbca");
        launchFirework(activeAirdropLoc.clone().add(0.5, 1.5, 0.5));
        Bukkit.broadcast(Text.cc("&8» &#FFD32A&l☄ SKARBIEC ZDOBYTY! &f" + p.getName() + " &7otworzył Zrzut Skarbca i zgarnął &#FFD32A+120 ⚡&7!"));
    }

    // ==================== GUI: POSTĘP I ULEPSZANIE (/postep, /ulepsz) ====================

    public void openProgressionHub(Player p) {
        UUID u = p.getUniqueId();
        ProgHolder holder = new ProgHolder(ProgMenu.HUB);
        Inventory inv = Bukkit.createInventory(holder, 45, Text.cc("&#FFD32A&l✦ POSTĘP I ULEPSZANIE MOCY"));
        holder.setInventory(inv);
        fillBorder(inv, 45);

        int crystals = getCrystals(u);
        int lvl = getPowerLevel(u);
        int reductionPct = (lvl - 1) * 8;
        int claimed = countClaimedQuests(u);

        // Profil gracza (slot 13)
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(p);
            sm.displayName(Text.cc("&#FFD32A&l" + p.getName() + " &8▸ " + getRankName(u)));
            sm.lore(List.of(
                    Text.cc("&7Kryształy Mocy: &#FFD32A&l" + crystals + " ⚡"),
                    Text.cc("&7Poziom Mocy: &#7DF9FF&l" + romanLevel(lvl) + " &8(-" + reductionPct + "% cooldownu)"),
                    Text.cc("&7Ukończone Misje: &a" + claimed + "/" + QUESTS.size()),
                    Text.cc("&7Rudy: &e" + getStat(u, "ores") + " &8• &7Moby: &e" + getStat(u, "mobs") + " &8• &7PvP: &c" + getStat(u, "kills")),
                    Text.cc("&7Bossy: &d" + getStat(u, "bosses") + " &8• &7Zrzuty: &6" + getStat(u, "airdrops"))
            ));
            head.setItemMeta(sm);
        }
        inv.setItem(13, head);

        // Ulepsz Poziom Mocy (slot 20)
        if (lvl < 5) {
            int cost = UPGRADE_COSTS[lvl];
            boolean canAfford = crystals >= cost;
            inv.setItem(20, makeItem(canAfford ? Material.NETHER_STAR : Material.ANVIL,
                    "&#7DF9FF&l⬆ Ulepsz Moc: " + romanLevel(lvl) + " → " + romanLevel(lvl + 1), canAfford,
                    "&7Aktualny bonus: &e-" + reductionPct + "% czasu odnowienia",
                    "&7Po ulepszeniu: &a-" + (lvl * 8) + "% czasu odnowienia!",
                    "",
                    "&7Koszt: " + (canAfford ? "&a" : "&c") + cost + " ⚡ Kryształów",
                    canAfford ? "&e▸ Kliknij, aby ulepszyć!" : "&c✖ Zdobądź więcej Kryształów w grze i /misje!"));
        } else {
            inv.setItem(20, makeItem(Material.BEACON, "&#FFD32A&l★ MAKSYMALNY POZIOM V!", true,
                    "&aOsiągnąłeś maksymalny poziom mocy!",
                    "&7Wszystkie Twoje moce ładują się o &a32% szybciej&7!"));
        }

        // Misje SMP (slot 22)
        int readyQuests = 0;
        for (QuestDef q : QUESTS) {
            if (!isQuestClaimed(u, q.id()) && getStat(u, q.statKey()) >= q.target()) readyQuests++;
        }
        inv.setItem(22, makeItem(Material.BOOK, "&#2ED573&l📜 Misje SMP &8(/misje)", readyQuests > 0,
                "&7Wykonuj wyzwania i odbieraj Kryształy + loot!",
                "&7Ukończone: &a" + claimed + "/" + QUESTS.size(),
                readyQuests > 0 ? "&a&l✔ MASZ " + readyQuests + " NAGRODY DO ODEBRANIA!" : "&e▸ Kliknij, aby zobaczyć misje"));

        // Ranking Top 10 (slot 24)
        inv.setItem(24, makeItem(Material.GOLD_INGOT, "&#FFD32A&l🏆 Ranking Top 10 &8(/top)", false,
                "&7Zobacz najlepszych graczy HeephCode SMP!",
                "&e▸ Kliknij, aby otworzyć ranking"));

        // Aktywny Zrzut Skarbca (slot 31)
        if (activeAirdropLoc != null && !activeAirdropClaimed) {
            inv.setItem(31, makeItem(Material.CHEST, "&#FF9FF3&l☄ AKTYWNY ZRZUT SKARBCA!", true,
                    "&7Skarbiec czeka na zdobywcę!",
                    "&7Koordynaty: &#7DF9FFX: " + activeAirdropLoc.getBlockX()
                            + " Y: " + activeAirdropLoc.getBlockY()
                            + " Z: " + activeAirdropLoc.getBlockZ(),
                    "&7Nagroda: &#FFD32A+120 ⚡ &7+ diamenty i netheryt!"));
        } else {
            inv.setItem(31, makeItem(Material.COMPASS, "&7&l☄ Zrzuty Skarbca (Event)", false,
                    "&7Co &e" + plugin.getConfig().getLong("airdrop.interval-minutes", 45L) + " min &7na świecie spada",
                    "&7Skrzynia Skarbca z koordynatami na czacie!",
                    "&8Jak zdobywać ⚡: Rudy, Moby, Bossy, PvP, Misje!"));
        }

        inv.setItem(36, makeItem(Material.ARROW, "&e&l◀ Menu Główne", false));
        inv.setItem(44, makeItem(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij", false));
        p.openInventory(inv);
    }

    // ==================== GUI: MISJE SMP (/misje) ====================

    public void openQuestsGui(Player p) {
        UUID u = p.getUniqueId();
        ProgHolder holder = new ProgHolder(ProgMenu.QUESTS);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#2ED573&l📜 MISJE HEEPHCODE SMP"));
        holder.setInventory(inv);
        fillBorder(inv, 54);

        for (int i = 0; i < QUESTS.size() && i < QUEST_SLOTS.length; i++) {
            QuestDef q = QUESTS.get(i);
            int cur = Math.min(q.target(), getStat(u, q.statKey()));
            boolean done = cur >= q.target();
            boolean claimed = isQuestClaimed(u, q.id());

            List<String> lore = new ArrayList<>();
            lore.add("&7Postęp: " + (done ? "&a" : "&e") + cur + "&7/&f" + q.target());
            lore.add("&7Nagroda: &#FFD32A+" + q.crystalReward() + " ⚡ &8+ &b" + q.rewardLabel());
            lore.add("");
            if (claimed) lore.add("&8✔ Nagroda odebrana");
            else if (done) lore.add("&a&l▸ KLIKNIJ, ABY ODEBRAĆ NAGRODĘ!");
            else lore.add("&7Graj na SMP, aby ukończyć tę misję.");

            Material mat = claimed ? Material.LIME_STAINED_GLASS_PANE : q.icon();
            String name = (claimed ? "&8✔ " : (done ? "&a&l★ " : "&#FFD32A&l")) + q.title();
            inv.setItem(QUEST_SLOTS[i], makeItem(mat, name, done && !claimed, lore));
        }

        inv.setItem(45, makeItem(Material.ARROW, "&e&l◀ Powrót do Postępu", false));
        inv.setItem(53, makeItem(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij", false));
        p.openInventory(inv);
    }

    // ==================== GUI: RANKING TOP 10 (/top) ====================

    public void openTopGui(Player p) {
        ProgHolder holder = new ProgHolder(ProgMenu.TOP);
        Inventory inv = Bukkit.createInventory(holder, 45, Text.cc("&#FFD32A&l🏆 RANKING TOP 10 SMP"));
        holder.setInventory(inv);
        fillBorder(inv, 45);

        List<UUID> ids = new ArrayList<>();
        for (String key : cfg.getKeys(false)) {
            try { ids.add(UUID.fromString(key)); } catch (IllegalArgumentException ignored) {}
        }
        ids.sort(Comparator.comparingInt(this::getTotalEarned).reversed());

        int[] topSlots = {13, 20, 21, 22, 23, 24, 29, 30, 32, 33};
        for (int i = 0; i < Math.min(10, ids.size()); i++) {
            UUID u = ids.get(i);
            String name = cfg.getString(u + ".name", "Gracz");
            OfflinePlayer op = Bukkit.getOfflinePlayer(u);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(op);
                String medal = i == 0 ? "&#FFD32A&l🥇 #1 " : (i == 1 ? "&f&l🥈 #2 " : (i == 2 ? "&#FFA502&l🥉 #3 " : "&7#" + (i + 1) + " "));
                sm.displayName(Text.cc(medal + "&e" + name));
                sm.lore(List.of(
                        Text.cc("&7Ranga: " + getRankName(u)),
                        Text.cc("&7Zdobyte Kryształy: &#FFD32A" + getTotalEarned(u) + " ⚡"),
                        Text.cc("&7Poziom Mocy: &#7DF9FF" + romanLevel(getPowerLevel(u))),
                        Text.cc("&7PvP: &c" + getStat(u, "kills") + " &8• &7Misje: &a" + countClaimedQuests(u) + "/" + QUESTS.size())
                ));
                head.setItemMeta(sm);
            }
            inv.setItem(topSlots[i], head);
        }

        inv.setItem(36, makeItem(Material.ARROW, "&e&l◀ Powrót do Postępu", false));
        inv.setItem(44, makeItem(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij", false));
        p.openInventory(inv);
    }

    // ==================== KLIKNIĘCIA W GUI PROGRESJI ====================

    @EventHandler
    public void onProgGuiClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getInventory().getHolder() instanceof ProgHolder holder)) return;

        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;

        int slot = e.getSlot();
        UUID u = p.getUniqueId();

        switch (holder.getMenu()) {
            case HUB -> {
                if (slot == 36) { plugin.getGui().openMainMenu(p); return; }
                if (slot == 44) { p.closeInventory(); return; }
                if (slot == 22) { p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f); openQuestsGui(p); return; }
                if (slot == 24) { p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f); openTopGui(p); return; }
                if (slot == 20) {
                    int lvl = getPowerLevel(u);
                    if (lvl >= 5) return;
                    int cost = UPGRADE_COSTS[lvl];
                    int cur = getCrystals(u);
                    if (cur < cost) {
                        p.sendMessage(Text.cc("&8» &cPotrzebujesz jeszcze &e" + (cost - cur) + " ⚡ &cKryształów Mocy!"));
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                        return;
                    }
                    cfg.set(u + ".name", p.getName());
                    cfg.set(u + ".crystals", cur - cost);
                    cfg.set(u + ".power_level", lvl + 1);
                    save();
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.25f);
                    launchFirework(p.getLocation().add(0, 1, 0));
                    p.sendMessage(Text.cc("&8» &#7DF9FF&lULEPSZENIE MOCY! &fOsiągnięto Poziom &#FFD32A"
                            + romanLevel(lvl + 1) + " &8(-" + (lvl * 8) + "% czasu odnowienia)!"));
                    openProgressionHub(p);
                }
            }
            case QUESTS -> {
                if (slot == 45) { openProgressionHub(p); return; }
                if (slot == 53) { p.closeInventory(); return; }
                for (int i = 0; i < QUESTS.size() && i < QUEST_SLOTS.length; i++) {
                    if (QUEST_SLOTS[i] != slot) continue;
                    QuestDef q = QUESTS.get(i);
                    if (isQuestClaimed(u, q.id())) return;
                    if (getStat(u, q.statKey()) < q.target()) {
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.0f);
                        return;
                    }
                    cfg.set(u + ".claimed." + q.id(), true);
                    save();
                    addCrystals(p, q.crystalReward(), "Misja: " + q.title());
                    ItemStack rewardItem = new ItemStack(q.rewardMat(), q.rewardAmount());
                    var left = p.getInventory().addItem(rewardItem);
                    for (ItemStack drop : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), drop);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.3f);
                    p.sendMessage(Text.cc("&8» &a&lMISJA UKOŃCZONA: &f" + q.title()
                            + " &8| &7Nagroda: &#FFD32A+" + q.crystalReward() + " ⚡ &8+ &b" + q.rewardLabel()));
                    openQuestsGui(p);
                    return;
                }
            }
            case TOP -> {
                if (slot == 36) { openProgressionHub(p); return; }
                if (slot == 44) { p.closeInventory(); }
            }
        }
    }

    private void launchFirework(Location loc) {
        if (loc.getWorld() == null) return;
        loc.getWorld().spawn(loc, Firework.class, fw -> {
            FireworkMeta fm = fw.getFireworkMeta();
            fm.setPower(1);
            fm.addEffect(FireworkEffect.builder()
                    .with(FireworkEffect.Type.STAR)
                    .withColor(Color.YELLOW, Color.AQUA)
                    .withFade(Color.PURPLE)
                    .trail(true)
                    .build());
            fw.setFireworkMeta(fm);
        });
    }

    private void fillBorder(Inventory inv, int size) {
        ItemStack bg = makeItem(Material.GRAY_STAINED_GLASS_PANE, " ", false);
        ItemStack border = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", false);
        for (int i = 0; i < size; i++) {
            int r = i / 9, c = i % 9;
            inv.setItem(i, (r == 0 || r == (size / 9) - 1 || c == 0 || c == 8) ? border : bg);
        }
    }

    private ItemStack makeItem(Material mat, String name, boolean glow, String... lore) {
        return makeItem(mat, name, glow, List.of(lore));
    }

    private ItemStack makeItem(Material mat, String name, boolean glow, List<String> lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Text.cc(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> comps = new ArrayList<>();
                for (String l : lore) comps.add(Text.cc(l));
                meta.lore(comps);
            }
            if (glow) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
