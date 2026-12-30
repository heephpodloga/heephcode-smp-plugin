package pl.heephcode.smp;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AdminSystemManager implements Listener {

    public enum AdminMenu {
        MAIN,
        PLAYERS,
        TARGET,
        BANS,
        CHECK_VERDICT,
        REPORTS
    }

    public static class AdminHolder implements InventoryHolder {
        private final AdminMenu type;
        private final UUID targetUuid;
        private final Map<Integer, UUID> playerSlots = new HashMap<>();
        private final Map<Integer, String> banSlots = new HashMap<>();
        private final Map<Integer, Integer> reportSlots = new HashMap<>();
        private Inventory inventory;

        public AdminHolder(AdminMenu type, UUID targetUuid) {
            this.type = type;
            this.targetUuid = targetUuid;
        }

        public AdminMenu getType() { return type; }
        public UUID getTargetUuid() { return targetUuid; }
        public Map<Integer, UUID> getPlayerSlots() { return playerSlots; }
        public Map<Integer, String> getBanSlots() { return banSlots; }
        public Map<Integer, Integer> getReportSlots() { return reportSlots; }
        void setInventory(Inventory inv) { this.inventory = inv; }
        @Override
        public Inventory getInventory() { return inventory; }
    }

    public static class CheckSession {
        public final UUID playerUuid;
        public final String playerName;
        public final UUID adminUuid;
        public final String adminName;
        public final Location returnLoc;
        public final BossBar bar;

        public CheckSession(Player target, Player admin, Location returnLoc) {
            this.playerUuid = target.getUniqueId();
            this.playerName = target.getName();
            this.adminUuid = admin.getUniqueId();
            this.adminName = admin.getName();
            this.returnLoc = returnLoc;
            this.bar = BossBar.bossBar(
                    Text.cc("&#FF4757&lSPRAWDZANIE &8| &7Wykonuj polecenia &f" + admin.getName() + " &8| &#FFD32A/przyznajesie"),
                    1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        }
    }

    private final HeephCodeSmpPlugin plugin;
    private final File file;
    private FileConfiguration cfg;

    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();
    private final Set<UUID> godMode = ConcurrentHashMap.newKeySet();
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();
    private final Map<UUID, CheckSession> checkSessions = new ConcurrentHashMap<>();
    private final Map<UUID, Long> reportCd = new ConcurrentHashMap<>();
    private final java.text.SimpleDateFormat reportDateFmt = new java.text.SimpleDateFormat("dd.MM HH:mm");
    private boolean chatEnabled = true;

    public AdminSystemManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "admin.yml");
        reload();

        // Przypomnienie dla graczy w trakcie sprawdzania
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (CheckSession s : checkSessions.values()) {
                Player t = Bukkit.getPlayer(s.playerUuid);
                if (t != null && t.isOnline()) {
                    Text.title(t, "&#FF4757&lJESTEŚ SPRAWDZANY!",
                            "&7Słuchaj &f" + s.adminName + " &8• &#FFD32A/przyznajesie", 150, 2200, 300);
                }
            }
        }, 40L, 60L);
    }

    public synchronized void reload() {
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        if (!file.exists()) {
            try {
                file.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Nie udalo sie utworzyc admin.yml: " + e.getMessage());
            }
        }
        cfg = YamlConfiguration.loadConfiguration(file);
        vanished.clear();
        godMode.clear();
        frozen.clear();
        loadUuidSet("states.vanish", vanished);
        loadUuidSet("states.god", godMode);
        loadUuidSet("states.freeze", frozen);
        chatEnabled = cfg.getBoolean("chat.enabled", true);
    }

    public synchronized void save() {
        cfg.set("states.vanish", vanished.stream().map(UUID::toString).toList());
        cfg.set("states.god", godMode.stream().map(UUID::toString).toList());
        cfg.set("states.freeze", frozen.stream().map(UUID::toString).toList());
        cfg.set("chat.enabled", chatEnabled);
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Nie udalo sie zapisac admin.yml: " + e.getMessage());
        }
    }

    private void loadUuidSet(String path, Set<UUID> dest) {
        for (String s : cfg.getStringList(path)) {
            try { dest.add(UUID.fromString(s)); } catch (Exception ignored) {}
        }
    }

    public void shutdown() {
        for (CheckSession s : new ArrayList<>(checkSessions.values())) {
            Player t = Bukkit.getPlayer(s.playerUuid);
            if (t != null) t.hideBossBar(s.bar);
            Player a = Bukkit.getPlayer(s.adminUuid);
            if (a != null) a.hideBossBar(s.bar);
        }
        checkSessions.clear();
        save();
    }

    // ==================== BANY / TEMPBANY / BANIP / UNBAN / KICK ====================

    private String formatBanScreen(long until, String reason, String by, boolean ipBan) {
        String timeStr = until <= 0L ? "&4NA ZAWSZE"
                : "&e" + Text.formatDuration(Math.max(1L, (until - System.currentTimeMillis()) / 1000L));
        String contact = plugin.getConfig().getString("admin.ban-contact", "&7Odwołanie od bana napisz do administracji.");
        return "&4&l" + (ipBan ? "TWOJE IP ZOSTAŁO ZBANOWANE!" : "ZOSTAŁEŚ ZBANOWANY!") + "\n"
                + "\n&7Czas: " + timeStr
                + "\n&7Powód: &c&l" + reason
                + "\n&7Nadał: &f" + by
                + "\n\n" + contact;
    }

    public void banPlayer(CommandSender by, String targetName, long durationSec, String reason, boolean ipBan) {
        Player online = Bukkit.getPlayerExact(targetName);
        OfflinePlayer op = online != null ? online : Bukkit.getOfflinePlayer(targetName);
        long until = durationSec <= 0L ? 0L : System.currentTimeMillis() + durationSec * 1000L;
        String cleanReason = (reason == null || reason.isBlank()) ? "ZŁAMANIE REGULAMINU" : reason.trim();
        String realName = online != null ? online.getName() : targetName;

        synchronized (this) {
            if (ipBan) {
                String ip = (online != null && online.getAddress() != null && online.getAddress().getAddress() != null)
                        ? online.getAddress().getAddress().getHostAddress() : null;
                if (ip == null) {
                    by.sendMessage(Text.cc("&8» &cGracz musi być online, aby zbanować jego IP."));
                    return;
                }
                String ipKey = ip.replace(".", "_").replace(":", "_");
                cfg.set("bans.ips." + ipKey + ".name", realName);
                cfg.set("bans.ips." + ipKey + ".until", until);
                cfg.set("bans.ips." + ipKey + ".reason", cleanReason);
                cfg.set("bans.ips." + ipKey + ".by", by.getName());
            }
            String uKey = op.getUniqueId().toString();
            cfg.set("bans.players." + uKey + ".name", realName);
            cfg.set("bans.players." + uKey + ".until", until);
            cfg.set("bans.players." + uKey + ".reason", cleanReason);
            cfg.set("bans.players." + uKey + ".by", by.getName());
            save();
        }

        if (online != null) {
            online.kick(Text.cc(formatBanScreen(until, cleanReason, by.getName(), ipBan)));
        }
        String durTxt = until <= 0L ? "NA ZAWSZE" : Text.formatDuration(durationSec);
        Bukkit.broadcast(Text.cc("&4&lBAN &8» &f" + realName + " &8(&e" + durTxt + "&8) &7za: &c" + cleanReason));
    }

    public boolean unban(String name) {
        boolean found = false;
        synchronized (this) {
            ConfigurationSection ps = cfg.getConfigurationSection("bans.players");
            if (ps != null) {
                for (String k : new ArrayList<>(ps.getKeys(false))) {
                    if (name.equalsIgnoreCase(ps.getString(k + ".name", ""))) {
                        ps.set(k, null);
                        found = true;
                    }
                }
            }
            ConfigurationSection is = cfg.getConfigurationSection("bans.ips");
            if (is != null) {
                for (String k : new ArrayList<>(is.getKeys(false))) {
                    if (name.equalsIgnoreCase(is.getString(k + ".name", ""))) {
                        is.set(k, null);
                        found = true;
                    }
                }
            }
            if (found) save();
        }
        return found;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLoginBanCheck(AsyncPlayerPreLoginEvent e) {
        long now = System.currentTimeMillis();
        String uKey = e.getUniqueId().toString();
        String name = e.getName();
        String ipKey = e.getAddress() != null
                ? e.getAddress().getHostAddress().replace(".", "_").replace(":", "_") : "";

        synchronized (this) {
            // Sprawdzenie bana IP
            if (!ipKey.isEmpty() && cfg.contains("bans.ips." + ipKey)) {
                long until = cfg.getLong("bans.ips." + ipKey + ".until", 0L);
                if (until == 0L || until > now) {
                    String reason = cfg.getString("bans.ips." + ipKey + ".reason", "BAN IP");
                    String by = cfg.getString("bans.ips." + ipKey + ".by", "Admin");
                    e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, Text.cc(formatBanScreen(until, reason, by, true)));
                    return;
                } else {
                    cfg.set("bans.ips." + ipKey, null);
                    save();
                }
            }

            // Sprawdzenie bana UUID lub po nicku (offline-safe!)
            ConfigurationSection ps = cfg.getConfigurationSection("bans.players");
            if (ps != null) {
                for (String k : new ArrayList<>(ps.getKeys(false))) {
                    boolean match = k.equals(uKey) || name.equalsIgnoreCase(ps.getString(k + ".name", ""));
                    if (!match) continue;
                    long until = ps.getLong(k + ".until", 0L);
                    if (until == 0L || until > now) {
                        String reason = ps.getString(k + ".reason", "BAN");
                        String by = ps.getString(k + ".by", "Admin");
                        e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, Text.cc(formatBanScreen(until, reason, by, false)));
                        return;
                    } else {
                        ps.set(k, null);
                        save();
                    }
                }
            }
        }
    }

    // ==================== MUTE I CZAT ====================

    public void mutePlayer(CommandSender by, Player target, long durationSec, String reason) {
        long until = durationSec <= 0L ? 0L : System.currentTimeMillis() + durationSec * 1000L;
        String cleanReason = (reason == null || reason.isBlank()) ? "Łamanie zasad czatu" : reason.trim();
        synchronized (this) {
            String k = "mutes." + target.getUniqueId();
            cfg.set(k + ".name", target.getName());
            cfg.set(k + ".until", until);
            cfg.set(k + ".reason", cleanReason);
            cfg.set(k + ".by", by.getName());
            save();
        }
        String dur = until <= 0L ? "NA ZAWSZE" : Text.formatDuration(durationSec);
        target.sendMessage(Text.cc("&8» &cZostałeś wyciszony na &e" + dur + " &7(" + cleanReason + ")"));
        by.sendMessage(Text.cc("&8» &aWyciszono &f" + target.getName() + " &8(" + dur + ")"));
    }

    public boolean unmutePlayer(UUID uuid) {
        synchronized (this) {
            if (!cfg.contains("mutes." + uuid)) return false;
            cfg.set("mutes." + uuid, null);
            save();
            return true;
        }
    }

    public boolean isMuted(UUID uuid) {
        synchronized (this) {
            if (!cfg.contains("mutes." + uuid)) return false;
            long until = cfg.getLong("mutes." + uuid + ".until", 0L);
            if (until > 0L && until <= System.currentTimeMillis()) {
                cfg.set("mutes." + uuid, null);
                save();
                return false;
            }
            return true;
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (isMuted(p.getUniqueId())) {
            e.setCancelled(true);
            long until = cfg.getLong("mutes." + p.getUniqueId() + ".until", 0L);
            String left = until <= 0L ? "NA ZAWSZE" : Text.formatDuration(Math.max(1L, (until - System.currentTimeMillis()) / 1000L));
            p.sendMessage(Text.cc("&8» &cJesteś wyciszony! &7Pozostało: &e" + left));
            return;
        }
        if (!chatEnabled && !plugin.isAdmin(p)) {
            e.setCancelled(true);
            p.sendMessage(Text.cc("&8» &cCzat jest aktualnie wyłączony."));
        }
    }

    // ==================== SPRAWDZANIE GRACZY (/sprawdz, /przyznajesie) ====================

    public boolean isChecked(UUID uuid) { return checkSessions.containsKey(uuid); }

    public void setCheckLocation(String which, Location loc) {
        synchronized (this) {
            cfg.set("check." + which, loc);
            save();
        }
    }

    public void startCheck(Player admin, Player target) {
        if (target.equals(admin)) {
            admin.sendMessage(Text.cc("&8» &cNie możesz sprawdzać samego siebie."));
            return;
        }
        if (isChecked(target.getUniqueId())) {
            openVerdictGui(admin, target);
            return;
        }
        Location retLoc = target.getLocation().clone();
        CheckSession session = new CheckSession(target, admin, retLoc);
        checkSessions.put(target.getUniqueId(), session);
        target.showBossBar(session.bar);
        admin.showBossBar(session.bar);

        Location pLoc = cfg.getLocation("check.playerLoc");
        Location aLoc = cfg.getLocation("check.adminLoc");
        if (pLoc != null && pLoc.getWorld() != null) target.teleport(pLoc);
        if (aLoc != null && aLoc.getWorld() != null) admin.teleport(aLoc);

        Bukkit.broadcast(Text.cc("&#FF4757&lSPRAWDZANIE &8» &f" + target.getName() + " &7jest sprawdzany przez &#FFD32A" + admin.getName()));
        target.sendMessage(Text.cc("&8» &#FF4757Jesteś sprawdzany! &7Nie wychodź z gry (ban 14d). Wpisz &#FFD32A/przyznajesie &7aby dostać krótszą karę (7d)."));
        openVerdictGui(admin, target);
    }

    public void finishCheckClean(Player admin, UUID targetUuid) {
        CheckSession s = checkSessions.remove(targetUuid);
        if (s == null) return;
        Player target = Bukkit.getPlayer(targetUuid);
        if (target != null && target.isOnline()) {
            target.hideBossBar(s.bar);
            if (s.returnLoc != null && s.returnLoc.getWorld() != null) target.teleport(s.returnLoc);
            target.sendMessage(Text.cc("&8» &aZostałeś uznany za CZYSTEGO!"));
        }
        if (admin != null) admin.hideBossBar(s.bar);
        Bukkit.broadcast(Text.cc("&#2ED573&lSPRAWDZANIE &8» &f" + s.playerName + " &7jest &aCZYSTY&7!"));
    }

    public void finishCheckBan(CommandSender admin, UUID targetUuid, long durationSec, String reason) {
        CheckSession s = checkSessions.remove(targetUuid);
        if (s == null) return;
        Player target = Bukkit.getPlayer(targetUuid);
        if (target != null) target.hideBossBar(s.bar);
        Player ad = Bukkit.getPlayer(s.adminUuid);
        if (ad != null) ad.hideBossBar(s.bar);
        banPlayer(admin, s.playerName, durationSec, reason, false);
    }

    public void handleConfess(Player p) {
        CheckSession s = checkSessions.get(p.getUniqueId());
        if (s == null) {
            p.sendMessage(Text.cc("&8» &7Nie jesteś aktualnie sprawdzany."));
            return;
        }
        Player admin = Bukkit.getPlayer(s.adminUuid);
        finishCheckBan(admin != null ? admin : Bukkit.getConsoleSender(), p.getUniqueId(), 7L * 86400L, "PRZYZNANIE SIĘ DO CHEATÓW");
    }

    // ==================== VANISH / GOD / FREEZE / UTILITY ====================

    public boolean toggleVanish(Player p) {
        UUID u = p.getUniqueId();
        boolean nowOn;
        if (vanished.contains(u)) {
            vanished.remove(u);
            for (Player other : Bukkit.getOnlinePlayers()) other.showPlayer(plugin, p);
            nowOn = false;
        } else {
            vanished.add(u);
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!plugin.isAdmin(other)) other.hidePlayer(plugin, p);
            }
            nowOn = true;
        }
        save();
        p.sendMessage(Text.cc("&8» &fVanish: " + (nowOn ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
        return nowOn;
    }

    public boolean toggleGod(Player p) {
        UUID u = p.getUniqueId();
        boolean nowOn = godMode.contains(u) ? !godMode.remove(u) : godMode.add(u);
        save();
        p.sendMessage(Text.cc("&8» &fGod Mode: " + (nowOn ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
        return nowOn;
    }

    public boolean toggleFreeze(Player target, CommandSender by) {
        UUID u = target.getUniqueId();
        boolean nowOn = frozen.contains(u) ? !frozen.remove(u) : frozen.add(u);
        save();
        target.sendMessage(Text.cc(nowOn ? "&8» &#70A1FFZostałeś zamrożony przez administrację!" : "&8» &aZostałeś odmrożony!"));
        by.sendMessage(Text.cc("&8» &fFreeze (" + target.getName() + "): " + (nowOn ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
        return nowOn;
    }

    public void healPlayer(Player p) {
        AttributeInstance attr = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(attr != null ? attr.getValue() : 20.0);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
    }

    // ==================== EVENTY ADMINISTRACJI ====================

    @EventHandler
    public void onJoinVanish(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!plugin.isAdmin(p)) {
            for (UUID v : vanished) {
                Player admin = Bukkit.getPlayer(v);
                if (admin != null && admin.isOnline()) p.hidePlayer(plugin, admin);
            }
        }
        if (vanished.contains(p.getUniqueId())) {
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!plugin.isAdmin(other)) other.hidePlayer(plugin, p);
            }
        }
    }

    @EventHandler
    public void onQuitCheck(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        CheckSession s = checkSessions.get(p.getUniqueId());
        if (s != null) {
            Player admin = Bukkit.getPlayer(s.adminUuid);
            finishCheckBan(admin != null ? admin : Bukkit.getConsoleSender(), p.getUniqueId(), 14L * 86400L, "LOGOUT PODCZAS SPRAWDZANIA");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMoveFreezeOrCheck(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!frozen.contains(p.getUniqueId()) && !checkSessions.containsKey(p.getUniqueId())) return;
        if (e.getFrom().getX() != e.getTo().getX() || e.getFrom().getY() != e.getTo().getY() || e.getFrom().getZ() != e.getTo().getZ()) {
            Location stay = e.getFrom().clone();
            stay.setYaw(e.getTo().getYaw());
            stay.setPitch(e.getTo().getPitch());
            e.setTo(stay);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageAdmin(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            if (godMode.contains(p.getUniqueId()) || frozen.contains(p.getUniqueId()) || checkSessions.containsKey(p.getUniqueId())) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttackWhileChecked(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && (frozen.contains(p.getUniqueId()) || checkSessions.containsKey(p.getUniqueId()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakWhileChecked(BlockBreakEvent e) {
        if (frozen.contains(e.getPlayer().getUniqueId()) || checkSessions.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceWhileChecked(BlockPlaceEvent e) {
        if (frozen.contains(e.getPlayer().getUniqueId()) || checkSessions.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDropWhileChecked(PlayerDropItemEvent e) {
        if (frozen.contains(e.getPlayer().getUniqueId()) || checkSessions.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCmdWhileChecked(PlayerCommandPreprocessEvent e) {
        if (!checkSessions.containsKey(e.getPlayer().getUniqueId())) return;
        String base = e.getMessage().trim().toLowerCase(Locale.ROOT);
        if (base.startsWith("/przyznajesie") || base.startsWith("/msg") || base.startsWith("/r")) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(Text.cc("&8» &cPodczas sprawdzania możesz użyć tylko &e/przyznajesie&c!"));
    }

    // ==================== GUI ADMINISTRACJI ====================

    public void openMainAdminGui(Player p) {
        if (!plugin.isAdmin(p)) return;
        AdminHolder holder = new AdminHolder(AdminMenu.MAIN, null);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FFD32A&l👑 ADMINISTRACJA &8▸ &fPanel Główny"));
        holder.setInventory(inv);
        fillBorder(inv, 54);

        // Rząd 2: Tryby gry & Statusy admina
        inv.setItem(10, item(Material.GRASS_BLOCK, "&a&lSurvival", "&7Zmień tryb na Survival"));
        inv.setItem(11, item(Material.DIAMOND_BLOCK, "&b&lCreative", "&7Zmień tryb na Creative"));
        inv.setItem(12, item(Material.ENDER_EYE, "&5&lSpectator", "&7Zmień tryb na Spectator"));
        inv.setItem(13, item(Material.GLASS_BOTTLE, "&f&lVanish: " + (vanished.contains(p.getUniqueId()) ? "&aON" : "&cOFF"), "&7Niewidzialność dla graczy"));
        inv.setItem(14, item(Material.FEATHER, "&f&lLatanie: " + (p.getAllowFlight() ? "&aON" : "&cOFF"), "&7Włącz/wyłącz Fly"));
        inv.setItem(15, item(Material.GOLDEN_APPLE, "&#FFD32A&lGod Mode: " + (godMode.contains(p.getUniqueId()) ? "&aON" : "&cOFF"), "&7Nieśmiertelność"));
        inv.setItem(16, item(Material.APPLE, "&c&lUlecz i Nakarm", "&7Pełne HP + Głód"));

        // Rząd 3: Świat i Narzędzia
        inv.setItem(19, item(Material.CLOCK, "&e&lDzień", "&7Ustawia czas na 1000"));
        inv.setItem(20, item(Material.COAL, "&8&lNoc", "&7Ustawia czas na 14000"));
        inv.setItem(21, item(Material.WATER_BUCKET, "&b&lCzysta Pogoda", "&7Wyłącza deszcz i burzę"));
        inv.setItem(22, item(Material.HOPPER, "&c&lWyczyść Ziemię", "&7Usuwa leżące itemy ze świata"));
        inv.setItem(23, item(Material.PAPER, "&f&lCzat: " + (chatEnabled ? "&aWŁĄCZONY" : "&cWYŁĄCZONY"), "&e▸ LPM: &fPrzełącz ON/OFF", "&b▸ PPM: &fWyczyść czat"));
        inv.setItem(24, item(Material.SUGAR, "&f&lSzybkość II", "&7Przełącz efekt Speed II"));
        inv.setItem(25, item(Material.GOLDEN_CARROT, "&e&lNoktowizja", "&7Przełącz widzenie w ciemności"));

        // Rząd 4: Główne Systemy Serwera
        inv.setItem(29, item(Material.PLAYER_HEAD, "&#FFD32A&l👥 Gracze Online &8(" + Bukkit.getOnlinePlayers().size() + ")",
                "&7Ban, Mute, Freeze, Sprawdzanie,", "&7Reset Loginu, Reset Mocy, EQ"));
        inv.setItem(30, item(Material.REDSTONE_BLOCK, "&4&l⛔ Panel Banów &8(/bany)",
                "&7Lista zbanowanych graczy", "&7i odbanowanie 1 kliknięciem"));
        inv.setItem(31, item(Material.OBSERVER, "&#FF4757&l⚠ Smart AntiCheat &8(/ac)",
                "&7Alerty Nuker/X-Ray/Reach/Fly", "&7(Nigdy nie banuje sam!)"));
        inv.setItem(32, item(Material.NETHER_STAR, "&#7DF9FF&l✦ Panel OP Mocy &8(/smpadmin)",
                "&7Brak CD, Sąd Ostateczny, Reset do Startu,", "&7Blokada Elytra+Mace, Losowanie"));
        inv.setItem(33, item(Material.TRIPWIRE_HOOK, "&#2ED573&l🔑 Login Security: " + (plugin.getAuth().isEnabled() ? "&aON" : "&cOFF"),
                "&7Włącz/wyłącz wymaganie /login i /register", "&7Reset loginu gracza: w Gracze Online"));
        inv.setItem(34, item(Material.WRITABLE_BOOK, "&#FF6348&l📩 Zgłoszenia &8(/zgloszenia)",
                "&7Otwarte zgłoszenia graczy z /zglos", "&7Kliknij, aby otworzyć listę"));

        inv.setItem(49, item(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij"));
        p.openInventory(inv);
    }

    public void openPlayersGui(Player p) {
        if (!plugin.isAdmin(p)) return;
        AdminHolder holder = new AdminHolder(AdminMenu.PLAYERS, null);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FFD32A&l👥 ADMINISTRACJA &8▸ &fWybierz Gracza"));
        holder.setInventory(inv);
        fillBorder(inv, 54);

        int idx = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (idx >= 28) break;
            int slot = (1 + idx / 7) * 9 + (1 + idx % 7);
            int acAlerts = plugin.getAntiCheat().getAlertCount(target.getUniqueId());
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(target);
                sm.displayName(Text.cc("&e&l" + target.getName() + (acAlerts > 0 ? " &c(" + acAlerts + " AC)" : "")));
                sm.lore(List.of(
                        Text.cc("&7Ping: &f" + target.getPing() + "ms &8| &7Auth: " + (plugin.getAuth().isAuthenticated(target) ? "&aOK" : "&eCzeka")),
                        Text.cc("&7Alerty AC: " + (acAlerts > 0 ? "&c" + acAlerts : "&a0")),
                        Text.cc(""),
                        Text.cc("&e▸ Kliknij, aby zarządzać graczem")
                ));
                head.setItemMeta(sm);
            }
            inv.setItem(slot, head);
            holder.getPlayerSlots().put(slot, target.getUniqueId());
            idx++;
        }

        inv.setItem(49, item(Material.ARROW, "&e&l◀ Powrót"));
        p.openInventory(inv);
    }

    public void openTargetGui(Player p, Player target) {
        if (!plugin.isAdmin(p)) return;
        AdminHolder holder = new AdminHolder(AdminMenu.TARGET, target.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FFD32A&l⚙ GRACZ &8▸ &f" + target.getName()));
        holder.setInventory(inv);
        fillBorder(inv, 54);

        // Rząd 2: Narzędzia & Inspekcja
        inv.setItem(10, item(Material.ENDER_PEARL, "&d&lTP do Gracza"));
        inv.setItem(11, item(Material.ENDER_EYE, "&d&lTP do Siebie"));
        inv.setItem(12, item(Material.CHEST, "&6&lPodgląd EQ"));
        inv.setItem(13, item(Material.ENDER_CHEST, "&5&lPodgląd Enderchesta"));
        inv.setItem(14, item(Material.APPLE, "&c&lUlecz i Nakarm"));
        inv.setItem(15, item(Material.BLUE_ICE, "&b&lZamróź: " + (frozen.contains(target.getUniqueId()) ? "&aON" : "&cOFF")));
        inv.setItem(16, item(Material.PAPER, "&e&lMute 30m / Odcisz",
                "&7Status: " + (isMuted(target.getUniqueId()) ? "&cWyciszony" : "&aMoże pisać")));

        // Rząd 3: Kary i Sprawdzanie
        inv.setItem(19, item(Material.SPYGLASS, "&#FF4757&l🔍 Sprawdź (SS)", "&7Wzywa na sprawdzanie z BossBarem"));
        inv.setItem(20, item(Material.OAK_DOOR, "&e&lWyrzuć (Kick)"));
        inv.setItem(21, item(Material.ORANGE_CONCRETE, "&6&lBan 1 Dzień"));
        inv.setItem(22, item(Material.RED_CONCRETE, "&c&lBan 7 Dni"));
        inv.setItem(23, item(Material.BEDROCK, "&4&lBan Permanentny"));
        inv.setItem(24, item(Material.LAVA_BUCKET, "&c&lWyczyść Ekwipunek"));
        inv.setItem(25, item(Material.OBSERVER, "&#FF4757&l⚠ Raport AntiCheat",
                "&7Alerty: &e" + plugin.getAntiCheat().getAlertCount(target.getUniqueId())));

        // Rząd 4: Login Security & Moce SMP
        inv.setItem(29, item(Material.TRIPWIRE_HOOK, "&#2ED573&l🔑 Resetuj Login (Hasło)",
                "&7Usuwa hasło gracza i każe mu", "&7zarejestrować się na nowo!"));
        inv.setItem(31, item(Material.NETHER_STAR, "&#7DF9FF&l↻ Reset do Punktu Startu",
                "&7Czyści moce, cooldowny i bindy gracza", "&7do stanu początkowego!"));
        inv.setItem(33, item(Material.AMETHYST_SHARD, "&#FF9FF3&l🎲 Wylosuj 2 Moce",
                "&7Losuje nowe 2 supermoce dla gracza"));

        inv.setItem(49, item(Material.ARROW, "&e&l◀ Powrót do Graczy"));
        p.openInventory(inv);
    }

    public void openBansGui(Player p) {
        if (!plugin.isAdmin(p)) return;
        AdminHolder holder = new AdminHolder(AdminMenu.BANS, null);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&4&l⛔ PANEL BANÓW &8▸ &fKliknij = Unban"));
        holder.setInventory(inv);
        fillBorder(inv, 54);

        ConfigurationSection ps = cfg.getConfigurationSection("bans.players");
        if (ps != null) {
            long now = System.currentTimeMillis();
            int idx = 0;
            for (String uKey : ps.getKeys(false)) {
                if (idx >= 28) break;
                long until = ps.getLong(uKey + ".until", 0L);
                if (until > 0L && until <= now) continue;
                String nm = ps.getString(uKey + ".name", "Gracz");
                String rsn = ps.getString(uKey + ".reason", "BRAK");
                String by = ps.getString(uKey + ".by", "Admin");
                String tm = until <= 0L ? "&4NA ZAWSZE" : "&e" + Text.formatDuration((until - now) / 1000L);

                int slot = (1 + idx / 7) * 9 + (1 + idx % 7);
                inv.setItem(slot, item(Material.REDSTONE_BLOCK, "&c&l" + nm,
                        "&7Powód: &f" + rsn,
                        "&7Pozostało: " + tm,
                        "&7Nadał: &f" + by,
                        "",
                        "&a▸ Kliknij, aby odbanować"));
                holder.getBanSlots().put(slot, nm);
                idx++;
            }
        }

        inv.setItem(49, item(Material.ARROW, "&e&l◀ Powrót"));
        p.openInventory(inv);
    }

    public void openVerdictGui(Player admin, Player target) {
        AdminHolder holder = new AdminHolder(AdminMenu.CHECK_VERDICT, target.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 27, Text.cc("&#FF4757&lWERDYKT &8▸ &f" + target.getName()));
        holder.setInventory(inv);
        fillBorder(inv, 27);

        inv.setItem(10, item(Material.LIME_CONCRETE, "&a&lCZYSTY (Uwolnij)", "&7Zwraca gracza na poprzednie miejsce"));
        inv.setItem(12, item(Material.YELLOW_CONCRETE, "&e&lPRZYZNANIE SIĘ (7d)", "&7Ban na 7 dni"));
        inv.setItem(14, item(Material.RED_CONCRETE, "&c&lCHEATY (14d)", "&7Ban na 14 dni"));
        inv.setItem(16, item(Material.OBSIDIAN, "&4&lBRAK WSPÓŁPRACY (30d)", "&7Ban na 30 dni"));
        inv.setItem(22, item(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij"));

        admin.openInventory(inv);
    }

    @EventHandler
    public void onAdminGuiClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getInventory().getHolder() instanceof AdminHolder holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        if (!plugin.isAdmin(p)) { p.closeInventory(); return; }

        int s = e.getSlot();
        switch (holder.getType()) {
            case MAIN -> {
                switch (s) {
                    case 10 -> { p.setGameMode(GameMode.SURVIVAL); p.sendMessage(Text.cc("&8» &aTryb: Survival")); }
                    case 11 -> { p.setGameMode(GameMode.CREATIVE); p.sendMessage(Text.cc("&8» &bTryb: Creative")); }
                    case 12 -> { p.setGameMode(GameMode.SPECTATOR); p.sendMessage(Text.cc("&8» &5Tryb: Spectator")); }
                    case 13 -> { toggleVanish(p); openMainAdminGui(p); }
                    case 14 -> {
                        boolean f = !p.getAllowFlight();
                        p.setAllowFlight(f);
                        p.setFlying(f);
                        p.sendMessage(Text.cc("&8» &fLatanie: " + (f ? "&aON" : "&cOFF")));
                        openMainAdminGui(p);
                    }
                    case 15 -> { toggleGod(p); openMainAdminGui(p); }
                    case 16 -> { healPlayer(p); p.sendMessage(Text.cc("&8» &aUleczono i nakarmiono!")); }
                    case 19 -> { p.getWorld().setTime(1000L); p.sendMessage(Text.cc("&8» &eUstawiono dzień.")); }
                    case 20 -> { p.getWorld().setTime(14000L); p.sendMessage(Text.cc("&8» &7Ustawiono noc.")); }
                    case 21 -> { p.getWorld().setStorm(false); p.getWorld().setThundering(false); p.sendMessage(Text.cc("&8» &bWyczyszczono pogodę.")); }
                    case 22 -> {
                        int removed = 0;
                        for (Entity ent : p.getWorld().getEntities()) {
                            if (ent instanceof Item) { ent.remove(); removed++; }
                        }
                        p.sendMessage(Text.cc("&8» &aUsunięto &f" + removed + " &aprzedmiotów z ziemi."));
                    }
                    case 23 -> {
                        if (e.isRightClick()) {
                            clearChat(p.getName());
                        } else {
                            setChatEnabled(!chatEnabled, p.getName());
                            openMainAdminGui(p);
                        }
                    }
                    case 24 -> {
                        if (p.hasPotionEffect(PotionEffectType.SPEED)) p.removePotionEffect(PotionEffectType.SPEED);
                        else p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 600, 1));
                    }
                    case 25 -> {
                        if (p.hasPotionEffect(PotionEffectType.NIGHT_VISION)) p.removePotionEffect(PotionEffectType.NIGHT_VISION);
                        else p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 600, 0));
                    }
                    case 29 -> openPlayersGui(p);
                    case 30 -> openBansGui(p);
                    case 31 -> plugin.getAntiCheat().openAcGui(p);
                    case 32 -> plugin.getGui().openOpPanel(p);
                    case 33 -> {
                        boolean next = !plugin.getAuth().isEnabled();
                        plugin.getConfig().set("auth.enabled", next);
                        plugin.saveConfig();
                        p.sendMessage(Text.cc("&8» &fLogin Security: " + (next ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
                        openMainAdminGui(p);
                    }
                    case 34 -> openReportsGui(p);
                    case 49 -> p.closeInventory();
                }
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
            }
            case PLAYERS -> {
                if (s == 49) { openMainAdminGui(p); return; }
                UUID tid = holder.getPlayerSlots().get(s);
                if (tid == null) return;
                Player t = Bukkit.getPlayer(tid);
                if (t == null) { openPlayersGui(p); return; }
                openTargetGui(p, t);
            }
            case TARGET -> {
                if (s == 49) { openPlayersGui(p); return; }
                Player t = Bukkit.getPlayer(holder.getTargetUuid());
                if (t == null) { openPlayersGui(p); return; }
                switch (s) {
                    case 10 -> { p.closeInventory(); p.teleport(t.getLocation()); p.sendMessage(Text.cc("&8» &aTP do &f" + t.getName())); }
                    case 11 -> { t.teleport(p.getLocation()); p.sendMessage(Text.cc("&8» &aPrzywołano &f" + t.getName())); }
                    case 12 -> p.openInventory(t.getInventory());
                    case 13 -> p.openInventory(t.getEnderChest());
                    case 14 -> { healPlayer(t); p.sendMessage(Text.cc("&8» &aUleczono &f" + t.getName())); }
                    case 15 -> { toggleFreeze(t, p); openTargetGui(p, t); }
                    case 16 -> {
                        if (isMuted(t.getUniqueId())) { unmutePlayer(t.getUniqueId()); p.sendMessage(Text.cc("&8» &aOdciszono &f" + t.getName())); }
                        else mutePlayer(p, t, 1800L, "Wyciszenie przez admina");
                        openTargetGui(p, t);
                    }
                    case 19 -> startCheck(p, t);
                    case 20 -> { p.closeInventory(); t.kick(Text.cc("&cZostałeś wyrzucony przez &f" + p.getName())); }
                    case 21 -> { p.closeInventory(); banPlayer(p, t.getName(), 86400L, "BAN 1D", false); }
                    case 22 -> { p.closeInventory(); banPlayer(p, t.getName(), 7L * 86400L, "CHEATY / REGULAMIN", false); }
                    case 23 -> { p.closeInventory(); banPlayer(p, t.getName(), 0L, "BAN PERMANENTNY", false); }
                    case 24 -> { t.getInventory().clear(); p.sendMessage(Text.cc("&8» &cWyczyszczono EQ gracza &f" + t.getName())); }
                    case 25 -> { p.closeInventory(); plugin.getAntiCheat().sendPlayerReport(p, t); }
                    case 29 -> { plugin.getAuth().resetPlayerAuth(t.getName(), p); openTargetGui(p, t); }
                    case 31 -> {
                        plugin.getData().resetPlayerToStart(t.getUniqueId());
                        plugin.getHotbar().syncHotbar(t);
                        p.sendMessage(Text.cc("&8» &aZresetowano &f" + t.getName() + " &ado punktu startu!"));
                        t.sendMessage(Text.cc("&8» &eOP zresetował Twoje moce do punktu startu!"));
                        plugin.getGui().openDedicatedPickerGui(t, 1, true);
                        openTargetGui(p, t);
                    }
                    case 33 -> { plugin.getGui().assignRandomPowers(t); p.sendMessage(Text.cc("&8» &dWylosowano moce dla &f" + t.getName())); }
                }
            }
            case BANS -> {
                if (s == 49) { openMainAdminGui(p); return; }
                String name = holder.getBanSlots().get(s);
                if (name == null) return;
                if (unban(name)) {
                    p.sendMessage(Text.cc("&8» &aOdbanowano gracza &f" + name + "&a!"));
                }
                openBansGui(p);
            }
            case CHECK_VERDICT -> {
                if (s == 22) { p.closeInventory(); return; }
                UUID tid = holder.getTargetUuid();
                if (s == 10) { p.closeInventory(); finishCheckClean(p, tid); }
                else if (s == 12) { p.closeInventory(); finishCheckBan(p, tid, 7L * 86400L, "PRZYZNANIE SIĘ DO CHEATÓW"); }
                else if (s == 14) { p.closeInventory(); finishCheckBan(p, tid, 14L * 86400L, "CHEATY"); }
                else if (s == 16) { p.closeInventory(); finishCheckBan(p, tid, 30L * 86400L, "BRAK WSPÓŁPRACY"); }
            }
            case REPORTS -> {
                if (s == 45) { openMainAdminGui(p); return; }
                if (s == 49) { p.closeInventory(); return; }
                Integer repId = holder.getReportSlots().get(s);
                if (repId == null) return;
                String targetName = cfg.getString("reports.open." + repId + ".target", "");
                if (e.isShiftClick() && e.isRightClick()) {
                    synchronized (this) {
                        cfg.set("reports.open." + repId, null);
                        save();
                    }
                    p.sendMessage(Text.cc("&8» &aZamknięto zgłoszenie #" + repId + "."));
                    openReportsGui(p);
                } else if (e.isRightClick()) {
                    Player target = Bukkit.getPlayerExact(targetName);
                    if (target == null) { p.sendMessage(Text.cc("&8» &cGracz &f" + targetName + " &cnie jest online!")); return; }
                    p.closeInventory();
                    startCheck(p, target);
                } else {
                    Player target = Bukkit.getPlayerExact(targetName);
                    if (target == null) { p.sendMessage(Text.cc("&8» &cGracz &f" + targetName + " &cnie jest online!")); return; }
                    p.closeInventory();
                    p.teleport(target.getLocation());
                    p.sendMessage(Text.cc("&8» &aPrzeteleportowano do &f" + target.getName() + "&a!"));
                }
            }
        }
    }

    // ==================== SYSTEM ZGLOSZEN (/zglos i /zgloszenia) ====================

    public void handleReport(Player reporter, String targetName, String reason) {
        long now = System.currentTimeMillis();
        long rem = (reportCd.getOrDefault(reporter.getUniqueId(), 0L) - now + 999L) / 1000L;
        if (rem > 0 && !plugin.isAdmin(reporter)) {
            reporter.sendMessage(Text.cc("&8» &cOdczekaj &e" + rem + "s &cprzed kolejnym zgłoszeniem!"));
            return;
        }
        reportCd.put(reporter.getUniqueId(), now + 60_000L);

        int id;
        String dateStr = reportDateFmt.format(new java.util.Date(now));
        synchronized (this) {
            id = cfg.getInt("reports.next_id", 1);
            cfg.set("reports.next_id", id + 1);
            cfg.set("reports.open." + id + ".reporter", reporter.getName());
            cfg.set("reports.open." + id + ".target", targetName);
            cfg.set("reports.open." + id + ".reason", reason);
            cfg.set("reports.open." + id + ".date", dateStr);
            save();
        }

        Component tpBtn = Text.cc(" &8[&#7DF9FFTP&8]")
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/tp " + targetName));
        Component ssBtn = Text.cc(" &8[&#FF4757Sprawdź&8]")
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/sprawdz " + targetName));
        Component guiBtn = Text.cc(" &8[&#FFD32AZgłoszenia&8]")
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/zgloszenia"));

        Component alert = Text.cc("&8[&c&lZGŁOSZENIE #" + id + "&8] &f" + reporter.getName()
                + " &7zgłosił &c" + targetName + " &8(&e" + reason + "&8)")
                .append(tpBtn).append(ssBtn).append(guiBtn);

        for (Player op : Bukkit.getOnlinePlayers()) {
            if (plugin.isAdmin(op)) {
                op.sendMessage(alert);
                op.playSound(op.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 1.5f);
            }
        }
        reporter.playSound(reporter.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
        reporter.sendMessage(Text.cc("&8» &aZgłoszenie gracza &c" + targetName + " &azostało wysłane do administracji!"));
    }

    public void openReportsGui(Player p) {
        if (!plugin.isAdmin(p)) return;
        AdminHolder holder = new AdminHolder(AdminMenu.REPORTS, null);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FFD32A&l📩 ZGŁOSZENIA &8▸ &f/zgloszenia"));
        holder.setInventory(inv);
        fillBorder(inv, 54);

        ConfigurationSection sec = cfg.getConfigurationSection("reports.open");
        int idx = 0;
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                if (idx >= 28) break;
                int id;
                try { id = Integer.parseInt(key); } catch (NumberFormatException ex) { continue; }
                String target = sec.getString(key + ".target", "Gracz");
                String reporter = sec.getString(key + ".reporter", "?");
                String reason = sec.getString(key + ".reason", "Brak");
                String date = sec.getString(key + ".date", "?");
                boolean online = Bukkit.getPlayerExact(target) != null;

                int slot = (1 + idx / 7) * 9 + (1 + idx % 7);
                inv.setItem(slot, item(online ? Material.PLAYER_HEAD : Material.SKELETON_SKULL,
                        "&c&l#" + id + " &f" + target + (online ? " &a[ONLINE]" : " &7[OFFLINE]"),
                        "&8» &7Zgłosił: &f" + reporter,
                        "&8» &7Powód: &#FFD32A" + reason,
                        "&8» &7Data: &7" + date,
                        "",
                        "&a▸ LPM: &fTeleportuj do gracza",
                        "&e▸ PPM: &fRozpocznij Sprawdzanie",
                        "&c▸ SHIFT+PPM: &fZamknij zgłoszenie"));
                holder.getReportSlots().put(slot, id);
                idx++;
            }
        }
        if (idx == 0) {
            inv.setItem(22, item(Material.LIME_DYE, "&a&lBrak otwartych zgłoszeń!"));
        }
        inv.setItem(45, item(Material.ARROW, "&e&l◀ Panel Admina"));
        inv.setItem(49, item(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij"));
        p.openInventory(inv);
    }

    public void setChatEnabled(boolean enabled, String byName) {
        this.chatEnabled = enabled;
        save();
        Bukkit.broadcast(Text.cc("&8» &fCzat został " + (enabled ? "&aWŁĄCZONY" : "&cWYŁĄCZONY") + " &7przez &f" + byName));
    }

    public void clearChat(String byName) {
        Component blank = Component.text(" ");
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (!plugin.isAdmin(pl)) {
                for (int i = 0; i < 60; i++) pl.sendMessage(blank);
            }
        }
        Bukkit.broadcast(Text.cc("&8» &7Czat został wyczyszczony przez &f" + byName + "&7."));
    }

    public void sendStaffChat(CommandSender sender, String message) {
        Component msg = Text.cc("&#FFD32A&l[STAFF] &f" + sender.getName() + "&8: &e" + message);
        for (Player op : Bukkit.getOnlinePlayers()) {
            if (plugin.isAdmin(op)) op.sendMessage(msg);
        }
        Bukkit.getConsoleSender().sendMessage(msg);
    }

    // ==================== POMOCNICZE GUI ====================

    private void fillBorder(Inventory inv, int size) {
        ItemStack bg = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        ItemStack border = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < size; i++) {
            int r = i / 9, c = i % 9;
            inv.setItem(i, (r == 0 || r == (size / 9) - 1 || c == 0 || c == 8) ? border : bg);
        }
    }

    private ItemStack item(Material mat, String name, String... lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Text.cc(name));
            if (lore.length > 0) {
                List<Component> lines = new ArrayList<>();
                for (String s : lore) lines.add(Text.cc(s));
                meta.lore(lines);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
