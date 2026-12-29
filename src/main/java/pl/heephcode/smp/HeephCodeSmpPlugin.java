package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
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
import java.util.UUID;

public class HeephCodeSmpPlugin extends JavaPlugin implements Listener, TabCompleter {
    public static final String PREFIX = "§7[§eHEEPHCODE SMP§7] §f";

    private PlayerDataManager data;
    private PowerExecutor executor;
    private SmpGuiManager gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.data = new PlayerDataManager(this);
        this.executor = new PowerExecutor(this);
        this.gui = new SmpGuiManager(this);

        Bukkit.getPluginManager().registerEvents(this, this);

        for (String cmdName : List.of("heephcode-smp", "m1", "m2", "bind", "heephmoce")) {
            var cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(this);
                cmd.setTabCompleter(this);
            }
        }

        // HUD nad hotbarem (ActionBar) co 0.5s
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!data.isHudEnabled(p.getUniqueId())) continue;
                String s1 = formatSlotHud(p, 1);
                String s2 = formatSlotHud(p, 2);
                p.sendActionBar(Component.text(s1 + "   §8|   " + s2));
            }
        }, 20L, 10L);

        // Historia pozycji co 1s (dla mocy Cofniecie Czasu)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                data.recordLocation(p.getUniqueId(), p.getLocation());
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

        getLogger().info("HeephCodeSMP v2.0.0 zostal uruchomiony! (14 mocy, GUI /heephcode-smp, 5 ukladow bindow)");
    }

    @Override
    public void onDisable() {
        if (data != null) data.save();
    }

    public PlayerDataManager getData() { return data; }
    public PowerExecutor getExecutor() { return executor; }
    public SmpGuiManager getGui() { return gui; }

    public boolean isSwitchAllowed() {
        return getConfig().getBoolean("allow-power-switch", true);
    }

    private String formatSlotHud(Player p, int slot) {
        UUID uuid = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(uuid);
        BindMode bm = data.getBindMode(uuid);
        String keyLabel = bm.getSlotShort(slot);

        if (slot > unlocked) {
            return "§7[§8🔒 Slot " + slot + "§7]";
        }
        PowerType pow = data.getPower(uuid, slot);
        if (pow == null) {
            return "§e[? /moce §7(" + keyLabel + ")§e]";
        }
        long now = System.currentTimeMillis();
        long end = data.getCooldownEnd(uuid, slot);
        if (end > now) {
            double left = (end - now) / 1000.0;
            return String.format("§7[%s%s §8(%s) §c%.1fs§7]", pow.getColor(), pow.getDisplayName(), keyLabel, left);
        }
        return "§e[" + pow.getColor() + pow.getDisplayName() + " §7(" + keyLabel + ") §a████§e]";
    }

    public void sendHelp(Player p) {
        BindMode bm = data.getBindMode(p.getUniqueId());
        p.sendMessage("§8§m----------------------------------------");
        p.sendMessage(" §e§lHEEPHCODE SMP §7▸ §fPomoc i Sterowanie");
        p.sendMessage(" §7▸ §e/heephcode-smp §8(lub /moce, /smp) §7- Otwiera GUI mocy");
        p.sendMessage(" §7▸ §e/m1 §8(/moc 1) §7- Używa mocy ze Slotu #1");
        p.sendMessage(" §7▸ §e/m2 §8(/moc 2) §7- Używa mocy ze Slotu #2");
        p.sendMessage(" §7▸ §e/moc <nazwa> §7- Używa wybranej posiadanej mocy");
        p.sendMessage(" §7▸ §e/bind §7- Otwiera wybór bindow klawiszowych");
        p.sendMessage(" §7▸ §fTwoje bindy: §a" + bm.getDisplayName()
                + " §8(§e" + bm.getSlot1Short() + " §8/ §e" + bm.getSlot2Short() + "§8)");
        p.sendMessage("§8§m----------------------------------------");
    }

    // ==================== EVENTY ====================

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID u = p.getUniqueId();
        data.recordLocation(u, p.getLocation());
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            if (data.getPower(u, 1) == null) {
                gui.openSlotSelectGui(p, 1);
            } else if (data.getUnlockedSlots(u) >= 2 && data.getPower(u, 2) == null) {
                gui.openSlotSelectGui(p, 2);
            }
        }, 20L);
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

        if (getConfig().getBoolean("nether-unlocks-slot2", true)
                && p.getWorld().getEnvironment() == World.Environment.NETHER) {
            if (data.getUnlockedSlots(p.getUniqueId()) < 2) {
                data.setUnlockedSlots(p.getUniqueId(), 2);
                p.sendMessage(PREFIX + "Odblokowałeś §eSlot #2 §fza wejście do Netheru! Wybierz drugą supermoc.");
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    if (p.isOnline()) gui.openSlotSelectGui(p, 2);
                }, 20L);
            }
        }
    }

    // Bind: F / Shift + F
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwapHand(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        BindMode mode = data.getBindMode(p.getUniqueId());
        boolean sneaking = p.isSneaking();

        switch (mode) {
            case F_DOUBLE_SHIFT -> {
                // Samo F = Slot #1; Shift + F = normalna zamiana reki!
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
            default -> {
                // SHIFT_RMB_DOUBLE_SHIFT i COMMANDS_ONLY zostawiaja F w pelni wolne
            }
        }
    }

    // Bind: Shift + Q (tylko dla klasycznego trybu)
    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (data.getBindMode(p.getUniqueId()) == BindMode.CLASSIC_SHIFT_F_Q && p.isSneaking()) {
            e.setCancelled(true);
            executor.tryUse(p, 2);
        }
    }

    // Bind: Podwojny Shift (2x szybki Shift) -> Slot #2
    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking()) return;
        Player p = e.getPlayer();
        BindMode mode = data.getBindMode(p.getUniqueId());
        if (mode != BindMode.F_DOUBLE_SHIFT && mode != BindMode.SHIFT_RMB_DOUBLE_SHIFT) return;

        long window = getConfig().getLong("double-shift-window-ms", 400L);
        if (data.registerSneakTap(p.getUniqueId(), System.currentTimeMillis(), window)) {
            executor.tryUse(p, 2);
        }
    }

    // Bind: Shift + PPM w powietrze -> Slot #1 (dla trybu SHIFT_RMB_DOUBLE_SHIFT)
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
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

    // Ochrona blokow przed nasza Kula Ognia (FIREBALL)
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
        String cmd = command.getName().toLowerCase();

        if (cmd.equals("m1")) {
            if (!(sender instanceof Player p)) return true;
            executor.tryUse(p, 1);
            return true;
        }
        if (cmd.equals("m2")) {
            if (!(sender instanceof Player p)) return true;
            executor.tryUse(p, 2);
            return true;
        }
        if (cmd.equals("bind")) {
            if (!(sender instanceof Player p)) return true;
            if (args.length == 0) {
                gui.openBindsGui(p);
                return true;
            }
            BindMode picked = BindMode.byIdOrNumber(args[0]);
            if (picked == null) {
                p.sendMessage(PREFIX + "Nieznany tryb! Użyj §e/bind §flub §e/bind <1-5>");
                return true;
            }
            data.setBindMode(p.getUniqueId(), picked);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            p.sendMessage(PREFIX + "Ustawiono bindy: §a" + picked.getDisplayName() + " §8(" + picked.getSummary() + ")");
            return true;
        }

        if (cmd.equals("heephcode-smp")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage(PREFIX + "Komenda dostępna tylko dla gracza.");
                return true;
            }
            if (args.length == 0) {
                gui.openMainMenu(p);
                return true;
            }
            String sub = args[0].toLowerCase();
            switch (sub) {
                case "1" -> executor.tryUse(p, 1);
                case "2" -> executor.tryUse(p, 2);
                case "bind", "bindy" -> gui.openBindsGui(p);
                case "lista", "moce", "katalog" -> gui.openCatalogGui(p);
                case "pomoc", "help" -> sendHelp(p);
                case "hud" -> {
                    boolean next = !data.isHudEnabled(p.getUniqueId());
                    data.setHudEnabled(p.getUniqueId(), next);
                    if (!next) p.sendActionBar(Component.empty());
                    p.sendMessage(PREFIX + "HUD nad paskiem: " + (next ? "§aWŁĄCZONY" : "§cWYŁĄCZONY"));
                }
                default -> {
                    PowerType byName = PowerType.byId(sub);
                    if (byName != null) {
                        executor.tryUseByPower(p, byName);
                    } else {
                        gui.openMainMenu(p);
                    }
                }
            }
            return true;
        }

        if (cmd.equals("heephmoce")) {
            if (!sender.hasPermission("heephcode.smp.admin")) {
                sender.sendMessage(PREFIX + "Ta komenda jest tylko dla admina!");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(PREFIX + "Użycie: §e/heephmoce <reset|set|unlock|cooldown|info> <gracz> [slot/ile] [moc]");
                return true;
            }
            String sub = args[0].toLowerCase();
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(PREFIX + "Gracz §e" + args[1] + " §fmusi być online!");
                return true;
            }
            UUID tu = target.getUniqueId();

            switch (sub) {
                case "reset" -> {
                    if (args.length >= 3) {
                        int s = parseSlot(args[2]);
                        data.setPower(tu, s, null);
                        data.setCooldownEnd(tu, s, 0L);
                        sender.sendMessage(PREFIX + "Wyczyszczono Slot #" + s + " dla §e" + target.getName());
                        target.sendMessage(PREFIX + "Admin zresetował Twój Slot #" + s + ". Wybierz nową moc!");
                        gui.openSlotSelectGui(target, s);
                    } else {
                        data.setPower(tu, 1, null);
                        data.setPower(tu, 2, null);
                        data.setCooldownEnd(tu, 1, 0L);
                        data.setCooldownEnd(tu, 2, 0L);
                        sender.sendMessage(PREFIX + "Zresetowano wszystkie moce gracza §e" + target.getName());
                        target.sendMessage(PREFIX + "Admin zresetował Twoje supermoce!");
                        gui.openSlotSelectGui(target, 1);
                    }
                }
                case "set" -> {
                    if (args.length < 4) {
                        sender.sendMessage(PREFIX + "Użycie: §e/heephmoce set <gracz> <1|2> <moc>");
                        return true;
                    }
                    int s = parseSlot(args[2]);
                    PowerType pt = PowerType.byId(args[3]);
                    if (pt == null) {
                        sender.sendMessage(PREFIX + "Nieznana moc! Dostępne: §e" + allPowerIds());
                        return true;
                    }
                    if (data.getUnlockedSlots(tu) < s) data.setUnlockedSlots(tu, s);
                    data.setPower(tu, s, pt);
                    data.setCooldownEnd(tu, s, 0L);
                    sender.sendMessage(PREFIX + "Ustawiono " + pt.getColor() + pt.getDisplayName()
                            + " §fna slocie #" + s + " dla §e" + target.getName());
                }
                case "unlock" -> {
                    int n = (args.length >= 3) ? parseSlot(args[2]) : 2;
                    data.setUnlockedSlots(tu, n);
                    sender.sendMessage(PREFIX + "Gracz §e" + target.getName() + " §fma teraz odblokowanych slotów: §e" + n);
                }
                case "cooldown", "cd" -> {
                    data.setCooldownEnd(tu, 1, 0L);
                    data.setCooldownEnd(tu, 2, 0L);
                    sender.sendMessage(PREFIX + "Zresetowano cooldowny gracza §e" + target.getName());
                }
                case "info" -> {
                    PowerType p1 = data.getPower(tu, 1);
                    PowerType p2 = data.getPower(tu, 2);
                    BindMode bm = data.getBindMode(tu);
                    sender.sendMessage(PREFIX + "Gracz §e" + target.getName()
                            + " §7| §fSloty: §e" + data.getUnlockedSlots(tu) + "/2"
                            + " §7• #1: §f" + (p1 == null ? "Brak" : p1.getDisplayName())
                            + " §7• #2: §f" + (p2 == null ? "Brak" : p2.getDisplayName())
                            + " §7• Bind: §a" + bm.getDisplayName());
                }
                default -> sender.sendMessage(PREFIX + "Użycie: §e/heephmoce <reset|set|unlock|cooldown|info> <gracz>");
            }
            return true;
        }
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase();
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase();

        if (cmd.equals("heephcode-smp") && args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("1", "2", "bind", "lista", "hud", "pomoc"));
            for (PowerType pt : PowerType.values()) opts.add(pt.getId());
            return filter(opts, last);
        }
        if (cmd.equals("bind") && args.length == 1) {
            List<String> opts = new ArrayList<>();
            for (BindMode m : BindMode.values()) {
                opts.add(String.valueOf(m.getNumber()));
                opts.add(m.getId());
            }
            return filter(opts, last);
        }
        if (cmd.equals("heephmoce")) {
            if (args.length == 1) return filter(List.of("reset", "set", "unlock", "cooldown", "info"), last);
            if (args.length == 2) {
                List<String> names = new ArrayList<>();
                for (Player pl : Bukkit.getOnlinePlayers()) names.add(pl.getName());
                return filter(names, last);
            }
            if (args.length == 3) return filter(List.of("1", "2"), last);
            if (args.length == 4 && args[0].equalsIgnoreCase("set")) {
                List<String> ids = Arrays.stream(PowerType.values()).map(PowerType::getId).toList();
                return filter(ids, last);
            }
        }
        return List.of();
    }

    private List<String> filter(List<String> options, String prefix) {
        List<String> out = new ArrayList<>();
        for (String o : options) {
            if (o.toLowerCase().startsWith(prefix)) out.add(o);
        }
        return out;
    }

    private String allPowerIds() {
        StringBuilder sb = new StringBuilder();
        for (PowerType pt : PowerType.values()) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(pt.getId());
        }
        return sb.toString();
    }

    private int parseSlot(String s) {
        try {
            int val = Integer.parseInt(s);
            return (val == 2) ? 2 : 1;
        } catch (NumberFormatException e) {
            return 1;
        }
    }
}
