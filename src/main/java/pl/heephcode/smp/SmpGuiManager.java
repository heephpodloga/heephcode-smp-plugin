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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SmpGuiManager {

    public enum MenuType {
        MAIN,
        CATALOG,
        SELECT_SLOT_1,
        SELECT_SLOT_2,
        BINDS
    }

    public static class SmpHolder implements InventoryHolder {
        private final MenuType type;
        private Inventory inventory;

        public SmpHolder(MenuType type) {
            this.type = type;
        }

        public MenuType getType() {
            return type;
        }

        void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int[] POWER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };

    private static final int[] BIND_SLOTS = {10, 11, 12, 14, 16};

    private final HeephCodeSmpPlugin plugin;

    public SmpGuiManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
    }

    // ==================== MENU GLOWNE (/heephcode-smp, /moce) ====================
    public void openMainMenu(Player p) {
        SmpHolder holder = new SmpHolder(MenuType.MAIN);
        Inventory inv = Bukkit.createInventory(holder, 45, Component.text("§e§lHEEPHCODE SMP §8▸ §fPanel Mocy"));
        holder.setInventory(inv);

        fillBorder(inv, 45);

        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(u);
        BindMode bind = data.getBindMode(u);
        boolean canSwitch = plugin.isSwitchAllowed();

        // Slot 11: Twoja Moc #1
        PowerType p1 = data.getPower(u, 1);
        if (p1 == null) {
            inv.setItem(11, makeItem(Material.LIME_DYE, "§a§lSlot #1 §8▸ §fWybierz Moc!", true,
                    "§7Nie masz jeszcze wybranej mocy #1.",
                    "§7Bind: §e" + bind.getSlot1Short() + " §8/ §e/m1",
                    "",
                    "§e▸ Kliknij, aby wybrać moc z 14 dostępnych!"));
        } else {
            List<String> lore = new ArrayList<>();
            lore.add("§7Kategoria: " + p1.getColor() + p1.getCategory());
            lore.add("§7Opis: §f" + p1.getDescription());
            lore.add("§7Cooldown: §e" + p1.getCooldownSeconds() + "s");
            lore.add("§7Bind: §e" + bind.getSlot1Short() + " §8| §7Komenda: §e/m1 §8lub §e/moc " + p1.getId());
            lore.add("");
            lore.add("§a▸ LPM: §fUżyj tej mocy teraz");
            if (canSwitch) lore.add("§e▸ PPM: §fZmień moc na inną");
            else lore.add("§8▸ Zmiana mocy zablokowana w configu");
            inv.setItem(11, makeItem(p1.getIcon(), "§e§lSlot #1 §8▸ " + p1.getColor() + "§l" + p1.getDisplayName(), true, lore));
        }

        // Slot 13: Katalog wszystkich 14 mocy
        inv.setItem(13, makeItem(Material.ENCHANTED_BOOK, "§6§lKsięga Wszystkich Mocy §8(14)", true,
                "§7Przeglądaj wszystkie §e14 supermocy§7!",
                "§7Znajdziesz tu moce z kategorii:",
                "§b• Mobilność §8| §6Ofensywa §8| §3Kontrola",
                "§c• Wzmocnienie §8| §eObrona §8| §dSpecjalne",
                "",
                "§e▸ Kliknij, aby otworzyć katalog mocy!"));

        // Slot 15: Twoja Moc #2
        PowerType p2 = data.getPower(u, 2);
        if (unlocked < 2) {
            inv.setItem(15, makeItem(Material.BARRIER, "§c§lSlot #2 §8▸ §7Zablokowany", false,
                    "§7Wejdź do §cNetheru§7, aby odblokować",
                    "§7drugi slot na supermoc!",
                    "§7Bind po odblokowaniu: §e" + bind.getSlot2Short() + " §8/ §e/m2"));
        } else if (p2 == null) {
            inv.setItem(15, makeItem(Material.LIME_DYE, "§a§lSlot #2 §8▸ §fWybierz Moc!", true,
                    "§7Slot #2 jest już odblokowany!",
                    "§7Bind: §e" + bind.getSlot2Short() + " §8/ §e/m2",
                    "",
                    "§e▸ Kliknij, aby wybrać drugą moc!"));
        } else {
            List<String> lore = new ArrayList<>();
            lore.add("§7Kategoria: " + p2.getColor() + p2.getCategory());
            lore.add("§7Opis: §f" + p2.getDescription());
            lore.add("§7Cooldown: §e" + p2.getCooldownSeconds() + "s");
            lore.add("§7Bind: §e" + bind.getSlot2Short() + " §8| §7Komenda: §e/m2 §8lub §e/moc " + p2.getId());
            lore.add("");
            lore.add("§a▸ LPM: §fUżyj tej mocy teraz");
            if (canSwitch) lore.add("§e▸ PPM: §fZmień moc na inną");
            else lore.add("§8▸ Zmiana mocy zablokowana w configu");
            inv.setItem(15, makeItem(p2.getIcon(), "§e§lSlot #2 §8▸ " + p2.getColor() + "§l" + p2.getDisplayName(), true, lore));
        }

        // Slot 29: Ustawienia bindow
        inv.setItem(29, makeItem(bind.getIcon(), "§e§lUstawienia Bindów §8(/bind)", false,
                "§7Aktualny układ: §a" + bind.getDisplayName(),
                "§7Slot #1: §e" + bind.getSlot1Short() + " §8| §7Slot #2: §e" + bind.getSlot2Short(),
                "§8" + bind.getNote(),
                "",
                "§e▸ Kliknij, aby wybrać łatwiejsze bindy!"));

        // Slot 31: Przelacznik HUD
        boolean hud = data.isHudEnabled(u);
        inv.setItem(31, makeItem(hud ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                "§f§lHUD nad paskiem: " + (hud ? "§aWŁĄCZONY" : "§cWYŁĄCZONY"), false,
                "§7Pokazuje Twoje moce, bindy oraz",
                "§7czas odnowienia (cooldown) na ActionBarze.",
                "",
                "§e▸ Kliknij, aby przełączyć HUD"));

        // Slot 33: Pomoc / Komendy
        inv.setItem(33, makeItem(Material.PAPER, "§b§lKomendy i Sterowanie", false,
                "§e/heephcode-smp §7(lub §e/moce§7, §e/smp§7) §8- To menu",
                "§e/m1 §7(lub §e/moc 1§7) §8- Użyj mocy ze Slotu #1",
                "§e/m2 §7(lub §e/moc 2§7) §8- Użyj mocy ze Slotu #2",
                "§e/moc <nazwa> §8- Użyj posiadanej mocy po nazwie",
                "§e/bind §8- Szybka zmiana bindow klawiszowych",
                "",
                "§e▸ Kliknij, aby wypisać listę na czacie"));

        // Slot 40: Zamknij
        inv.setItem(40, makeItem(Material.RED_STAINED_GLASS_PANE, "§c§lZamknij Menu", false, "§7Kliknij, aby zamknąć"));

        p.openInventory(inv);
    }

    // ==================== KATALOG / WYBOR MOCY (54 SLOTY) ====================
    public void openCatalogGui(Player p) {
        openPowerList(p, MenuType.CATALOG, "§e§lHEEPHCODE SMP §8▸ §fWszystkie Moce (14)");
    }

    public void openSlotSelectGui(Player p, int slot) {
        MenuType type = (slot == 2) ? MenuType.SELECT_SLOT_2 : MenuType.SELECT_SLOT_1;
        openPowerList(p, type, "§e§lHEEPHCODE SMP §8▸ §fWybierz Moc #" + slot);
    }

    private void openPowerList(Player p, MenuType menuType, String title) {
        SmpHolder holder = new SmpHolder(menuType);
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text(title));
        holder.setInventory(inv);

        fillBorder(inv, 54);

        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        PowerType eq1 = data.getPower(u, 1);
        PowerType eq2 = data.getPower(u, 2);
        int unlocked = data.getUnlockedSlots(u);
        boolean canSwitch = plugin.isSwitchAllowed();

        PowerType[] powers = PowerType.values();
        for (int i = 0; i < powers.length && i < POWER_SLOTS.length; i++) {
            PowerType pt = powers[i];
            boolean in1 = (pt == eq1);
            boolean in2 = (pt == eq2);
            boolean equipped = in1 || in2;

            List<String> lore = new ArrayList<>();
            lore.add("§7Kategoria: " + pt.getColor() + pt.getCategory());
            lore.add("§7" + pt.getDescription());
            lore.add("§7Cooldown: §e" + pt.getCooldownSeconds() + "s §8| §7Komenda: §e/moc " + pt.getId());
            lore.add("");

            if (in1) lore.add("§a✔ Aktualnie na Slocie #1");
            else if (in2) lore.add("§a✔ Aktualnie na Slocie #2");

            if (menuType == MenuType.CATALOG) {
                if (!in1 && (eq1 == null || canSwitch)) {
                    lore.add("§e▸ LPM: §fUstaw na Slot #1");
                }
                if (unlocked >= 2) {
                    if (!in2 && (eq2 == null || canSwitch)) {
                        lore.add("§b▸ PPM: §fUstaw na Slot #2");
                    }
                } else {
                    lore.add("§8▸ Slot #2 zablokowany (wejdź do Netheru)");
                }
            } else {
                int target = (menuType == MenuType.SELECT_SLOT_2) ? 2 : 1;
                if (equipped) {
                    lore.add("§8▸ Już posiadasz tę moc");
                } else {
                    lore.add("§a▸ Kliknij, aby ustawić na Slot #" + target);
                }
            }

            String name = pt.getColor() + "§l" + pt.getDisplayName() + (equipped ? " §a✔" : "");
            inv.setItem(POWER_SLOTS[i], makeItem(pt.getIcon(), name, equipped, lore));
        }

        // Dolny pasek nawigacji
        inv.setItem(45, makeItem(Material.ARROW, "§e§l◀ Powrót do Menu", false, "§7Wróć do panelu głównego"));
        inv.setItem(49, makeItem(Material.COMPARATOR, "§e§lUstawienia Bindów", false,
                "§7Aktualny bind: §a" + data.getBindMode(u).getDisplayName(),
                "§e▸ Kliknij, aby zmienić bindy"));
        inv.setItem(53, makeItem(Material.RED_STAINED_GLASS_PANE, "§c§lZamknij", false, "§7Kliknij, aby zamknąć"));

        p.openInventory(inv);
    }

    // ==================== GUI USTAWIEN BINDOW (27 SLOTOW) ====================
    public void openBindsGui(Player p) {
        SmpHolder holder = new SmpHolder(MenuType.BINDS);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("§e§lHEEPHCODE SMP §8▸ §fWybierz Bindy"));
        holder.setInventory(inv);

        fillBorder(inv, 27);

        BindMode current = plugin.getData().getBindMode(p.getUniqueId());
        BindMode[] modes = BindMode.values();
        for (int i = 0; i < modes.length && i < BIND_SLOTS.length; i++) {
            BindMode m = modes[i];
            boolean active = (m == current);
            List<String> lore = new ArrayList<>();
            lore.add("§f" + m.getSummary());
            lore.add("§7" + m.getNote());
            lore.add("");
            lore.add("§7Slot #1: §e" + m.getSlot1Short() + " §8| §7Slot #2: §e" + m.getSlot2Short());
            lore.add("§7Komendy: §e/m1§7, §e/m2 §7działają zawsze!");
            lore.add("");
            lore.add(active ? "§a✔ AKTYWNY UKŁAD" : "§e▸ Kliknij, aby wybrać ten bind");

            String title = (active ? "§a§l" : "§e§l") + "#" + m.getNumber() + " " + m.getDisplayName() + (active ? " §a✔" : "");
            inv.setItem(BIND_SLOTS[i], makeItem(m.getIcon(), title, active, lore));
        }

        inv.setItem(22, makeItem(Material.ARROW, "§e§l◀ Powrót do Menu", false, "§7Wróć do panelu głównego"));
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
                    PowerType p1 = data.getPower(u, 1);
                    if (p1 == null || (e.isRightClick() && plugin.isSwitchAllowed())) {
                        clickSound(p);
                        openSlotSelectGui(p, 1);
                    } else if (e.isRightClick()) {
                        p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Zmiana mocy jest zablokowana w konfiguracji!");
                        noSound(p);
                    } else {
                        p.closeInventory();
                        plugin.getExecutor().tryUse(p, 1);
                    }
                } else if (slot == 13) {
                    clickSound(p);
                    openCatalogGui(p);
                } else if (slot == 15) {
                    if (data.getUnlockedSlots(u) < 2) {
                        p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Slot #2 odblokujesz po wejściu do §cNetheru§f!");
                        noSound(p);
                        return;
                    }
                    PowerType p2 = data.getPower(u, 2);
                    if (p2 == null || (e.isRightClick() && plugin.isSwitchAllowed())) {
                        clickSound(p);
                        openSlotSelectGui(p, 2);
                    } else if (e.isRightClick()) {
                        p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Zmiana mocy jest zablokowana w konfiguracji!");
                        noSound(p);
                    } else {
                        p.closeInventory();
                        plugin.getExecutor().tryUse(p, 2);
                    }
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
                    p.closeInventory();
                    plugin.sendHelp(p);
                } else if (slot == 40) {
                    p.closeInventory();
                }
            }

            case CATALOG, SELECT_SLOT_1, SELECT_SLOT_2 -> {
                if (slot == 45) {
                    clickSound(p);
                    openMainMenu(p);
                    return;
                }
                if (slot == 49) {
                    clickSound(p);
                    openBindsGui(p);
                    return;
                }
                if (slot == 53) {
                    p.closeInventory();
                    return;
                }

                PowerType picked = powerAtSlot(slot);
                if (picked == null) return;

                int targetSlot;
                if (holder.getType() == MenuType.SELECT_SLOT_1) {
                    targetSlot = 1;
                } else if (holder.getType() == MenuType.SELECT_SLOT_2) {
                    targetSlot = 2;
                } else {
                    targetSlot = e.isRightClick() ? 2 : 1;
                }

                if (targetSlot > data.getUnlockedSlots(u)) {
                    p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Slot #2 jest zablokowany! Odblokujesz go po wejściu do §cNetheru§f.");
                    noSound(p);
                    return;
                }

                PowerType existing = data.getPower(u, targetSlot);
                if (existing != null && !plugin.isSwitchAllowed()) {
                    p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Ten slot jest już zajęty! Zmiana tylko przez admina.");
                    noSound(p);
                    return;
                }

                int otherSlot = (targetSlot == 1) ? 2 : 1;
                if (data.getPower(u, otherSlot) == picked) {
                    p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Masz już tę moc na Slocie #" + otherSlot + "! Wybierz inną.");
                    noSound(p);
                    return;
                }

                data.setPower(u, targetSlot, picked);
                data.setCooldownEnd(u, targetSlot, 0L);
                BindMode bm = data.getBindMode(u);
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.25f);
                p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Ustawiono " + picked.getColor() + "§l" + picked.getDisplayName()
                        + " §fna §eSlocie #" + targetSlot + "§f!");
                p.sendMessage("§7▸ §fUżywaj pod §e" + bm.getSlotShort(targetSlot)
                        + " §7lub komendą §e/m" + targetSlot + " §7/ §e/moc " + picked.getId());

                if (holder.getType() == MenuType.CATALOG) {
                    openCatalogGui(p);
                } else {
                    openMainMenu(p);
                }
            }

            case BINDS -> {
                if (slot == 22) {
                    clickSound(p);
                    openMainMenu(p);
                    return;
                }
                BindMode picked = bindAtSlot(slot);
                if (picked == null) return;
                data.setBindMode(u, picked);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                p.sendMessage(HeephCodeSmpPlugin.PREFIX + "Zmieniono układ bindów na: §a" + picked.getDisplayName());
                p.sendMessage("§7▸ §f" + picked.getSummary());
                openBindsGui(p);
            }
        }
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
            meta.displayName(Component.text(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> comps = new ArrayList<>(loreLines.size());
                for (String line : loreLines) comps.add(Component.text(line));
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
