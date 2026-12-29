package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

public class HeephCodeSmpPlugin extends JavaPlugin implements Listener {
    private static final String PREFIX = "§7[§eHEEPHCODE§7] §f";
    private static final String GUI_TITLE_PREFIX = "§eHEEPHCODE §7▸ §fWybor Mocy #";

    private PlayerDataManager data;
    private PowerExecutor executor;

    @Override
    public void onEnable() {
        this.data = new PlayerDataManager(this);
        this.executor = new PowerExecutor(this);

        Bukkit.getPluginManager().registerEvents(this, this);

        // HUD nad hotbarem (Action Bar) odswiezany co 0.5s
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                String s1 = formatSlotHud(p, 1);
                String s2 = formatSlotHud(p, 2);
                p.sendActionBar(Component.text(s1 + "   §7|   " + s2));
            }
        }, 20L, 10L);

        getLogger().info("HeephCodeSMP v1.0.0 zostal uruchomiony!");
    }

    @Override
    public void onDisable() {
        if (data != null) data.save();
    }

    public PlayerDataManager getData() {
        return data;
    }

    private String formatSlotHud(Player p, int slot) {
        UUID uuid = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(uuid);
        if (slot > unlocked) {
            return "§7[§8🔒 Slot " + slot + "§7]";
        }
        PowerType pow = data.getPower(uuid, slot);
        if (pow == null) {
            return "§e[? Wybierz /moce]";
        }
        long now = System.currentTimeMillis();
        long end = data.getCooldownEnd(uuid, slot);
        if (end > now) {
            double left = (end - now) / 1000.0;
            return String.format("§7[§f%s §c%.1fs§7]", pow.getDisplayName(), left);
        }
        return "§e[§f" + pow.getDisplayName() + " §a████§e]";
    }

    public void openPowerGui(Player player, int slot) {
        Inventory inv = Bukkit.createInventory(null, 27, Component.text(GUI_TITLE_PREFIX + slot));

        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta gm = glass.getItemMeta();
        gm.displayName(Component.text(" "));
        glass.setItemMeta(gm);
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, glass);
        }

        int[] slots = {10, 11, 12, 14, 15, 16};
        PowerType[] powers = PowerType.values();
        for (int i = 0; i < powers.length && i < slots.length; i++) {
            PowerType pt = powers[i];
            ItemStack item = new ItemStack(pt.getIcon());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text("§e§l" + pt.getDisplayName()));
            meta.lore(List.of(
                    Component.text("§7" + pt.getDescription()),
                    Component.text("§7Cooldown: §e" + pt.getCooldownSeconds() + "s"),
                    Component.text("§fKliknij, aby wybrac na stale")
            ));
            item.setItemMeta(meta);
            inv.setItem(slots[i], item);
        }

        data.setOpenGuiSlot(player.getUniqueId(), slot);
        player.openInventory(inv);
    }

    // ---------------- EVENTY ----------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID u = p.getUniqueId();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            if (data.getPower(u, 1) == null) {
                openPowerGui(p, 1);
            } else if (data.getUnlockedSlots(u) >= 2 && data.getPower(u, 2) == null) {
                openPowerGui(p, 2);
            }
        }, 20L);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld().getEnvironment() == World.Environment.NETHER) {
            if (data.getUnlockedSlots(p.getUniqueId()) < 2) {
                data.setUnlockedSlots(p.getUniqueId(), 2);
                p.sendMessage(PREFIX + "Odblokowales §eSlot #2 §fza wejscie do Netheru! Wybierz druga supermoc.");
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
                Bukkit.getScheduler().runTaskLater(this, () -> {
                    if (p.isOnline()) openPowerGui(p, 2);
                }, 20L);
            }
        }
    }

    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent e) {
        if (e.getPlayer().isSneaking()) {
            e.setCancelled(true);
            executor.tryUse(e.getPlayer(), 1);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (e.getPlayer().isSneaking()) {
            e.setCancelled(true);
            executor.tryUse(e.getPlayer(), 2);
        }
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            if (data.hasFallImmunity(p.getUniqueId())) {
                e.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Integer targetSlot = data.getOpenGuiSlot(p.getUniqueId());
        if (targetSlot == null) return;

        e.setCancelled(true);
        if (data.getPower(p.getUniqueId(), targetSlot) != null) {
            p.closeInventory();
            p.sendMessage(PREFIX + "Ten slot jest juz zajety! Zmiana tylko przez admina.");
            return;
        }

        PowerType pick = switch (e.getRawSlot()) {
            case 10 -> PowerType.DASH;
            case 11 -> PowerType.BLINK;
            case 12 -> PowerType.SHOCKWAVE;
            case 14 -> PowerType.FROST;
            case 15 -> PowerType.BLOOD;
            case 16 -> PowerType.AEGIS;
            default -> null;
        };
        if (pick == null) return;

        if (data.hasPower(p.getUniqueId(), pick)) {
            p.sendMessage(PREFIX + "Masz juz te moc w innym slocie! Wybierz inna.");
            return;
        }

        data.setPower(p.getUniqueId(), targetSlot, pick);
        data.setOpenGuiSlot(p.getUniqueId(), null);
        p.closeInventory();
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
        p.sendMessage(PREFIX + "Wybrales na stale: §e" + pick.getDisplayName() + " §7(Slot #" + targetSlot + ")");
        if (targetSlot == 1) {
            p.sendMessage("§7▸ §fUzywaj pod §eShift + F §7(lub §e/moc1§7)");
        } else {
            p.sendMessage("§7▸ §fUzywaj pod §eShift + Q §7(lub §e/moc2§7)");
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        data.setOpenGuiSlot(e.getPlayer().getUniqueId(), null);
    }

    // ---------------- KOMENDY ----------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase();

        if (cmd.equals("moc1") && sender instanceof Player p) {
            executor.tryUse(p, 1);
            return true;
        }
        if (cmd.equals("moc2") && sender instanceof Player p) {
            executor.tryUse(p, 2);
            return true;
        }
        if (cmd.equals("moce") && sender instanceof Player p) {
            UUID u = p.getUniqueId();
            int unlocked = data.getUnlockedSlots(u);
            if (data.getPower(u, 1) == null) {
                openPowerGui(p, 1);
                return true;
            }
            if (unlocked >= 2 && data.getPower(u, 2) == null) {
                openPowerGui(p, 2);
                return true;
            }
            PowerType p1 = data.getPower(u, 1);
            PowerType p2 = data.getPower(u, 2);
            p.sendMessage(PREFIX + "Wszystkie odblokowane sloty sa juz zajete (zmiana tylko przez admina).");
            p.sendMessage("§7▸ §fSlot 1 §7(§eShift+F§7 / §e/moc1§7): §e" + (p1 == null ? "Brak" : p1.getDisplayName()));
            p.sendMessage("§7▸ §fSlot 2 §7(§eShift+Q§7 / §e/moc2§7): §e" + (unlocked < 2 ? "§8Zablokowany (wejdz do Netheru)" : (p2 == null ? "Brak" : p2.getDisplayName())));
            return true;
        }

        if (cmd.equals("heephmoce")) {
            if (!sender.hasPermission("heephcode.smp.admin")) {
                sender.sendMessage(PREFIX + "Ta komenda jest tylko dla admina!");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(PREFIX + "Uzycie: §e/heephmoce <reset|set|unlock|info> <gracz> [slot/ile] [moc]");
                return true;
            }
            String sub = args[0].toLowerCase();
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(PREFIX + "Gracz §e" + args[1] + " §fmusi byc online!");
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
                        target.sendMessage(PREFIX + "Admin zresetowal Twoj Slot #" + s + ". Wybierz nowa moc!");
                        openPowerGui(target, s);
                    } else {
                        data.setPower(tu, 1, null);
                        data.setPower(tu, 2, null);
                        data.setCooldownEnd(tu, 1, 0L);
                        data.setCooldownEnd(tu, 2, 0L);
                        sender.sendMessage(PREFIX + "Zresetowano wszystkie moce gracza §e" + target.getName());
                        target.sendMessage(PREFIX + "Admin zresetowal Twoje supermoce!");
                        openPowerGui(target, 1);
                    }
                }
                case "set" -> {
                    if (args.length < 4) {
                        sender.sendMessage(PREFIX + "Uzycie: §e/heephmoce set <gracz> <1|2> <dash|blink|shockwave|frost|blood|aegis>");
                        return true;
                    }
                    int s = parseSlot(args[2]);
                    PowerType pt = PowerType.byId(args[3]);
                    if (pt == null) {
                        sender.sendMessage(PREFIX + "Nieznana moc! Dostepne: §edash, blink, shockwave, frost, blood, aegis");
                        return true;
                    }
                    if (data.getUnlockedSlots(tu) < s) data.setUnlockedSlots(tu, s);
                    data.setPower(tu, s, pt);
                    data.setCooldownEnd(tu, s, 0L);
                    sender.sendMessage(PREFIX + "Ustawiono §e" + pt.getDisplayName() + " §fna slocie #" + s + " dla §e" + target.getName());
                }
                case "unlock" -> {
                    int n = (args.length >= 3) ? parseSlot(args[2]) : 2;
                    data.setUnlockedSlots(tu, n);
                    sender.sendMessage(PREFIX + "Gracz §e" + target.getName() + " §fma teraz odblokowanych slotow: §e" + n);
                }
                case "info" -> {
                    PowerType p1 = data.getPower(tu, 1);
                    PowerType p2 = data.getPower(tu, 2);
                    sender.sendMessage(PREFIX + "Gracz §e" + target.getName()
                            + " §7| §fSloty: §e" + data.getUnlockedSlots(tu) + "/2"
                            + " §7• #1: §f" + (p1 == null ? "Brak" : p1.getDisplayName())
                            + " §7• #2: §f" + (p2 == null ? "Brak" : p2.getDisplayName()));
                }
                default -> sender.sendMessage(PREFIX + "Uzycie: §e/heephmoce <reset|set|unlock|info> <gracz>");
            }
            return true;
        }
        return false;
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
