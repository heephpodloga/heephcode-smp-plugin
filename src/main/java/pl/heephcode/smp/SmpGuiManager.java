package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class SmpGuiManager {

    public enum MenuType {
        MAIN,
        CATALOG,
        SELECT_SLOT_1,
        SELECT_SLOT_2,
        BINDS,
        OP_PANEL,
        OP_PLAYERS
    }

    public static class SmpHolder implements InventoryHolder {
        private final MenuType type;
        private final Map<Integer, UUID> playerSlots = new HashMap<>();
        private Inventory inventory;

        public SmpHolder(MenuType type) {
            this.type = type;
        }

        public MenuType getType() { return type; }
        public Map<Integer, UUID> getPlayerSlots() { return playerSlots; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    private static final int[] POWER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private static final int[] BIND_SLOTS = {10, 11, 12, 14, 16};

    private final HeephCodeSmpPlugin plugin;

    public SmpGuiManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
    }

    // ==================== MENU GLOWNE (/heephcode-smp, /moce) ====================
    public void openMainMenu(Player p) {
        SmpHolder holder = new SmpHolder(MenuType.MAIN);
        Inventory inv = Bukkit.createInventory(holder, 45, Text.cc("&#FFD32A&l✦ HEEPHCODE SMP &8▸ &fMoce"));
        holder.setInventory(inv);

        fillBorder(inv, 45);

        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        BindMode bind = data.getBindMode(u);
        boolean canSwitch = plugin.isSwitchAllowed();

        // Slot 11: Moc #1
        inv.setItem(11, buildSlotButton(data.getPower(u, 1), 1, bind, canSwitch));

        // Slot 13: Wszystkie Moce (21)
        inv.setItem(13, makeItem(Material.ENCHANTED_BOOK, "&#FFD32A&l✦ Wszystkie Moce &8(21)", true,
                "&7Wybierz dowolne 2 moce z &e21 dostępnych&7.",
                "",
                "&e▸ Kliknij, aby otworzyć listę"));

        // Slot 15: Moc #2
        inv.setItem(15, buildSlotButton(data.getPower(u, 2), 2, bind, canSwitch));

        // Slot 29: Bindy
        inv.setItem(29, makeItem(bind.getIcon(), "&#7DF9FF&l⌨ Bindy &8(/bind)", false,
                "&7Układ: &f" + bind.getDisplayName(),
                "&7Slot #1: &e" + bind.getSlot1Short() + " &8• &7Slot #2: &e" + bind.getSlot2Short(),
                "",
                "&e▸ Kliknij, aby zmienić"));

        // Slot 31: HUD
        boolean hud = data.isHudEnabled(u);
        inv.setItem(31, makeItem(hud ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                "&f&lHUD: " + (hud ? "&aWŁĄCZONY" : "&cWYŁĄCZONY"), false,
                "&7Pokazuje moc i czas odnowienia.",
                "",
                "&e▸ Kliknij, aby przełączyć"));

        // Slot 33: Panel OP (tylko dla OP) albo Komendy (dla gracza)
        if (p.hasPermission("heephcode.smp.admin")) {
            inv.setItem(33, makeItem(Material.NETHER_STAR, "&#FFD32A&l👑 Panel OP &8(/smpadmin)", true,
                    "&7Tryb bez cooldownu, moc OP,",
                    "&7losowanie mocy i zarządzanie graczami.",
                    "",
                    "&e▸ Kliknij, aby otworzyć Panel OP"));
        } else {
            inv.setItem(33, makeItem(Material.PAPER, "&f&lKomendy", false,
                    "&e/moce &8- &7To menu",
                    "&e/m1 &7/ &e/m2 &8- &7Użycie mocy",
                    "&e/bind &8- &7Zmiana bindow"));
        }

        // Slot 40: Zamknij
        inv.setItem(40, makeItem(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij", false));

        p.openInventory(inv);
    }

    private ItemStack buildSlotButton(PowerType pow, int slot, BindMode bind, boolean canSwitch) {
        String key = bind.getSlotShort(slot);
        if (pow == null) {
            return makeItem(Material.LIME_DYE, "&a&lSlot #" + slot + " &8▸ &fWybierz Moc", true,
                    "&7Bind: &e" + key + " &8• &7Komenda: &e/m" + slot,
                    "",
                    "&e▸ Kliknij, aby wybrać");
        }
        List<String> lore = new ArrayList<>();
        lore.add("&7" + pow.getDescription());
        lore.add("&7Odnowienie: &e" + pow.getCooldownSeconds() + "s &8• &7Bind: &e" + key);
        lore.add("");
        lore.add("&a▸ LPM: &fUżyj mocy");
        if (canSwitch) lore.add("&e▸ PPM: &fZmień moc");
        return makeItem(pow.getIcon(), "&7Slot #" + slot + " &8▸ " + pow.getStyledName(), true, lore);
    }

    // ==================== KATALOG / WYBOR MOCY (21 MOCY, 54 SLOTY) ====================
    public void openCatalogGui(Player p) {
        openPowerList(p, MenuType.CATALOG, "&#FFD32A&l✦ HEEPHCODE SMP &8▸ &fWszystkie Moce (21)");
    }

    public void openSlotSelectGui(Player p, int slot) {
        MenuType type = (slot == 2) ? MenuType.SELECT_SLOT_2 : MenuType.SELECT_SLOT_1;
        openPowerList(p, type, "&#FFD32A&l✦ Wybierz Moc #" + slot);
    }

    private void openPowerList(Player p, MenuType menuType, String title) {
        SmpHolder holder = new SmpHolder(menuType);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc(title));
        holder.setInventory(inv);

        fillBorder(inv, 54);

        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        PowerType eq1 = data.getPower(u, 1);
        PowerType eq2 = data.getPower(u, 2);
        boolean canSwitch = plugin.isSwitchAllowed();

        PowerType[] powers = PowerType.values();
        for (int i = 0; i < powers.length && i < POWER_SLOTS.length; i++) {
            PowerType pt = powers[i];
            boolean in1 = (pt == eq1);
            boolean in2 = (pt == eq2);
            boolean equipped = in1 || in2;

            List<String> lore = new ArrayList<>();
            lore.add("&8" + pt.getCategory() + " • Odnowienie: &e" + pt.getCooldownSeconds() + "s");
            lore.add("&7" + pt.getDescription());
            lore.add("");

            if (in1) lore.add("&a✔ Slot #1");
            else if (in2) lore.add("&a✔ Slot #2");

            if (menuType == MenuType.CATALOG) {
                if (!in1 && (eq1 == null || canSwitch)) lore.add("&e▸ LPM: &fUstaw na Slot #1");
                if (!in2 && (eq2 == null || canSwitch)) lore.add("&b▸ PPM: &fUstaw na Slot #2");
            } else {
                int target = (menuType == MenuType.SELECT_SLOT_2) ? 2 : 1;
                if (!equipped) lore.add("&a▸ Kliknij, aby ustawić (#" + target + ")");
            }

            String name = pt.getStyledName() + (equipped ? " &a✔" : "");
            inv.setItem(POWER_SLOTS[i], makeItem(pt.getIcon(), name, equipped, lore));
        }

        inv.setItem(45, makeItem(Material.ARROW, "&e&l◀ Powrót", false));
        inv.setItem(49, makeItem(Material.COMPARATOR, "&#7DF9FF&l⌨ Bindy", false,
                "&7Aktualny: &f" + data.getBindMode(u).getDisplayName()));
        inv.setItem(53, makeItem(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij", false));

        p.openInventory(inv);
    }

    // ==================== GUI BINDOW (27 SLOTOW) ====================
    public void openBindsGui(Player p) {
        SmpHolder holder = new SmpHolder(MenuType.BINDS);
        Inventory inv = Bukkit.createInventory(holder, 27, Text.cc("&#7DF9FF&l⌨ HEEPHCODE SMP &8▸ &fBindy"));
        holder.setInventory(inv);

        fillBorder(inv, 27);

        BindMode current = plugin.getData().getBindMode(p.getUniqueId());
        BindMode[] modes = BindMode.values();
        for (int i = 0; i < modes.length && i < BIND_SLOTS.length; i++) {
            BindMode m = modes[i];
            boolean active = (m == current);
            List<String> lore = new ArrayList<>();
            lore.add("&f" + m.getSummary());
            lore.add("&7" + m.getNote());
            lore.add("");
            lore.add(active ? "&a✔ AKTYWNY" : "&e▸ Kliknij, aby wybrać");

            String title = (active ? "&a&l" : "&e&l") + "#" + m.getNumber() + " " + m.getDisplayName();
            inv.setItem(BIND_SLOTS[i], makeItem(m.getIcon(), title, active, lore));
        }

        inv.setItem(22, makeItem(Material.ARROW, "&e&l◀ Powrót", false));
        p.openInventory(inv);
    }

    // ==================== PANEL OP (/smpadmin) ====================
    public void openOpPanel(Player p) {
        if (!p.hasPermission("heephcode.smp.admin")) return;
        SmpHolder holder = new SmpHolder(MenuType.OP_PANEL);
        Inventory inv = Bukkit.createInventory(holder, 45, Text.cc("&#FFD32A&l👑 PANEL OP &8▸ &fHeephCode SMP"));
        holder.setInventory(inv);

        fillBorder(inv, 45);

        boolean noCd = plugin.getData().isOpNoCooldown(p.getUniqueId());
        boolean blockEm = plugin.isElytraMaceBlocked();
        boolean canSwitch = plugin.isSwitchAllowed();

        // Slot 10: Tryb bez cooldownu dla OP
        inv.setItem(10, makeItem(noCd ? Material.LIME_DYE : Material.GRAY_DYE,
                "&#FFD32A&l⚡ Brak Cooldownu (OP): " + (noCd ? "&aWŁĄCZONY" : "&cWYŁĄCZONY"), noCd,
                "&7Używaj wszystkich swoich mocy",
                "&7bez czekania na odnowienie (0s).",
                "",
                "&e▸ Kliknij, aby przełączyć"));

        // Slot 12: Ekskluzywna moc OP - Sad Ostateczny
        inv.setItem(12, makeItem(Material.NETHER_STAR, "&#FF4757&l👑 Sąd Ostateczny &8(/opmoc)", true,
                "&7Ekskluzywna moc tylko dla OP!",
                "&7Krąg 8 piorunów + fala 10 obr. (10m).",
                "",
                "&e▸ Kliknij, aby użyć teraz"));

        // Slot 14: Blokada Elytra + Mace
        inv.setItem(14, makeItem(Material.MACE, "&#7DF9FF&l🛡 Blokada Elytra + Mace: " + (blockEm ? "&aWŁĄCZONA" : "&cWYŁĄCZONA"), blockEm,
                "&7Elytra osobno działa normalnie.",
                "&7Mace osobno działa normalnie.",
                "&7Łączenie ich razem jest zablokowane.",
                "",
                "&e▸ Kliknij, aby przełączyć"));

        // Slot 16: Swobodna zmiana mocy
        inv.setItem(16, makeItem(Material.BOOK, "&f&lZmiana Mocy w GUI: " + (canSwitch ? "&aWŁĄCZONA" : "&cWYŁĄCZONA"), canSwitch,
                "&7Czy gracze mogą sami zmieniać moce.",
                "",
                "&e▸ Kliknij, aby przełączyć"));

        // Slot 29: Globalny reset cooldownow
        inv.setItem(29, makeItem(Material.CLOCK, "&a&l↻ Reset Cooldownów (Wszyscy)", false,
                "&7Zeruje czas odnowienia każdemu online.",
                "",
                "&e▸ Kliknij, aby zresetować"));

        // Slot 31: Zarzadzanie graczami online
        inv.setItem(31, makeItem(Material.PLAYER_HEAD, "&#FFD32A&l👥 Gracze Online &8(" + Bukkit.getOnlinePlayers().size() + ")", false,
                "&7Podgląd mocy graczy, reset i losowanie.",
                "",
                "&e▸ Kliknij, aby otworzyć listę"));

        // Slot 33: Losuj moce dla wszystkich (Event Roll)
        inv.setItem(33, makeItem(Material.ENDER_CHEST, "&#FF9FF3&l🎲 Losuj Moce Wszystkim", true,
                "&7Losuje każdemu graczowi online",
                "&7po 2 losowe moce (super na eventy!).",
                "",
                "&e▸ Kliknij, aby wylosować"));

        inv.setItem(40, makeItem(Material.ARROW, "&e&l◀ Powrót", false));
        p.openInventory(inv);
    }

    // ==================== OP LISTA GRACZY ONLINE ====================
    public void openOpPlayersGui(Player p) {
        if (!p.hasPermission("heephcode.smp.admin")) return;
        SmpHolder holder = new SmpHolder(MenuType.OP_PLAYERS);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FFD32A&l👑 PANEL OP &8▸ &fGracze Online"));
        holder.setInventory(inv);

        fillBorder(inv, 54);

        PlayerDataManager data = plugin.getData();
        int idx = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (idx >= 28) break;
            int row = 1 + (idx / 7);
            int col = 1 + (idx % 7);
            int guiSlot = row * 9 + col;

            PowerType p1 = data.getPower(target.getUniqueId(), 1);
            PowerType p2 = data.getPower(target.getUniqueId(), 2);

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(target);
                sm.displayName(Text.cc("&e&l" + target.getName()));
                sm.lore(List.of(
                        Text.cc("&7Slot #1: " + (p1 == null ? "&8Brak" : p1.getStyledName())),
                        Text.cc("&7Slot #2: " + (p2 == null ? "&8Brak" : p2.getStyledName())),
                        Text.cc(""),
                        Text.cc("&a▸ LPM: &fReset cooldownów"),
                        Text.cc("&c▸ PPM: &fWyczyść moce"),
                        Text.cc("&d▸ Shift+LPM: &fWylosuj 2 losowe moce")
                ));
                head.setItemMeta(sm);
            }
            inv.setItem(guiSlot, head);
            holder.getPlayerSlots().put(guiSlot, target.getUniqueId());
            idx++;
        }

        inv.setItem(49, makeItem(Material.ARROW, "&e&l◀ Powrót do Panelu OP", false));
        p.openInventory(inv);
    }

    // ==================== OBSLUGA KLIKNIEC ====================
    public void handleClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getInventory().getHolder() instanceof SmpHolder holder)) return;

        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;

        int slot = e.getSlot();
        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();

        switch (holder.getType()) {
            case MAIN -> {
                if (slot == 11) {
                    handleMainSlotClick(p, 1, e.isRightClick());
                } else if (slot == 13) {
                    clickSound(p);
                    openCatalogGui(p);
                } else if (slot == 15) {
                    handleMainSlotClick(p, 2, e.isRightClick());
                } else if (slot == 29) {
                    clickSound(p);
                    openBindsGui(p);
                } else if (slot == 31) {
                    boolean next = !data.isHudEnabled(u);
                    data.setHudEnabled(u, next);
                    clickSound(p);
                    if (!next) p.sendActionBar(Component.empty());
                    openMainMenu(p);
                } else if (slot == 33) {
                    if (p.hasPermission("heephcode.smp.admin")) {
                        clickSound(p);
                        openOpPanel(p);
                    } else {
                        p.closeInventory();
                        plugin.sendHelp(p);
                    }
                } else if (slot == 40) {
                    p.closeInventory();
                }
            }

            case CATALOG, SELECT_SLOT_1, SELECT_SLOT_2 -> {
                if (slot == 45) { clickSound(p); openMainMenu(p); return; }
                if (slot == 49) { clickSound(p); openBindsGui(p); return; }
                if (slot == 53) { p.closeInventory(); return; }

                PowerType picked = powerAtSlot(slot);
                if (picked == null) return;

                int targetSlot = switch (holder.getType()) {
                    case SELECT_SLOT_1 -> 1;
                    case SELECT_SLOT_2 -> 2;
                    default -> e.isRightClick() ? 2 : 1;
                };

                PowerType existing = data.getPower(u, targetSlot);
                if (existing != null && !plugin.isSwitchAllowed()) {
                    p.sendMessage(Text.cc("&8» &cZmiana mocy jest wyłączona."));
                    noSound(p);
                    return;
                }

                int otherSlot = (targetSlot == 1) ? 2 : 1;
                if (data.getPower(u, otherSlot) == picked) {
                    p.sendMessage(Text.cc("&8» &cMasz już tę moc na Slocie #" + otherSlot + "."));
                    noSound(p);
                    return;
                }

                data.setPower(u, targetSlot, picked);
                data.setCooldownEnd(u, targetSlot, 0L);
                BindMode bm = data.getBindMode(u);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                p.sendMessage(Text.cc("&8» &fSlot #" + targetSlot + ": " + picked.getStyledName()
                        + " &8(" + bm.getSlotShort(targetSlot) + " • " + picked.getCooldownSeconds() + "s)"));

                if (holder.getType() == MenuType.CATALOG) openCatalogGui(p);
                else openMainMenu(p);
            }

            case BINDS -> {
                if (slot == 22) { clickSound(p); openMainMenu(p); return; }
                BindMode picked = bindAtSlot(slot);
                if (picked == null) return;
                data.setBindMode(u, picked);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                p.sendMessage(Text.cc("&8» &fBindy: &a" + picked.getDisplayName()
                        + " &8(" + picked.getSlot1Short() + " / " + picked.getSlot2Short() + ")"));
                openBindsGui(p);
            }

            case OP_PANEL -> {
                if (!p.hasPermission("heephcode.smp.admin")) { p.closeInventory(); return; }
                if (slot == 40) { clickSound(p); openMainMenu(p); return; }
                if (slot == 10) {
                    boolean nowOn = data.toggleOpNoCooldown(u);
                    clickSound(p);
                    p.sendMessage(Text.cc("&8» &eBrak Cooldownu (OP): " + (nowOn ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
                    openOpPanel(p);
                } else if (slot == 12) {
                    p.closeInventory();
                    plugin.getExecutor().executeOpUltimate(p);
                } else if (slot == 14) {
                    boolean next = !plugin.isElytraMaceBlocked();
                    plugin.getConfig().set("block-elytra-mace", next);
                    plugin.saveConfig();
                    clickSound(p);
                    p.sendMessage(Text.cc("&8» &eBlokada Elytra + Mace: " + (next ? "&aWŁĄCZONA" : "&cWYŁĄCZONA")));
                    openOpPanel(p);
                } else if (slot == 16) {
                    boolean next = !plugin.isSwitchAllowed();
                    plugin.getConfig().set("allow-power-switch", next);
                    plugin.saveConfig();
                    clickSound(p);
                    p.sendMessage(Text.cc("&8» &eZmiana mocy w GUI: " + (next ? "&aWŁĄCZONA" : "&cWYŁĄCZONA")));
                    openOpPanel(p);
                } else if (slot == 29) {
                    data.resetAllCooldowns();
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
                    p.sendMessage(Text.cc("&8» &aZresetowano cooldowny wszystkim graczom!"));
                    openOpPanel(p);
                } else if (slot == 31) {
                    clickSound(p);
                    openOpPlayersGui(p);
                } else if (slot == 33) {
                    assignRandomPowersToAll();
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
                    p.sendMessage(Text.cc("&8» &dWylosowano 2 losowe moce wszystkim graczom online!"));
                    openOpPanel(p);
                }
            }

            case OP_PLAYERS -> {
                if (!p.hasPermission("heephcode.smp.admin")) { p.closeInventory(); return; }
                if (slot == 49) { clickSound(p); openOpPanel(p); return; }
                UUID targetId = holder.getPlayerSlots().get(slot);
                if (targetId == null) return;
                Player target = Bukkit.getPlayer(targetId);
                if (target == null) { openOpPlayersGui(p); return; }

                if (e.isShiftClick()) {
                    assignRandomPowers(target);
                    p.sendMessage(Text.cc("&8» &dWylosowano nowe moce dla &f" + target.getName()));
                } else if (e.isRightClick()) {
                    data.setPower(targetId, 1, null);
                    data.setPower(targetId, 2, null);
                    data.setCooldownEnd(targetId, 1, 0L);
                    data.setCooldownEnd(targetId, 2, 0L);
                    p.sendMessage(Text.cc("&8» &cWyczyszczono moce gracza &f" + target.getName()));
                } else {
                    data.setCooldownEnd(targetId, 1, 0L);
                    data.setCooldownEnd(targetId, 2, 0L);
                    p.sendMessage(Text.cc("&8» &aZresetowano cooldowny gracza &f" + target.getName()));
                }
                clickSound(p);
                openOpPlayersGui(p);
            }
        }
    }

    private void handleMainSlotClick(Player p, int slotNum, boolean rightClick) {
        PowerType current = plugin.getData().getPower(p.getUniqueId(), slotNum);
        if (current == null || (rightClick && plugin.isSwitchAllowed())) {
            clickSound(p);
            openSlotSelectGui(p, slotNum);
        } else if (rightClick) {
            p.sendMessage(Text.cc("&8» &cZmiana mocy jest wyłączona."));
            noSound(p);
        } else {
            p.closeInventory();
            plugin.getExecutor().tryUse(p, slotNum);
        }
    }

    public void assignRandomPowersToAll() {
        for (Player target : Bukkit.getOnlinePlayers()) {
            assignRandomPowers(target);
        }
    }

    public void assignRandomPowers(Player target) {
        List<PowerType> pool = new ArrayList<>(List.of(PowerType.values()));
        Collections.shuffle(pool);
        PowerType p1 = pool.get(0);
        PowerType p2 = pool.get(1);
        PlayerDataManager data = plugin.getData();
        data.setPower(target.getUniqueId(), 1, p1);
        data.setPower(target.getUniqueId(), 2, p2);
        data.setCooldownEnd(target.getUniqueId(), 1, 0L);
        data.setCooldownEnd(target.getUniqueId(), 2, 0L);
        target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
        target.sendMessage(Text.cc("&8» &fWylosowano: " + p1.getStyledName() + " &8+ " + p2.getStyledName()));
    }

    private PowerType powerAtSlot(int slot) {
        PowerType[] powers = PowerType.values();
        for (int i = 0; i < POWER_SLOTS.length && i < powers.length; i++) {
            if (POWER_SLOTS[i] == slot) return powers[i];
        }
        return null;
    }

    private BindMode bindAtSlot(int slot) {
        BindMode[] modes = BindMode.values();
        for (int i = 0; i < BIND_SLOTS.length && i < modes.length; i++) {
            if (BIND_SLOTS[i] == slot) return modes[i];
        }
        return null;
    }

    private void fillBorder(Inventory inv, int size) {
        ItemStack bg = makeItem(Material.GRAY_STAINED_GLASS_PANE, " ", false);
        ItemStack border = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", false);
        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            boolean isEdge = row == 0 || row == (size / 9) - 1 || col == 0 || col == 8;
            inv.setItem(i, isEdge ? border : bg);
        }
    }

    private ItemStack makeItem(Material mat, String name, boolean glow, String... loreLines) {
        return makeItem(mat, name, glow, List.of(loreLines));
    }

    private ItemStack makeItem(Material mat, String name, boolean glow, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Text.cc(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> comps = new ArrayList<>(loreLines.size());
                for (String line : loreLines) comps.add(Text.cc(line));
                meta.lore(comps);
            }
            if (glow) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void clickSound(Player p) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
    }

    private void noSound(Player p) {
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
    }
}
