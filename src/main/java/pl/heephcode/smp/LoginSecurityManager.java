package pl.heephcode.smp;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.File;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class LoginSecurityManager implements Listener {

    private static final int PBKDF2_ITERATIONS = 65536;
    private static final int KEY_LENGTH_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("dd.MM.yyyy HH:mm");

    private final HeephCodeSmpPlugin plugin;
    private final File file;
    private FileConfiguration authCfg;

    private final Set<UUID> authenticated = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> joinTimestamps = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> prevAllowFlight = new ConcurrentHashMap<>();
    private final Map<String, UUID> activeLowerNames = new ConcurrentHashMap<>();
    private final Map<String, Integer> failedAttempts = new ConcurrentHashMap<>();
    private final Map<String, Long> lockouts = new ConcurrentHashMap<>();

    public LoginSecurityManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "auth.yml");
        reload();

        // Co 2 sekundy przypomnienie o logowaniu + timeout
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickUnauthenticated, 40L, 40L);
    }

    public synchronized void reload() {
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        if (!file.exists()) {
            try {
                file.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Nie udalo sie utworzyc auth.yml: " + e.getMessage());
            }
        }
        authCfg = YamlConfiguration.loadConfiguration(file);
    }

    public synchronized void save() {
        try {
            authCfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Nie udalo sie zapisac auth.yml: " + e.getMessage());
        }
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("auth.enabled", true);
    }

    public boolean isAuthenticated(Player p) {
        if (!isEnabled()) return true;
        return authenticated.contains(p.getUniqueId());
    }

    public boolean isRegistered(String name) {
        if (name == null || name.isBlank()) return false;
        return authCfg.contains("accounts." + key(name) + ".hash");
    }

    private String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private String getIp(Player p) {
        return (p.getAddress() != null && p.getAddress().getAddress() != null)
                ? p.getAddress().getAddress().getHostAddress()
                : "unknown";
    }

    /** Bezpiecznie stawia gracza na ziemi przed logowaniem i tymczasowo chroni przed kickiem za "Flying is not enabled"! */
    private void prepareSafeLoginPosition(Player p) {
        prevAllowFlight.putIfAbsent(p.getUniqueId(), p.getAllowFlight());
        p.setAllowFlight(true);
        p.setFallDistance(0f);

        Location loc = p.getLocation().clone();
        if (loc.getWorld() == null) return;

        // Jeśli gracz jest w powietrzu (np. wylogował się podczas skoku/Elytry), sprowadź go bezpiecznie na pierwszy solidny blok pod nim!
        if (!loc.clone().subtract(0, 0.3, 0).getBlock().getType().isSolid()) {
            int minY = loc.getWorld().getMinHeight();
            int startY = loc.getBlockY();
            Location ground = null;
            for (int y = startY; y >= minY; y--) {
                var below = loc.getWorld().getBlockAt(loc.getBlockX(), y, loc.getBlockZ());
                var feet = loc.getWorld().getBlockAt(loc.getBlockX(), y + 1, loc.getBlockZ());
                var head = loc.getWorld().getBlockAt(loc.getBlockX(), y + 2, loc.getBlockZ());
                if (below.getType().isSolid() && !feet.getType().isSolid() && !head.getType().isSolid()) {
                    ground = new Location(loc.getWorld(), loc.getX(), y + 1.0, loc.getZ(), loc.getYaw(), loc.getPitch());
                    break;
                }
            }
            if (ground == null) {
                int topY = loc.getWorld().getHighestBlockYAt(loc.getBlockX(), loc.getBlockZ());
                ground = new Location(loc.getWorld(), loc.getX(), topY + 1.0, loc.getZ(), loc.getYaw(), loc.getPitch());
            }
            p.teleport(ground);
            p.setFallDistance(0f);
        }
    }

    private void restoreFlightAfterLogin(Player p) {
        Boolean prev = prevAllowFlight.remove(p.getUniqueId());
        if (prev != null && p.getGameMode() != org.bukkit.GameMode.CREATIVE && p.getGameMode() != org.bukkit.GameMode.SPECTATOR) {
            p.setAllowFlight(prev);
            if (!prev) p.setFlying(false);
        }
        p.setFallDistance(0f);
        plugin.getData().setFallImmunity(p.getUniqueId(), System.currentTimeMillis() + 2500L);
    }

    private void tickUnauthenticated() {
        if (!isEnabled()) return;
        long now = System.currentTimeMillis();
        long timeoutMs = plugin.getConfig().getLong("auth.login-timeout-seconds", 60L) * 1000L;

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (authenticated.contains(p.getUniqueId())) continue;
            long joined = joinTimestamps.getOrDefault(p.getUniqueId(), now);
            long elapsed = now - joined;
            if (elapsed >= timeoutMs) {
                p.kick(Text.cc("&c&lPrzekroczono czas logowania!\n&7Zaloguj się ponownie w ciągu " + (timeoutMs / 1000L) + "s."));
                continue;
            }
            long leftSec = Math.max(1L, (timeoutMs - elapsed) / 1000L);
            if (isRegistered(p.getName())) {
                Text.title(p, "&#FFD32A&lZALOGUJ SIĘ", "&f/login <hasło> &8• &7Pozostało: &e" + leftSec + "s", 0, 2600, 300);
            } else {
                Text.title(p, "&#2ED573&lZAREJESTRUJ SIĘ", "&f/register <hasło> <powtórz> &8• &7Pozostało: &e" + leftSec + "s", 0, 2600, 300);
            }
        }
    }

    // ==================== OCHRONA PRZED WEJSCIEM NA CUDZE KONTO ====================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (!isEnabled()) return;
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;

        String name = e.getName();
        String lower = key(name);
        String ip = e.getAddress() != null ? e.getAddress().getHostAddress() : "unknown";

        if (activeLowerNames.containsKey(lower)) {
            e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    Text.cc("&c&lKONTO JEST JUŻ ONLINE!\n\n&7Gracz &f" + name + " &7jest aktualnie zalogowany na serwerze.\n&7Nikt nie może wejść na aktywną sesję."));
            return;
        }

        Long lockedUntil = lockouts.get(lower + "|" + ip);
        if (lockedUntil != null && System.currentTimeMillis() < lockedUntil) {
            long rem = Math.max(1L, (lockedUntil - System.currentTimeMillis()) / 1000L);
            e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    Text.cc("&c&lZBYT WIELE BŁĘDNYCH HASEŁ!\n\n&7Spróbuj ponownie za: &e" + Text.formatDuration(rem)));
            return;
        }

        synchronized (this) {
            String exact = authCfg.getString("accounts." + lower + ".exact_name");
            if (exact != null && !exact.equals(name)) {
                e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                        Text.cc("&c&lNIEPRAWIDŁOWA WIELKOŚĆ LITER NICKU!\n\n&7To konto jest zarejestrowane jako: &#FFD32A" + exact + "\n&7Wejdź dokładnie pod tym nickiem."));
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        activeLowerNames.put(key(p.getName()), p.getUniqueId());
        if (!isEnabled()) {
            authenticated.add(p.getUniqueId());
            return;
        }

        authenticated.remove(p.getUniqueId());
        joinTimestamps.put(p.getUniqueId(), System.currentTimeMillis());
        prepareSafeLoginPosition(p);
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 120, 0, false, false));

        if (isRegistered(p.getName())) {
            p.sendMessage(Text.cc("&8» &#FFD32A&lLOGIN &8| &fWpisz &e/login <hasło> &7aby się zalogować."));
            Text.title(p, "&#FFD32A&lZALOGUJ SIĘ", "&f/login <hasło>", 200, 3000, 400);
        } else {
            p.sendMessage(Text.cc("&8» &#2ED573&lREJESTRACJA &8| &fWpisz &a/register <hasło> <powtórz> &7aby zabezpieczyć konto."));
            Text.title(p, "&#2ED573&lZAREJESTRUJ SIĘ", "&f/register <hasło> <powtórz>", 200, 3000, 400);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        restoreFlightAfterLogin(p);
        authenticated.remove(p.getUniqueId());
        joinTimestamps.remove(p.getUniqueId());
        activeLowerNames.remove(key(p.getName()), p.getUniqueId());
    }

    // ==================== PELNA BLOKADA PRZED ZALOGOWANIEM ====================

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent e) {
        if (isAuthenticated(e.getPlayer())) return;
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getX() != to.getX() || from.getZ() != to.getZ() || to.getY() > from.getY()) {
            Location stay = from.clone();
            stay.setYaw(to.getYaw());
            stay.setPitch(to.getPitch());
            e.setTo(stay);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        if (!isAuthenticated(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Text.cc("&8» &cNajpierw się zaloguj! &7(/login lub /register)"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent e) {
        if (isAuthenticated(e.getPlayer())) return;
        String msg = e.getMessage().trim().toLowerCase(Locale.ROOT);
        String base = msg.contains(" ") ? msg.substring(0, msg.indexOf(' ')) : msg;
        if (base.equals("/login") || base.equals("/l") || base.equals("/zaloguj")
                || base.equals("/register") || base.equals("/reg") || base.equals("/zarejestruj")) {
            return;
        }
        e.setCancelled(true);
        e.getPlayer().sendMessage(Text.cc("&8» &cNajpierw się zaloguj! &7(/login lub /register)"));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) { if (!isAuthenticated(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) { if (!isAuthenticated(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) { if (!isAuthenticated(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) { if (!isAuthenticated(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent e) { if (!isAuthenticated(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && !isAuthenticated(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInvClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && !isAuthenticated(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && !isAuthenticated(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamageByEntity(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && !isAuthenticated(p)) e.setCancelled(true);
    }

    // ==================== KOMENDY GRACZA ====================

    public void handleRegister(Player p, String[] args) {
        if (!isEnabled()) {
            p.sendMessage(Text.cc("&8» &7System logowania jest wyłączony."));
            return;
        }
        if (isRegistered(p.getName())) {
            p.sendMessage(Text.cc("&8» &cTo konto jest już zarejestrowane! Użyj &e/login <hasło>&c."));
            return;
        }
        if (args.length < 2) {
            p.sendMessage(Text.cc("&8» &eUżycie: /register <hasło> <powtórz_hasło>"));
            return;
        }
        String pass = args[0];
        String confirm = args[1];
        int minLen = Math.max(4, plugin.getConfig().getInt("auth.min-password-length", 4));
        if (pass.length() < minLen || pass.length() > 32) {
            p.sendMessage(Text.cc("&8» &cHasło musi mieć od " + minLen + " do 32 znaków."));
            return;
        }
        if (!pass.equals(confirm)) {
            p.sendMessage(Text.cc("&8» &cHasła nie są identyczne!"));
            return;
        }

        // Limit kont na jedno IP
        String ip = getIp(p);
        int maxPerIp = plugin.getConfig().getInt("auth.max-accounts-per-ip", 3);
        if (maxPerIp > 0 && !plugin.isAdmin(p)) {
            int count = countAccountsForIp(ip);
            if (count >= maxPerIp) {
                p.sendMessage(Text.cc("&8» &cOsiągnięto limit kont (" + maxPerIp + ") dla Twojego adresu IP!"));
                return;
            }
        }

        savePassword(p.getName(), pass, ip, true);
        completeLogin(p, "&#2ED573&lZAREJESTROWANO!", "&7Twoje konto jest teraz bezpieczne.");
    }

    public void handleLogin(Player p, String[] args) {
        if (!isEnabled()) {
            p.sendMessage(Text.cc("&8» &7System logowania jest wyłączony."));
            return;
        }
        if (authenticated.contains(p.getUniqueId())) {
            p.sendMessage(Text.cc("&8» &aJesteś już zalogowany."));
            return;
        }
        if (!isRegistered(p.getName())) {
            p.sendMessage(Text.cc("&8» &cNie masz jeszcze konta! Użyj &a/register <hasło> <powtórz>&c."));
            return;
        }
        if (args.length < 1) {
            p.sendMessage(Text.cc("&8» &eUżycie: /login <hasło>"));
            return;
        }

        String lower = key(p.getName());
        String ip = getIp(p);
        if (!verifyPassword(lower, args[0])) {
            String attemptKey = lower + "|" + ip;
            int fails = failedAttempts.merge(attemptKey, 1, Integer::sum);
            int maxFails = plugin.getConfig().getInt("auth.max-failed-attempts", 5);
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
            p.sendMessage(Text.cc("&8» &cBłędne hasło! &8(" + fails + "/" + maxFails + ")"));

            if (fails >= maxFails) {
                long lockSec = plugin.getConfig().getLong("auth.lockout-seconds", 180L);
                lockouts.put(attemptKey, System.currentTimeMillis() + lockSec * 1000L);
                failedAttempts.remove(attemptKey);
                notifyOps("&c⚠ [AUTH] &f" + p.getName() + " &7(" + ip + ") przekroczył limit błędnych haseł — blokada na &e" + lockSec + "s&7.");
                p.kick(Text.cc("&c&lZBYT WIELE BŁĘDNYCH HASEŁ!\n\n&7Zablokowano logowanie na &e" + Text.formatDuration(lockSec)));
            }
            return;
        }

        failedAttempts.remove(lower + "|" + ip);
        synchronized (this) {
            authCfg.set("accounts." + lower + ".last_ip", ip);
            authCfg.set("accounts." + lower + ".last_login", System.currentTimeMillis());
            save();
        }
        completeLogin(p, "&#2ED573&lZALOGOWANO!", "&7Miłej gry na HeephCode SMP!");
    }

    public void handleChangePassword(Player p, String[] args) {
        if (!isAuthenticated(p)) {
            p.sendMessage(Text.cc("&8» &cNajpierw się zaloguj!"));
            return;
        }
        if (args.length < 2) {
            p.sendMessage(Text.cc("&8» &eUżycie: /changepassword <stare_hasło> <nowe_hasło>"));
            return;
        }
        String lower = key(p.getName());
        if (!verifyPassword(lower, args[0])) {
            p.sendMessage(Text.cc("&8» &cStare hasło jest nieprawidłowe!"));
            return;
        }
        int minLen = Math.max(4, plugin.getConfig().getInt("auth.min-password-length", 4));
        if (args[1].length() < minLen || args[1].length() > 32) {
            p.sendMessage(Text.cc("&8» &cNowe hasło musi mieć od " + minLen + " do 32 znaków."));
            return;
        }
        savePassword(p.getName(), args[1], getIp(p), false);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
        p.sendMessage(Text.cc("&8» &aHasło zostało zmienione!"));
    }

    public void handleLogout(Player p) {
        if (!isEnabled()) return;
        authenticated.remove(p.getUniqueId());
        joinTimestamps.put(p.getUniqueId(), System.currentTimeMillis());
        prepareSafeLoginPosition(p);
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 120, 0, false, false));
        p.sendMessage(Text.cc("&8» &eWylogowano. Wpisz &f/login <hasło>&e, aby wrócić."));
    }

    private void completeLogin(Player p, String title, String subtitle) {
        authenticated.add(p.getUniqueId());
        joinTimestamps.remove(p.getUniqueId());
        restoreFlightAfterLogin(p);
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.35f);
        Text.title(p, title, subtitle, 150, 1500, 350);
        p.sendMessage(Text.cc("&8» &aZalogowano pomyślnie!"));

        // Po zalogowaniu: zsynchronizuj pasek mocy lub otwórz osobny GUI wyboru mocy (wybiera -> zamyka -> gra!)
        if (plugin.getData().getPower(p.getUniqueId(), 1) == null) {
            plugin.getData().setPickingFirstPower(p.getUniqueId(), true);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !isAuthenticated(p)) return;
            if (plugin.getData().getPower(p.getUniqueId(), 1) == null) {
                plugin.getGui().openDedicatedPickerGui(p, 1, true);
            } else {
                plugin.getHotbar().syncHotbar(p);
            }
        }, 12L);
    }

    // ==================== KOMENDY OP (/authadmin) ====================

    public void handleAuthAdmin(CommandSender sender, String[] args) {
        if (!plugin.isAdmin(sender)) {
            sender.sendMessage(Text.cc("&8» &cBrak uprawnień."));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(Text.cc("&8» &e/authadmin <reset|setpass|forcelogin|unregister|unlock|info> <gracz> [hasło]"));
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String targetName = args[1];

        switch (sub) {
            case "reset", "unregister" -> resetPlayerAuth(targetName, sender);
            case "setpass" -> {
                if (args.length < 3) {
                    sender.sendMessage(Text.cc("&8» &eUżycie: /authadmin setpass <gracz> <nowe_hasło>"));
                    return;
                }
                if (args[2].length() < 4 || args[2].length() > 32) {
                    sender.sendMessage(Text.cc("&8» &cHasło musi mieć 4-32 znaki."));
                    return;
                }
                Player online = Bukkit.getPlayerExact(targetName);
                String exactName = online != null ? online.getName() : targetName;
                String ip = online != null ? getIp(online) : "admin";
                savePassword(exactName, args[2], ip, !isRegistered(exactName));
                sender.sendMessage(Text.cc("&8» &aUstawiono nowe hasło dla konta &f" + exactName + "&a."));
                if (online != null) {
                    online.sendMessage(Text.cc("&8» &eAdministrator ustawił Ci nowe hasło do konta."));
                }
            }
            case "forcelogin" -> {
                Player online = Bukkit.getPlayerExact(targetName);
                if (online == null) {
                    sender.sendMessage(Text.cc("&8» &cGracz &f" + targetName + " &cmusi być online."));
                    return;
                }
                completeLogin(online, "&#FFD32A&lZALOGOWANO PRZEZ OP", "&7Dostęp nadany przez " + sender.getName());
                sender.sendMessage(Text.cc("&8» &aZalogowano ręcznie gracza &f" + online.getName() + "&a."));
            }
            case "unlock" -> {
                String lower = key(targetName);
                int removed = 0;
                for (String k : lockouts.keySet()) {
                    if (k.startsWith(lower + "|")) {
                        lockouts.remove(k);
                        removed++;
                    }
                }
                for (String k : failedAttempts.keySet()) {
                    if (k.startsWith(lower + "|")) failedAttempts.remove(k);
                }
                sender.sendMessage(Text.cc("&8» &aZdjęto blokadę brute-force dla &f" + targetName + " &8(usunięto: " + removed + ")"));
            }
            case "info" -> {
                String lower = key(targetName);
                if (!isRegistered(lower)) {
                    sender.sendMessage(Text.cc("&8» &7Konto &f" + targetName + " &7nie jest zarejestrowane."));
                    return;
                }
                String exact = authCfg.getString("accounts." + lower + ".exact_name", targetName);
                String lastIp = authCfg.getString("accounts." + lower + ".last_ip", "?");
                long lastLogin = authCfg.getLong("accounts." + lower + ".last_login", 0L);
                String lastStr = lastLogin > 0 ? DATE_FMT.format(new Date(lastLogin)) : "Nigdy";
                Player online = Bukkit.getPlayerExact(exact);
                String status = online == null ? "&8Offline" : (isAuthenticated(online) ? "&aZalogowany" : "&eOczekuje na hasło");
                sender.sendMessage(Text.cc("&8» &#FFD32A[AUTH] &f" + exact + " &8| Status: " + status
                        + " &8| IP: &7" + lastIp + " &8| Ostatnio: &7" + lastStr));
            }
            default -> sender.sendMessage(Text.cc("&8» &e/authadmin <reset|setpass|forcelogin|unregister|unlock|info> <gracz>"));
        }
    }

    public void resetPlayerAuth(String targetName, CommandSender actor) {
        String lower = key(targetName);
        synchronized (this) {
            authCfg.set("accounts." + lower, null);
            save();
        }
        for (String k : lockouts.keySet()) {
            if (k.startsWith(lower + "|")) lockouts.remove(k);
        }
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null && isEnabled()) {
            authenticated.remove(online.getUniqueId());
            joinTimestamps.put(online.getUniqueId(), System.currentTimeMillis());
            prepareSafeLoginPosition(online);
            online.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 120, 0, false, false));
            online.sendMessage(Text.cc("&8» &eOP zresetował Twoje logowanie! Zarejestruj się ponownie: &a/register <hasło> <powtórz>"));
            Text.title(online, "&#2ED573&lZAREJESTRUJ SIĘ", "&f/register <hasło> <powtórz>", 150, 3000, 350);
        }
        if (actor != null) {
            actor.sendMessage(Text.cc("&8» &aZresetowano logowanie dla konta &f" + targetName + "&a!"));
        }
    }

    // ==================== KRYPTOGRAFIA PBKDF2 ====================

    private synchronized void savePassword(String exactName, String rawPassword, String ip, boolean firstRegister) {
        String lower = key(exactName);
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        String saltB64 = Base64.getEncoder().encodeToString(salt);
        String hashB64 = hashPassword(rawPassword, salt);

        authCfg.set("accounts." + lower + ".exact_name", exactName);
        authCfg.set("accounts." + lower + ".salt", saltB64);
        authCfg.set("accounts." + lower + ".hash", hashB64);
        authCfg.set("accounts." + lower + ".last_ip", ip);
        authCfg.set("accounts." + lower + ".last_login", System.currentTimeMillis());
        if (firstRegister) {
            authCfg.set("accounts." + lower + ".registered_ip", ip);
            authCfg.set("accounts." + lower + ".registered_at", System.currentTimeMillis());
        }
        save();
    }

    private synchronized boolean verifyPassword(String lower, String rawPassword) {
        String saltB64 = authCfg.getString("accounts." + lower + ".salt");
        String storedHash = authCfg.getString("accounts." + lower + ".hash");
        if (saltB64 == null || storedHash == null) return false;
        byte[] salt = Base64.getDecoder().decode(saltB64);
        String computed = hashPassword(rawPassword, salt);
        return MessageDigest.isEqual(computed.getBytes(), storedHash.getBytes());
    }

    private String hashPassword(String password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hash = skf.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception ex) {
            throw new IllegalStateException("PBKDF2 hashing failed", ex);
        }
    }

    private synchronized int countAccountsForIp(String ip) {
        if (ip == null || ip.equals("unknown")) return 0;
        ConfigurationSection sec = authCfg.getConfigurationSection("accounts");
        if (sec == null) return 0;
        int count = 0;
        for (String k : sec.getKeys(false)) {
            if (ip.equals(sec.getString(k + ".registered_ip"))) count++;
        }
        return count;
    }

    private void notifyOps(String msg) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player op : Bukkit.getOnlinePlayers()) {
                if (plugin.isAdmin(op)) {
                    op.sendMessage(Text.cc(msg));
                }
            }
        });
    }
}
