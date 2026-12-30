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
        PICKER,
        BINDS,
        OP_PANEL,
        OP_PLAYERS
    }

    public static class SmpHolder implements InventoryHolder {
        private final MenuType type;
        private final int pickerSlot;
        private final boolean closeOnPick;
        private final Map<Integer, UUID> playerSlots = new HashMap<>();
        private Inventory inventory;

        public SmpHolder(MenuType type) {
            this(type, 1, false);
        }

        public SmpHolder(MenuType type, int pickerSlot, boolean closeOnPick) {
            this.type = type;
            this.pickerSlot = pickerSlot;
            this.closeOnPick = closeOnPick;
        }

        public MenuType getType() { return type; }
        public int getPickerSlot() { return pickerSlot; }
        public boolean isCloseOnPick() { return closeOnPick; }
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
    private final Map<UUID, Long> resetAllConfirm = new HashMap<>();

    public SmpGuiManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
    }

    // ==================== PANEL GLOWNY (/heephcode-smp, /smp, /moce) ====================
    public void openMainMenu(Player p) {
        SmpHolder holder = new SmpHolder(MenuType.MAIN);
        Inventory inv = Bukkit.createInventory(holder, 45, Text.cc("&#FFD32A&l✦ HEEPHCODE SMP &8▸ &fMenu"));
        holder.setInventory(inv);

        fillBorder(inv, 45);

        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(u);
        BindMode bind = data.getBindMode(u);
        boolean canSwitch = plugin.isSwitchAllowed();

        if (unlocked >= 2) {
            inv.setItem(11, buildSlotButton(data.getPower(u, 1), 1, bind, canSwitch));
            inv.setItem(13, makeItem(Material.ENCHANTED_BOOK, "&#FFD32A&l✦ Wybór Mocy &8(/wybierz)", true,
                    "&7Osobny panel z wszystkimi &e21 mocami&7!",
                    "&e▸ LPM: &fWybierz Moc #1",
                    "&b▸ PPM: &fWybierz Moc #2"));
            inv.setItem(15, buildSlotButton(data.getPower(u, 2), 2, bind, canSwitch));
        } else {
            // Tylko 1 slot odblokowany — zero spamu o slocie #2!
            inv.setItem(12, buildSlotButton(data.getPower(u, 1), 1, bind, canSwitch));
            inv.setItem(14, makeItem(Material.ENCHANTED_BOOK, "&#FFD32A&l✦ Wybierz Moc &8(/wybierz)", true,
                    "&7Osobny panel wyboru z &e21 mocami&7!",
                    "&7Kliknij, aby wybrać lub zmienić moc."));
        }

        // Dolny rząd opcji gracza
        inv.setItem(28, makeItem(Material.NETHER_STAR, "&#FFD32A&l⚡ Pasek Mocy &8(/pasek)", true,
                "&7Ustaw swoją moc na pasku (slot 1-9)!",
                "&7Prawy klik = użycie mocy z ikoną TXT."));

        inv.setItem(30, makeItem(bind.getIcon(), "&#7DF9FF&l⌨ Bindy &8(/bind)", false,
                "&7Układ: &f" + bind.getDisplayName(),
                "&7Slot #1: &e" + bind.getSlot1Short()
                        + (unlocked >= 2 ? " &8• &7Slot #2: &e" + bind.getSlot2Short() : "")));

        inv.setItem(31, makeItem(Material.PAINTING, "&#FF9FF3&l🎨 TXT Mocy &8(/txt)", false,
                "&7Pobierz paczkę tekstur 21 mocy!"));

        boolean hud = data.isHudEnabled(u);
        inv.setItem(32, makeItem(hud ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                "&f&lHUD: " + (hud ? "&aON" : "&cOFF"), false,
                "&7Pokazuje moc i czas odnowienia."));

        if (plugin.isAdmin(p)) {
            inv.setItem(34, makeItem(Material.COMMAND_BLOCK, "&#FFD32A&l👑 Panel OP & Admin", true,
                    "&e▸ LPM: &fPanel OP Mocy (/smpadmin)",
                    "&b▸ PPM: &fPełna Administracja (/admin)"));
        } else {
            inv.setItem(34, makeItem(Material.PAPER, "&f&lKomendy", false,
                    "&e/wybierz &8- &7Wybór mocy",
                    "&e/pasek &8- &7Moc na pasku (1-9)",
                    "&e/bind &8- &7Bindy klawiszowe",
                    "&e/txt &8- &7Tekstury mocy"));
        }

        inv.setItem(40, makeItem(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij", false));
        p.openInventory(inv);
    }

    private ItemStack buildSlotButton(PowerType pow, int slot, BindMode bind, boolean canSwitch) {
        String key = bind.getSlotShort(slot);
        if (pow == null) {
            return makeItem(Material.LIME_DYE, "&a&lTwoja Moc #" + slot + " &8▸ &fWybierz", true,
                    "&7Bind: &e" + key + " &8• &7Komenda: &e/m" + slot,
                    "",
                    "&e▸ Kliknij, aby wybrać moc");
        }
        List<String> lore = new ArrayList<>();
        lore.add("&7" + pow.getDescription());
        lore.add("&7Odnowienie: &e" + pow.getCooldownSeconds() + "s &8• &7Bind: &e" + key);
        lore.add("");
        lore.add("&a▸ LPM: &fUżyj mocy");
        if (canSwitch) lore.add("&e▸ PPM: &fZmień moc");
        return makePowerIcon(pow, "&7Moc #" + slot + " &8▸ " + pow.getStyledName(), true, lore);
    }

    // ==================== OSOBNY GUI WYBORU MOCY (/wybierz) ====================
    public void openDedicatedPickerGui(Player p, int slot, boolean closeOnPick) {
        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(u);
        int targetSlot = (slot == 2 && unlocked >= 2) ? 2 : 1;

        String title = unlocked >= 2
                ? "&#FFD32A&l✦ WYBIERZ MOC &8(#" + targetSlot + ")"
                : "&#FFD32A&l✦ WYBIERZ SWOJĄ MOC";
        SmpHolder holder = new SmpHolder(MenuType.PICKER, targetSlot, closeOnPick);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc(title));
        holder.setInventory(inv);

        fillBorder(inv, 54);

        PowerType eq1 = data.getPower(u, 1);
        PowerType eq2 = unlocked >= 2 ? data.getPower(u, 2) : null;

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
            if (in1) lore.add("&a✔ Aktualnie wybrana" + (unlocked >= 2 ? " (#1)" : ""));
            else if (in2) lore.add("&a✔ Aktualnie wybrana (#2)");
            else lore.add("&e▸ Kliknij, aby wybrać!");

            String name = pt.getStyledName() + (equipped ? " &a✔" : "");
            inv.setItem(POWER_SLOTS[i], makePowerIcon(pt, name, equipped, lore));
        }

        // Dolny pasek (minimalistyczny przy pierwszym wejściu, z przełącznikiem gdy 2 sloty!)
        if (!closeOnPick) {
            inv.setItem(45, makeItem(Material.ARROW, "&e&l◀ Menu Główne", false));
        }
        if (unlocked >= 2) {
            int other = targetSlot == 1 ? 2 : 1;
            inv.setItem(49, makeItem(Material.NETHER_STAR, "&#7DF9FF&l⇄ Przełącz na Slot #" + other, false,
                    "&7Aktualnie wybierasz Moc #" + targetSlot));
        } else {
            inv.setItem(49, makeItem(Material.PAINTING, "&#FF9FF3&l🎨 Pobierz TXT Mocy", false,
                    "&7Kliknij, aby załadować tekstury 21 mocy!"));
        }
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

    // ==================== PANEL OP MOCY (/smpadmin) ====================
    public void openOpPanel(Player p) {
        if (!plugin.isAdmin(p)) return;
        SmpHolder holder = new SmpHolder(MenuType.OP_PANEL);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FFD32A&l👑 PANEL OP &8▸ &fUstawienia i Reset"));
        holder.setInventory(inv);

        fillBorder(inv, 54);

        boolean noCd = plugin.getData().isOpNoCooldown(p.getUniqueId());
        boolean blockEm = plugin.isElytraMaceBlocked();
        boolean canSwitch = plugin.isSwitchAllowed();
        boolean authOn = plugin.getAuth().isEnabled();
        boolean acOn = plugin.getAntiCheat().isEnabled();

        inv.setItem(10, makeItem(noCd ? Material.LIME_DYE : Material.GRAY_DYE,
                "&#FFD32A&l⚡ Brak Cooldownu (OP): " + (noCd ? "&aON" : "&cOFF"), noCd,
                "&7Używaj swoich mocy bez czekania (0s)."));

        ItemStack opUlt = makeItem(plugin.useCustomTextures() ? Material.PAPER : Material.NETHER_STAR,
                "&#FF4757&l👑 Sąd Ostateczny &8(/opmoc)", true,
                "&7Ekskluzywna moc tylko dla OP!",
                "&e▸ Kliknij, aby użyć");
        if (plugin.useCustomTextures()) {
            ItemMeta m = opUlt.getItemMeta();
            if (m != null) { m.setCustomModelData(PowerType.OP_ULTIMATE_CMD); opUlt.setItemMeta(m); }
        }
        inv.setItem(11, opUlt);

        inv.setItem(12, makeItem(Material.MACE, "&#7DF9FF&l🛡 Elytra + Mace: " + (blockEm ? "&aZABLOKOWANE" : "&cDOZWOLONE"), blockEm,
                "&7Osobno działają normalnie, razem blokada."));

        inv.setItem(13, makeItem(Material.BOOK, "&f&lZmiana Mocy w GUI: " + (canSwitch ? "&aON" : "&cOFF"), canSwitch,
                "&7Czy gracze mogą sami zmieniać moce."));

        inv.setItem(14, makeItem(Material.TRIPWIRE_HOOK, "&#2ED573&l🔑 Login Security: " + (authOn ? "&aON" : "&cOFF"), authOn,
                "&7Wymaganie /login i /register."));

        inv.setItem(15, makeItem(Material.OBSERVER, "&#FF4757&l⚠ AntiCheat Alerty: " + (acOn ? "&aON" : "&cOFF"), acOn,
                "&7Alerty + stopowanie (zero auto-banów)."));

        inv.setItem(16, makeItem(Material.CLOCK, "&a&l↻ Reset Cooldownów (Wszyscy)", false,
                "&7Zeruje odnowienie każdemu online."));

        inv.setItem(20, makeItem(Material.COMPASS, "&#7DF9FF&l↻ Reset Siebie do Punktu Startu", true,
                "&7Czyści Twoje moce, pasek i bindy",
                "&7do stanu nowego gracza i otwiera wybór!"));

        inv.setItem(22, makeItem(Material.ENDER_CHEST, "&#FF9FF3&l🎲 Losuj Moce Wszystkim", true,
                "&7Losuje każdemu graczowi online nowe moce!"));

        inv.setItem(24, makeItem(Material.TNT, "&c&l⚠ Reset WSZYSTKICH do Punktu Startu", false,
                "&7Czyści moce i bindy KAŻDEMU graczowi!",
                "&c▸ Kliknij 2x w ciągu 5s, aby potwierdzić"));

        inv.setItem(30, makeItem(Material.PLAYER_HEAD, "&#FFD32A&l👥 Gracze Mocy Online", false,
                "&7Reset, losowanie i odblokowanie Slotu #2"));

        inv.setItem(31, makeItem(Material.COMMAND_BLOCK, "&#FFD32A&l⚙ Pełna Administracja &8(/admin)", true,
                "&7Bany, Mute, Sprawdzanie, Vanish, God, Login"));

        inv.setItem(32, makeItem(Material.BELL, "&#FF4757&l⚠ Panel AntiCheat &8(/ac)", false,
                "&7Podgląd alertów i stopowanie cheatów"));

        inv.setItem(49, makeItem(Material.ARROW, "&e&l◀ Powrót do Menu", false));
        p.openInventory(inv);
    }

    // ==================== OP LISTA GRACZY ONLINE ====================
    public void openOpPlayersGui(Player p) {
        if (!plugin.isAdmin(p)) return;
        SmpHolder holder = new SmpHolder(MenuType.OP_PLAYERS);
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FFD32A&l👑 PANEL OP &8▸ &fGracze Online"));
        holder.setInventory(inv);

        fillBorder(inv, 54);

        PlayerDataManager data = plugin.getData();
        int idx = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (idx >= 28) break;
            int guiSlot = (1 + (idx / 7)) * 9 + (1 + (idx % 7));
            int unlocked = data.getUnlockedSlots(target.getUniqueId());
            PowerType p1 = data.getPower(target.getUniqueId(), 1);
            PowerType p2 = data.getPower(target.getUniqueId(), 2);

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(target);
                sm.displayName(Text.cc("&e&l" + target.getName() + " &8(" + unlocked + "/2 sloty)"));
                sm.lore(List.of(
                        Text.cc("&7Slot #1: " + (p1 == null ? "&8Brak" : p1.getStyledName())),
                        Text.cc("&7Slot #2: " + (unlocked < 2 ? "&8Zablokowany" : (p2 == null ? "&8Brak" : p2.getStyledName()))),
                        Text.cc(""),
                        Text.cc("&a▸ LPM: &fReset cooldownów / Odblokuj Slot #2"),
                        Text.cc("&c▸ PPM: &fReset do punktu startu"),
                        Text.cc("&d▸ Shift+LPM: &fWylosuj losowe moce")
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
        int unlocked = data.getUnlockedSlots(u);

        switch (holder.getType()) {
            case MAIN -> {
                if (unlocked >= 2) {
                    if (slot == 11) { handleMainSlotClick(p, 1, e.isRightClick()); return; }
                    if (slot == 13) { clickSound(p); openDedicatedPickerGui(p, e.isRightClick() ? 2 : 1, false); return; }
                    if (slot == 15) { handleMainSlotClick(p, 2, e.isRightClick()); return; }
                } else {
                    if (slot == 12) { handleMainSlotClick(p, 1, e.isRightClick()); return; }
                    if (slot == 14) { clickSound(p); openDedicatedPickerGui(p, 1, true); return; }
                }

                if (slot == 28) { clickSound(p); plugin.getHotbar().openHotbarGui(p, 1); }
                else if (slot == 30) { clickSound(p); openBindsGui(p); }
                else if (slot == 31) { p.closeInventory(); plugin.sendResourcePack(p); }
                else if (slot == 32) {
                    boolean next = !data.isHudEnabled(u);
                    data.setHudEnabled(u, next);
                    clickSound(p);
                    if (!next) p.sendActionBar(Component.empty());
                    openMainMenu(p);
                } else if (slot == 34) {
                    if (plugin.isAdmin(p)) {
                        clickSound(p);
                        if (e.isRightClick()) plugin.getAdmin().openMainAdminGui(p);
                        else openOpPanel(p);
                    } else {
                        p.closeInventory();
                        plugin.sendHelp(p);
                    }
                } else if (slot == 40) {
                    p.closeInventory();
                }
            }

            case PICKER -> {
                if (slot == 45 && !holder.isCloseOnPick()) { clickSound(p); openMainMenu(p); return; }
                if (slot == 49) {
                    if (unlocked >= 2) {
                        clickSound(p);
                        openDedicatedPickerGui(p, holder.getPickerSlot() == 1 ? 2 : 1, holder.isCloseOnPick());
                    } else {
                        p.closeInventory();
                        plugin.sendResourcePack(p);
                    }
                    return;
                }
                if (slot == 53) { p.closeInventory(); return; }

                PowerType picked = powerAtSlot(slot);
                if (picked == null) return;

                int targetSlot = holder.getPickerSlot();
                PowerType existing = data.getPower(u, targetSlot);
                if (existing != null && !plugin.isSwitchAllowed()) {
                    p.sendMessage(Text.cc("&8» &cZmiana mocy jest wyłączona."));
                    noSound(p);
                    return;
                }

                int otherSlot = (targetSlot == 1) ? 2 : 1;
                if (unlocked >= 2 && data.getPower(u, otherSlot) == picked) {
                    p.sendMessage(Text.cc("&8» &cMasz już tę moc na drugim slocie."));
                    noSound(p);
                    return;
                }

                data.setPower(u, targetSlot, picked);
                data.setCooldownEnd(u, targetSlot, 0L);
                plugin.getHotbar().syncHotbar(p);

                p.closeInventory();
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.3f);
                Text.title(p, picked.getStyledName(), "&7Gotowy do gry!", 120, 1400, 300);
                p.sendMessage(Text.cc("&8» &fWybrano: " + picked.getStyledName()
                        + " &8(" + picked.getCooldownSeconds() + "s)"));
            }

            case BINDS -> {
                if (slot == 22) { clickSound(p); openMainMenu(p); return; }
                BindMode picked = bindAtSlot(slot);
                if (picked == null) return;
                data.setBindMode(u, picked);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                p.sendMessage(Text.cc("&8» &fBindy: &a" + picked.getDisplayName()));
                openBindsGui(p);
            }

            case OP_PANEL -> {
                if (!plugin.isAdmin(p)) { p.closeInventory(); return; }
                if (slot == 49) { clickSound(p); openMainMenu(p); return; }
                switch (slot) {
                    case 10 -> {
                        boolean nowOn = data.toggleOpNoCooldown(u);
                        clickSound(p);
                        p.sendMessage(Text.cc("&8» &eBrak Cooldownu (OP): " + (nowOn ? "&aON" : "&cOFF")));
                        openOpPanel(p);
                    }
                    case 11 -> { p.closeInventory(); plugin.getExecutor().executeOpUltimate(p); }
                    case 12 -> {
                        plugin.getConfig().set("block-elytra-mace", !plugin.isElytraMaceBlocked());
                        plugin.saveConfig();
                        clickSound(p);
                        openOpPanel(p);
                    }
                    case 13 -> {
                        plugin.getConfig().set("allow-power-switch", !plugin.isSwitchAllowed());
                        plugin.saveConfig();
                        clickSound(p);
                        openOpPanel(p);
                    }
                    case 14 -> {
                        plugin.getConfig().set("auth.enabled", !plugin.getAuth().isEnabled());
                        plugin.saveConfig();
                        clickSound(p);
                        openOpPanel(p);
                    }
                    case 15 -> {
                        plugin.getAntiCheat().setEnabled(!plugin.getAntiCheat().isEnabled());
                        clickSound(p);
                        openOpPanel(p);
                    }
                    case 16 -> {
                        data.resetAllCooldowns();
                        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
                        p.sendMessage(Text.cc("&8» &aZresetowano cooldowny wszystkim graczom!"));
                        openOpPanel(p);
                    }
                    case 20 -> {
                        data.resetPlayerToStart(u);
                        plugin.getHotbar().syncHotbar(p);
                        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.2f);
                        p.sendMessage(Text.cc("&8» &aZresetowano Twoje moce do punktu startu!"));
                        openDedicatedPickerGui(p, 1, true);
                    }
                    case 22 -> {
                        assignRandomPowersToAll();
                        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
                        p.sendMessage(Text.cc("&8» &dWylosowano nowe moce wszystkim graczom!"));
                        openOpPanel(p);
                    }
                    case 24 -> {
                        long now = System.currentTimeMillis();
                        Long prev = resetAllConfirm.get(u);
                        if (prev != null && (now - prev) <= 5000L) {
                            resetAllConfirm.remove(u);
                            data.resetAllToStart();
                            for (Player pl : Bukkit.getOnlinePlayers()) plugin.getHotbar().syncHotbar(pl);
                            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_BREAK_BLOCK, 0.8f, 1.1f);
                            Bukkit.broadcast(Text.cc("&8» &#FFD32A&lRESET MOCY &8| &fWszystkie moce zresetowano! Wybierz w &e/wybierz&f."));
                            openOpPanel(p);
                        } else {
                            resetAllConfirm.put(u, now);
                            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 0.9f);
                            p.sendMessage(Text.cc("&8» &cKliknij ponownie w ciągu 5s, aby potwierdzić pełny reset!"));
                        }
                    }
                    case 30 -> { clickSound(p); openOpPlayersGui(p); }
                    case 31 -> { clickSound(p); plugin.getAdmin().openMainAdminGui(p); }
                    case 32 -> { clickSound(p); plugin.getAntiCheat().openAcGui(p); }
                }
            }

            case OP_PLAYERS -> {
                if (!plugin.isAdmin(p)) { p.closeInventory(); return; }
                if (slot == 49) { clickSound(p); openOpPanel(p); return; }
                UUID targetId = holder.getPlayerSlots().get(slot);
                if (targetId == null) return;
                Player target = Bukkit.getPlayer(targetId);
                if (target == null) { openOpPlayersGui(p); return; }

                if (e.isShiftClick()) {
                    assignRandomPowers(target);
                    p.sendMessage(Text.cc("&8» &dWylosowano nowe moce dla &f" + target.getName()));
                } else if (e.isRightClick()) {
                    data.resetPlayerToStart(targetId);
                    plugin.getHotbar().syncHotbar(target);
                    p.sendMessage(Text.cc("&8» &cZresetowano &f" + target.getName() + " &cdo punktu startu!"));
                    openDedicatedPickerGui(target, 1, true);
                } else {
                    if (data.getUnlockedSlots(targetId) < 2) {
                        data.setUnlockedSlots(targetId, 2);
                        p.sendMessage(Text.cc("&8» &aOdblokowano Slot #2 dla &f" + target.getName()));
                    } else {
                        data.setCooldownEnd(targetId, 1, 0L);
                        data.setCooldownEnd(targetId, 2, 0L);
                        p.sendMessage(Text.cc("&8» &aZresetowano cooldowny gracza &f" + target.getName()));
                    }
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
            openDedicatedPickerGui(p, slotNum, true);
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
        PlayerDataManager data = plugin.getData();
        int unlocked = data.getUnlockedSlots(target.getUniqueId());
        PowerType p1 = pool.get(0);
        data.setPower(target.getUniqueId(), 1, p1);
        data.setCooldownEnd(target.getUniqueId(), 1, 0L);
        if (unlocked >= 2) {
            PowerType p2 = pool.get(1);
            data.setPower(target.getUniqueId(), 2, p2);
            data.setCooldownEnd(target.getUniqueId(), 2, 0L);
            target.sendMessage(Text.cc("&8» &fWylosowano: " + p1.getStyledName() + " &8+ " + p2.getStyledName()));
        } else {
            target.sendMessage(Text.cc("&8» &fWylosowano: " + p1.getStyledName()));
        }
        plugin.getHotbar().syncHotbar(target);
        target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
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

    private ItemStack makePowerIcon(PowerType pt, String name, boolean glow, List<String> loreLines) {
        Material mat = plugin.useCustomTextures() ? Material.PAPER : pt.getIcon();
        ItemStack stack = makeItem(mat, name, glow, loreLines);
        if (plugin.useCustomTextures()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.setCustomModelData(pt.getCustomModelData());
                stack.setItemMeta(meta);
            }
        }
        return stack;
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
            if (glow) meta.setEnchantmentGlintOverride(true);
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
