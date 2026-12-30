package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class HeephCodeSmpPlugin extends JavaPlugin implements Listener, TabCompleter {

    private PlayerDataManager data;
    private PowerExecutor executor;
    private SmpGuiManager gui;
    private LoginSecurityManager auth;
    private SmartAntiCheat antiCheat;
    private AdminSystemManager admin;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.data = new PlayerDataManager(this);
        this.executor = new PowerExecutor(this);
        this.gui = new SmpGuiManager(this);
        this.auth = new LoginSecurityManager(this);
        this.antiCheat = new SmartAntiCheat(this);
        this.admin = new AdminSystemManager(this);

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(auth, this);
        Bukkit.getPluginManager().registerEvents(antiCheat, this);
        Bukkit.getPluginManager().registerEvents(admin, this);

        List<String> allCmds = List.of(
                "heephcode-smp", "m1", "m2", "bind", "smpadmin", "opmoc",
                "register", "login", "changepassword", "logout", "authadmin",
                "ac", "admin", "ban", "tempban", "banip", "unban", "bany",
                "kick", "mute", "unmute", "chat", "sprawdz", "przyznajesie",
                "vanish", "god", "fly", "heal", "feed", "gm", "freeze",
                "invsee", "ecsee", "sc", "bc"
        );
        for (String cmdName : allCmds) {
            var cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(this);
                cmd.setTabCompleter(this);
            }
        }

        // Prosty HUD (ActionBar): Moc + Czas odnowienia co 0.5s
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!auth.isAuthenticated(p)) continue;
                if (p.isGliding()) {
                    data.markElytraGlide(p.getUniqueId(), now);
                    if (isElytraMaceBlocked() && isHoldingMace(p)) {
                        p.setGliding(false);
                        p.sendActionBar(Text.cc("&c✖ Nie można łączyć Elytry z Mace!"));
                        continue;
                    }
                }
                if (!data.isHudEnabled(p.getUniqueId())) continue;
                String s1 = formatSimpleHud(p, 1, now);
                String s2 = formatSimpleHud(p, 2, now);
                p.sendActionBar(Text.cc(s1 + "   &8|   " + s2));
            }
        }, 20L, 10L);

        // Historia pozycji co 1s (dla Cofniecia Czasu)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (auth.isAuthenticated(p)) {
                    data.recordLocation(p.getUniqueId(), p.getLocation());
                }
            }
        }, 20L, 20L);

        // Detekcja ladowania dla Skoku Tytana (METEOR) co 2 ticki
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!data.isMeteorSlamReady(p.getUniqueId(), now)) continue;
                if (p.getLocation().clone().subtract(0, 0.25, 0).getBlock().getType().isSolid()
                        && p.getVelocity().getY() <= 0.05) {
                    executor.triggerMeteorSlam(p);
                }
            }
        }, 10L, 2L);

        getLogger().info("HeephCodeSMP v4.0.0 uruchomiony! (21 mocy, Login Security, Smart AntiCheat, Elytra+Mace, Pełna Administracja)");
    }

    @Override
    public void onDisable() {
        if (executor != null) executor.clearAllTempWalls();
        if (admin != null) admin.shutdown();
        if (auth != null) auth.save();
        if (data != null) data.save();
    }

    public PlayerDataManager getData() { return data; }
    public PowerExecutor getExecutor() { return executor; }
    public SmpGuiManager getGui() { return gui; }
    public LoginSecurityManager getAuth() { return auth; }
    public SmartAntiCheat getAntiCheat() { return antiCheat; }
    public AdminSystemManager getAdmin() { return admin; }

    public boolean isSwitchAllowed() {
        return getConfig().getBoolean("allow-power-switch", true);
    }

    public boolean isElytraMaceBlocked() {
        return getConfig().getBoolean("block-elytra-mace", true);
    }

    private String formatSimpleHud(Player p, int slot, long now) {
        UUID uuid = p.getUniqueId();
        PowerType pow = data.getPower(uuid, slot);
        if (pow == null) {
            return "&7#" + slot + " &8• &f/moce";
        }
        boolean noCd = p.hasPermission("heephcode.smp.admin") && data.isOpNoCooldown(uuid);
        if (noCd) {
            return pow.getStyledName() + " &8• &#FFD32A∞";
        }
        long end = data.getCooldownEnd(uuid, slot);
        if (end > now) {
            double left = (end - now) / 1000.0;
            return String.format("%s &8• &c%.1fs", pow.getStyledName(), left);
        }
        return pow.getStyledName() + " &8• &aGotowe";
    }

    public void sendHelp(Player p) {
        BindMode bm = data.getBindMode(p.getUniqueId());
        p.sendMessage(Text.cc("&8» &#FFD32A/moce &7- Menu &8| &#FFD32A/m1 &8/ &#FFD32A/m2 &7- Moce &8| &#FFD32A/bind &7- Bindy (&f"
                + bm.getSlot1Short() + " / " + bm.getSlot2Short() + "&7)"));
    }

    // ==================== BLOKADA ELYTRA + MACE ====================

    private boolean isHoldingMace(Player p) {
        ItemStack main = p.getInventory().getItemInMainHand();
        ItemStack off = p.getInventory().getItemInOffHand();
        return (main != null && main.getType() == Material.MACE)
                || (off != null && off.getType() == Material.MACE);
    }

    private boolean isWearingElytra(Player p) {
        ItemStack chest = p.getInventory().getChestplate();
        return chest != null && chest.getType() == Material.ELYTRA;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onElytraGlideToggle(EntityToggleGlideEvent e) {
        if (!isElytraMaceBlocked()) return;
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.isGliding()) {
            if (isHoldingMace(p)) {
                e.setCancelled(true);
                p.sendActionBar(Text.cc("&c✖ Schowaj Mace, aby latać na Elytrze!"));
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.1f);
            } else {
                data.markElytraGlide(p.getUniqueId(), System.currentTimeMillis());
            }
        } else {
            data.markElytraGlide(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHotbarSwitchWhileGliding(PlayerItemHeldEvent e) {
        if (!isElytraMaceBlocked()) return;
        Player p = e.getPlayer();
        if (!p.isGliding()) return;
        ItemStack nextItem = p.getInventory().getItem(e.getNewSlot());
        if (nextItem != null && nextItem.getType() == Material.MACE) {
            p.setGliding(false);
            data.markElytraGlide(p.getUniqueId(), System.currentTimeMillis());
            p.sendActionBar(Text.cc("&c✖ Nie można używać Elytry z Mace!"));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.1f);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombatDamage(EntityDamageByEntityEvent e) {
        // 1. Blokada ataku Mace + Elytra (również po hot-swapie Elytry w locie!)
        if (isElytraMaceBlocked() && e.getDamager() instanceof Player attacker) {
            ItemStack main = attacker.getInventory().getItemInMainHand();
            if (main != null && main.getType() == Material.MACE) {
                long grace = getConfig().getLong("elytra-mace-swap-grace-ms", 3000L);
                long now = System.currentTimeMillis();
                if (attacker.isGliding() || isWearingElytra(attacker)
                        || data.wasGlidingRecently(attacker.getUniqueId(), now, grace)) {
                    e.setCancelled(true);
                    attacker.sendActionBar(Text.cc("&c✖ Nie można łączyć Elytry z Mace!"));
                    attacker.playSound(attacker.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.1f);
                    return;
                }
            }
        }

        // 2. Lustro Mocy (REFLECT)
        if (e.getEntity() instanceof Player victim && data.isReflecting(victim.getUniqueId())) {
            if (e.getDamager() instanceof LivingEntity attacker && !attacker.equals(victim)) {
                if (data.startReflectPass(victim.getUniqueId())) {
                    try {
                        double reflected = Math.max(1.0, e.getDamage() * 0.60);
                        attacker.damage(reflected, victim);
                        victim.getWorld().spawnParticle(Particle.ENCHANT, victim.getLocation().add(0, 1, 0), 15, 0.5, 0.6, 0.5, 0.1);
                        victim.getWorld().playSound(victim.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.9f, 1.4f);
                    } finally {
                        data.endReflectPass(victim.getUniqueId());
                    }
                }
            }
        }
    }

    // ==================== POZOSTALE EVENTY ====================

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID u = p.getUniqueId();
        data.recordLocation(u, p.getLocation());
        // Jeśli Login Security jest wyłączony, otwieramy wybór mocy od razu po wejściu
        if (!auth.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline() && data.getPower(u, 1) == null) {
                    gui.openSlotSelectGui(p, 1);
                }
            }, 20L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        data.clearTransient(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        data.clearTransient(p.getUniqueId());
        data.recordLocation(p.getUniqueId(), p.getLocation());
        antiCheat.grantGrace(p.getUniqueId(), 3000L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwapHand(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!auth.isAuthenticated(p)) return;

        if (isElytraMaceBlocked() && p.isGliding()) {
            ItemStack main = e.getMainHandItem();
            ItemStack off = e.getOffHandItem();
            if ((main != null && main.getType() == Material.MACE) || (off != null && off.getType() == Material.MACE)) {
                e.setCancelled(true);
                p.sendActionBar(Text.cc("&c✖ Nie można używać Elytry z Mace!"));
                return;
            }
        }

        BindMode mode = data.getBindMode(p.getUniqueId());
        boolean sneaking = p.isSneaking();

        switch (mode) {
            case F_DOUBLE_SHIFT -> {
                if (!sneaking) {
                    e.setCancelled(true);
                    executor.tryUse(p, 1);
                }
            }
            case F_SHIFT_F -> {
                e.setCancelled(true);
                executor.tryUse(p, sneaking ? 2 : 1);
            }
            case CLASSIC_SHIFT_F_Q -> {
                if (sneaking) {
                    e.setCancelled(true);
                    executor.tryUse(p, 1);
                }
            }
            default -> {}
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (!auth.isAuthenticated(p)) return;
        if (data.getBindMode(p.getUniqueId()) == BindMode.CLASSIC_SHIFT_F_Q && p.isSneaking()) {
            e.setCancelled(true);
            executor.tryUse(p, 2);
        }
    }

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking()) return;
        Player p = e.getPlayer();
        if (!auth.isAuthenticated(p)) return;
        BindMode mode = data.getBindMode(p.getUniqueId());
        if (mode != BindMode.F_DOUBLE_SHIFT && mode != BindMode.SHIFT_RMB_DOUBLE_SHIFT) return;

        long window = getConfig().getLong("double-shift-window-ms", 400L);
        if (data.registerSneakTap(p.getUniqueId(), System.currentTimeMillis(), window)) {
            executor.tryUse(p, 2);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player p = e.getPlayer();
        if (!auth.isAuthenticated(p) || !p.isSneaking()) return;
        if (data.getBindMode(p.getUniqueId()) != BindMode.SHIFT_RMB_DOUBLE_SHIFT) return;

        ItemStack item = p.getInventory().getItemInMainHand();
        if (isUsableRightClickItem(item)) return;

        if (data.canTriggerInteract(p.getUniqueId(), System.currentTimeMillis())) {
            executor.tryUse(p, 1);
        }
    }

    private boolean isUsableRightClickItem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        Material m = item.getType();
        if (m.isEdible()) return true;
        return m == Material.SHIELD || m == Material.BOW || m == Material.CROSSBOW
                || m == Material.TRIDENT || m == Material.ENDER_PEARL || m == Material.POTION
                || m == Material.SPLASH_POTION || m == Material.LINGERING_POTION
                || m == Material.EXPERIENCE_BOTTLE || m == Material.WIND_CHARGE
                || m == Material.SNOWBALL || m == Material.EGG || m == Material.FISHING_ROD
                || m == Material.FIREWORK_ROCKET || m == Material.SPYGLASS;
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            if (data.hasFallImmunity(p.getUniqueId())) {
                e.setCancelled(true);
            }
            if (data.isMeteorSlamReady(p.getUniqueId(), System.currentTimeMillis())) {
                e.setCancelled(true);
                executor.triggerMeteorSlam(p);
            }
        }
    }

    @EventHandler
    public void onTempWallBreak(BlockBreakEvent e) {
        if (data.getTempWallBlocks().remove(e.getBlock())) {
            e.setDropItems(false);
        }
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        if (e.getEntity() instanceof Fireball fb
                && fb.getPersistentDataContainer().has(executor.getFireballKey(), PersistentDataType.BYTE)) {
            executor.handleFireballImpact(fb, e.getEntity().getLocation());
            fb.remove();
        }
    }

    @EventHandler
    public void onExplosionPrime(ExplosionPrimeEvent e) {
        if (e.getEntity() instanceof Fireball fb
                && fb.getPersistentDataContainer().has(executor.getFireballKey(), PersistentDataType.BYTE)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent e) {
        if (e.getEntity() instanceof Fireball fb
                && fb.getPersistentDataContainer().has(executor.getFireballKey(), PersistentDataType.BYTE)) {
            e.blockList().clear();
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        gui.handleClick(e);
    }

    // ==================== KOMENDY ====================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        // --- LOGIN SECURITY ---
        if (cmd.equals("register") && sender instanceof Player p) { auth.handleRegister(p, args); return true; }
        if (cmd.equals("login") && sender instanceof Player p) { auth.handleLogin(p, args); return true; }
        if (cmd.equals("changepassword") && sender instanceof Player p) { auth.handleChangePassword(p, args); return true; }
        if (cmd.equals("logout") && sender instanceof Player p) { auth.handleLogout(p); return true; }
        if (cmd.equals("authadmin")) { auth.handleAuthAdmin(sender, args); return true; }

        // --- SPRAWDZANIE: PRZYZNANIE SIE ---
        if (cmd.equals("przyznajesie") && sender instanceof Player p) { admin.handleConfess(p); return true; }

        // --- MOCE I BINDY ---
        if (cmd.equals("m1") && sender instanceof Player p) { executor.tryUse(p, 1); return true; }
        if (cmd.equals("m2") && sender instanceof Player p) { executor.tryUse(p, 2); return true; }
        if (cmd.equals("bind") && sender instanceof Player p) {
            if (args.length == 0) { gui.openBindsGui(p); return true; }
            BindMode picked = BindMode.byIdOrNumber(args[0]);
            if (picked == null) { p.sendMessage(Text.cc("&8» &7Użycie: &e/bind &7lub &e/bind <1-5>")); return true; }
            data.setBindMode(p.getUniqueId(), picked);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            p.sendMessage(Text.cc("&8» &fBindy: &a" + picked.getDisplayName() + " &8(" + picked.getSlot1Short() + " / " + picked.getSlot2Short() + ")"));
            return true;
        }
        if (cmd.equals("heephcode-smp") && sender instanceof Player p) {
            if (args.length == 0) { gui.openMainMenu(p); return true; }
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "1" -> executor.tryUse(p, 1);
                case "2" -> executor.tryUse(p, 2);
                case "bind", "bindy" -> gui.openBindsGui(p);
                case "lista", "moce", "katalog" -> gui.openCatalogGui(p);
                case "pomoc", "help" -> sendHelp(p);
                case "op" -> { if (p.hasPermission("heephcode.smp.admin")) gui.openOpPanel(p); else gui.openMainMenu(p); }
                case "admin" -> { if (p.hasPermission("heephcode.smp.admin")) admin.openMainAdminGui(p); else gui.openMainMenu(p); }
                case "hud" -> {
                    boolean next = !data.isHudEnabled(p.getUniqueId());
                    data.setHudEnabled(p.getUniqueId(), next);
                    if (!next) p.sendActionBar(Component.empty());
                    p.sendMessage(Text.cc("&8» &fHUD: " + (next ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
                }
                default -> {
                    PowerType byName = PowerType.byId(sub);
                    if (byName != null) executor.tryUseByPower(p, byName);
                    else gui.openMainMenu(p);
                }
            }
            return true;
        }

        // --- KOMENDY TYLKO DLA OP / ADMIN ---
        if (!sender.hasPermission("heephcode.smp.admin")) {
            sender.sendMessage(Text.cc("&8» &cBrak uprawnień."));
            return true;
        }

        if (cmd.equals("opmoc") && sender instanceof Player p) {
            executor.executeOpUltimate(p);
            return true;
        }

        if (cmd.equals("ac")) {
            if (args.length == 0) {
                if (sender instanceof Player p) antiCheat.openAcGui(p);
                else sender.sendMessage("Uzycie: /ac <toggle|clear|info <gracz>>");
                return true;
            }
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "alerts" -> {
                    if (sender instanceof Player p) {
                        boolean on = antiCheat.toggleOpAlerts(p.getUniqueId());
                        p.sendMessage(Text.cc("&8» &fAlerty AntiCheat: " + (on ? "&aWŁĄCZONE" : "&cWYCISZONE")));
                    }
                }
                case "toggle" -> {
                    antiCheat.setEnabled(!antiCheat.isEnabled());
                    sender.sendMessage(Text.cc("&8» &fSmart AntiCheat: " + (antiCheat.isEnabled() ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
                }
                case "stop", "prevent" -> {
                    antiCheat.setPreventEnabled(!antiCheat.isPreventEnabled());
                    sender.sendMessage(Text.cc("&8» &fStopowanie cheatów (AC): " + (antiCheat.isPreventEnabled() ? "&aWŁĄCZONE" : "&cWYŁĄCZONE")));
                }
                case "clear" -> {
                    antiCheat.clearAllAlerts();
                    sender.sendMessage(Text.cc("&8» &aWyczyszczono historię alertów AntiCheat."));
                }
                case "info" -> {
                    if (args.length < 2) { sender.sendMessage(Text.cc("&8» &eUżycie: /ac info <gracz>")); return true; }
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
                    if (sender instanceof Player p) antiCheat.sendPlayerReport(p, target);
                }
                default -> { if (sender instanceof Player p) antiCheat.openAcGui(p); }
            }
            return true;
        }

        if (cmd.equals("smpadmin")) {
            return handleSmpAdmin(sender, args);
        }

        // --- PELNA ADMINISTRACJA ---
        if (cmd.equals("admin") && sender instanceof Player p) {
            if (args.length >= 1) {
                Player t = Bukkit.getPlayerExact(args[0]);
                if (t != null) { admin.openTargetGui(p, t); return true; }
            }
            admin.openMainAdminGui(p);
            return true;
        }
        if (cmd.equals("bany") && sender instanceof Player p) { admin.openBansGui(p); return true; }
        if (cmd.equals("ban")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/ban <gracz> [powód]")); return true; }
            admin.banPlayer(sender, args[0], 0L, joinArgs(args, 1), false);
            return true;
        }
        if (cmd.equals("tempban")) {
            if (args.length < 2) { sender.sendMessage(Text.cc("&8» &e/tempban <gracz> <czas np. 30m, 2h, 7d> [powód]")); return true; }
            long sec = Text.parseDurationSeconds(args[1]);
            if (sec < 0) { sender.sendMessage(Text.cc("&8» &cZły format czasu! Np. 30m, 2h, 7d")); return true; }
            admin.banPlayer(sender, args[0], sec, joinArgs(args, 2), false);
            return true;
        }
        if (cmd.equals("banip")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/banip <gracz> [czas|perm] [powód]")); return true; }
            long sec = args.length >= 2 ? Text.parseDurationSeconds(args[1]) : 0L;
            String reason = sec >= 0 && args.length >= 2 ? joinArgs(args, 2) : joinArgs(args, 1);
            if (sec < 0) sec = 0L;
            admin.banPlayer(sender, args[0], sec, reason, true);
            return true;
        }
        if (cmd.equals("unban")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/unban <gracz>")); return true; }
            boolean ok = admin.unban(args[0]);
            sender.sendMessage(Text.cc(ok ? "&8» &aOdbanowano gracza &f" + args[0] : "&8» &cNie znaleziono bana dla &f" + args[0]));
            return true;
        }
        if (cmd.equals("kick")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/kick <gracz> [powód]")); return true; }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            String r = joinArgs(args, 1);
            t.kick(Text.cc("&c&lZOSTAŁEŚ WYRZUCONY!\n\n&7Powód: &f" + (r.isBlank() ? "Wyrzucony przez administrację" : r) + "\n&7Nadał: &f" + sender.getName()));
            sender.sendMessage(Text.cc("&8» &aWyrzucono gracza &f" + t.getName()));
            return true;
        }
        if (cmd.equals("mute")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/mute <gracz> [czas|perm] [powód]")); return true; }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            long sec = args.length >= 2 ? Text.parseDurationSeconds(args[1]) : 0L;
            String reason = sec >= 0 && args.length >= 2 ? joinArgs(args, 2) : joinArgs(args, 1);
            if (sec < 0) sec = 0L;
            admin.mutePlayer(sender, t, sec, reason);
            return true;
        }
        if (cmd.equals("unmute")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/unmute <gracz>")); return true; }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            boolean ok = admin.unmutePlayer(t.getUniqueId());
            sender.sendMessage(Text.cc(ok ? "&8» &aOdciszono &f" + t.getName() : "&8» &7Ten gracz nie jest wyciszony."));
            return true;
        }
        if (cmd.equals("chat")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/chat <on|off|clear>")); return true; }
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "on" -> admin.setChatEnabled(true, sender.getName());
                case "off" -> admin.setChatEnabled(false, sender.getName());
                case "clear", "wyczysc" -> admin.clearChat(sender.getName());
                default -> sender.sendMessage(Text.cc("&8» &e/chat <on|off|clear>"));
            }
            return true;
        }
        if (cmd.equals("sprawdz") && sender instanceof Player p) {
            if (args.length < 1) { p.sendMessage(Text.cc("&8» &e/sprawdz <gracz|ustawgracz|ustawadmin>")); return true; }
            if (args[0].equalsIgnoreCase("ustawgracz")) {
                admin.setCheckLocation("playerLoc", p.getLocation());
                p.sendMessage(Text.cc("&8» &aUstawiono punkt gracza na sprawdzarce!"));
                return true;
            }
            if (args[0].equalsIgnoreCase("ustawadmin")) {
                admin.setCheckLocation("adminLoc", p.getLocation());
                p.sendMessage(Text.cc("&8» &aUstawiono punkt admina na sprawdzarce!"));
                return true;
            }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { p.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            admin.startCheck(p, t);
            return true;
        }
        if (cmd.equals("vanish") && sender instanceof Player p) { admin.toggleVanish(p); return true; }
        if (cmd.equals("god")) {
            Player t = args.length >= 1 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player p ? p : null);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cPodaj gracza online.")); return true; }
            admin.toggleGod(t);
            return true;
        }
        if (cmd.equals("fly")) {
            Player t = args.length >= 1 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player p ? p : null);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cPodaj gracza online.")); return true; }
            boolean f = !t.getAllowFlight();
            t.setAllowFlight(f);
            t.setFlying(f);
            t.sendMessage(Text.cc("&8» &fLatanie: " + (f ? "&aWŁĄCZONE" : "&cWYŁĄCZONE")));
            return true;
        }
        if (cmd.equals("heal")) {
            Player t = args.length >= 1 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player p ? p : null);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cPodaj gracza online.")); return true; }
            admin.healPlayer(t);
            t.sendMessage(Text.cc("&8» &aZostałeś uleczony!"));
            return true;
        }
        if (cmd.equals("feed")) {
            Player t = args.length >= 1 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player p ? p : null);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cPodaj gracza online.")); return true; }
            t.setFoodLevel(20);
            t.setSaturation(20f);
            t.sendMessage(Text.cc("&8» &aZostałeś nakarmiony!"));
            return true;
        }
        if (cmd.equals("gm")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/gm <0|1|2|3> [gracz]")); return true; }
            Player t = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (sender instanceof Player p ? p : null);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            GameMode gm = switch (args[0].toLowerCase(Locale.ROOT)) {
                case "0", "s", "survival" -> GameMode.SURVIVAL;
                case "1", "c", "creative" -> GameMode.CREATIVE;
                case "2", "a", "adventure" -> GameMode.ADVENTURE;
                case "3", "sp", "spectator" -> GameMode.SPECTATOR;
                default -> null;
            };
            if (gm == null) { sender.sendMessage(Text.cc("&8» &e/gm <0|1|2|3> [gracz]")); return true; }
            t.setGameMode(gm);
            t.sendMessage(Text.cc("&8» &fTryb gry: &e" + gm.name()));
            return true;
        }
        if (cmd.equals("freeze")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/freeze <gracz>")); return true; }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            admin.toggleFreeze(t, sender);
            return true;
        }
        if (cmd.equals("invsee") && sender instanceof Player p) {
            if (args.length < 1) { p.sendMessage(Text.cc("&8» &e/invsee <gracz>")); return true; }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { p.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            p.openInventory(t.getInventory());
            return true;
        }
        if (cmd.equals("ecsee") && sender instanceof Player p) {
            if (args.length < 1) { p.sendMessage(Text.cc("&8» &e/ecsee <gracz>")); return true; }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { p.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            p.openInventory(t.getEnderChest());
            return true;
        }
        if (cmd.equals("sc")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/sc <wiadomość>")); return true; }
            admin.sendStaffChat(sender, joinArgs(args, 0));
            return true;
        }
        if (cmd.equals("bc")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/bc <wiadomość>")); return true; }
            Bukkit.broadcast(Text.cc("&#FFD32A&lOGŁOSZENIE &8» &f" + joinArgs(args, 0)));
            return true;
        }
        return false;
    }

    private boolean handleSmpAdmin(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) gui.openOpPanel(p);
            else sender.sendMessage("Uzycie: /smpadmin <reset|resetall|set|cooldown|nocd|opmoc|losuj|info>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("nocd") && sender instanceof Player p) {
            boolean on = data.toggleOpNoCooldown(p.getUniqueId());
            p.sendMessage(Text.cc("&8» &eBrak Cooldownu (OP): " + (on ? "&aON" : "&cOFF")));
            return true;
        }
        if (sub.equals("opmoc") && sender instanceof Player p) {
            executor.executeOpUltimate(p);
            return true;
        }
        if (sub.equals("resetall")) {
            data.resetAllToStart();
            Bukkit.broadcast(Text.cc("&8» &#FFD32A&lRESET MOCY &8| &fWszystkie moce zostały zresetowane do punktu startu!"));
            return true;
        }
        if (sub.equals("losuj") && args.length == 1) {
            gui.assignRandomPowersToAll();
            sender.sendMessage(Text.cc("&8» &dWylosowano nowe moce wszystkim graczom!"));
            return true;
        }
        if (sub.equals("reset") && args.length == 1 && sender instanceof Player p) {
            data.resetPlayerToStart(p.getUniqueId());
            p.sendMessage(Text.cc("&8» &aZresetowano Twoje moce do punktu startu!"));
            gui.openSlotSelectGui(p, 1);
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(Text.cc("&8» &e/smpadmin <reset|resetall|set|cooldown|nocd|opmoc|losuj|info> [gracz]"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Text.cc("&8» &cGracz &f" + args[1] + " &cnie jest online."));
            return true;
        }
        UUID tu = target.getUniqueId();

        switch (sub) {
            case "reset" -> {
                data.resetPlayerToStart(tu);
                sender.sendMessage(Text.cc("&8» &aZresetowano &f" + target.getName() + " &ado punktu startu!"));
                gui.openSlotSelectGui(target, 1);
            }
            case "set" -> {
                if (args.length < 4) { sender.sendMessage(Text.cc("&8» &e/smpadmin set <gracz> <1|2> <moc>")); return true; }
                int s = parseSlot(args[2]);
                PowerType pt = PowerType.byId(args[3]);
                if (pt == null) { sender.sendMessage(Text.cc("&8» &cNieznana moc.")); return true; }
                data.setPower(tu, s, pt);
                data.setCooldownEnd(tu, s, 0L);
                sender.sendMessage(Text.cc("&8» &f" + target.getName() + " &8(#" + s + "): " + pt.getStyledName()));
            }
            case "cooldown", "cd" -> {
                data.setCooldownEnd(tu, 1, 0L);
                data.setCooldownEnd(tu, 2, 0L);
                sender.sendMessage(Text.cc("&8» &aZresetowano cooldowny: &f" + target.getName()));
            }
            case "losuj" -> {
                gui.assignRandomPowers(target);
                sender.sendMessage(Text.cc("&8» &dWylosowano nowe moce: &f" + target.getName()));
            }
            case "info" -> {
                PowerType p1 = data.getPower(tu, 1);
                PowerType p2 = data.getPower(tu, 2);
                sender.sendMessage(Text.cc("&8» &f" + target.getName()
                        + " &8| #1: " + (p1 == null ? "&8Brak" : p1.getStyledName())
                        + " &8| #2: " + (p2 == null ? "&8Brak" : p2.getStyledName())));
            }
            default -> sender.sendMessage(Text.cc("&8» &e/smpadmin <reset|resetall|set|cooldown|nocd|opmoc|losuj|info>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);

        if (cmd.equals("heephcode-smp") && args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("1", "2", "bind", "lista", "hud", "pomoc"));
            if (sender.hasPermission("heephcode.smp.admin")) { opts.add("op"); opts.add("admin"); }
            for (PowerType pt : PowerType.values()) opts.add(pt.getId());
            return filter(opts, last);
        }
        if (cmd.equals("bind") && args.length == 1) {
            List<String> opts = new ArrayList<>();
            for (BindMode m : BindMode.values()) { opts.add(String.valueOf(m.getNumber())); opts.add(m.getId()); }
            return filter(opts, last);
        }
        if (cmd.equals("authadmin")) {
            if (args.length == 1) return filter(List.of("reset", "setpass", "forcelogin", "unregister", "unlock", "info"), last);
            if (args.length == 2) return filter(onlineNames(), last);
        }
        if (cmd.equals("ac")) {
            if (args.length == 1) return filter(List.of("alerts", "info", "clear", "toggle"), last);
            if (args.length == 2 && args[0].equalsIgnoreCase("info")) return filter(onlineNames(), last);
        }
        if (cmd.equals("chat") && args.length == 1) return filter(List.of("on", "off", "clear"), last);
        if (cmd.equals("gm") && args.length == 1) return filter(List.of("0", "1", "2", "3"), last);
        if (cmd.equals("sprawdz") && args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("ustawgracz", "ustawadmin"));
            opts.addAll(onlineNames());
            return filter(opts, last);
        }
        if (cmd.equals("smpadmin")) {
            if (args.length == 1) return filter(List.of("reset", "resetall", "set", "cooldown", "nocd", "opmoc", "losuj", "info"), last);
            if (args.length == 2) return filter(onlineNames(), last);
            if (args.length == 3) return filter(List.of("1", "2"), last);
            if (args.length == 4 && args[0].equalsIgnoreCase("set")) {
                return filter(Arrays.stream(PowerType.values()).map(PowerType::getId).toList(), last);
            }
        }
        if (List.of("admin", "ban", "tempban", "banip", "kick", "mute", "unmute", "god", "fly", "heal", "feed", "freeze", "invsee", "ecsee").contains(cmd)
                && args.length == 1) {
            return filter(onlineNames(), last);
        }
        return List.of();
    }

    private List<String> onlineNames() {
        List<String> names = new ArrayList<>();
        for (Player pl : Bukkit.getOnlinePlayers()) names.add(pl.getName());
        return names;
    }

    private List<String> filter(List<String> options, String prefix) {
        List<String> out = new ArrayList<>();
        for (String o : options) {
            if (o.toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(o);
        }
        return out;
    }

    private String joinArgs(String[] args, int from) {
        if (from >= args.length) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < args.length; i++) {
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(args[i]);
        }
        return sb.toString();
    }

    private int parseSlot(String s) {
        try { return Integer.parseInt(s) == 2 ? 2 : 1; } catch (NumberFormatException e) { return 1; }
    }
}
