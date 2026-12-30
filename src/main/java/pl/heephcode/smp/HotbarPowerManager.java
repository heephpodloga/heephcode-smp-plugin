package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * System Przedmiotów Mocy na Pasku (/pasek):
 * Pozwala ustawić swoją supermoc jako klikalny przedmiot z teksturą TXT
 * na wybranym slocie hotbara (1-9). Prawy klik = aktywacja mocy + animacja cooldownu na ikonie!
 */
public class HotbarPowerManager implements Listener {

    public static class HotbarGuiHolder implements InventoryHolder {
        private final int editingPowerSlot;
        private Inventory inventory;

        public HotbarGuiHolder(int editingPowerSlot) {
            this.editingPowerSlot = editingPowerSlot;
        }

        public int getEditingPowerSlot() { return editingPowerSlot; }
        void setInventory(Inventory inv) { this.inventory = inv; }
        @Override
        public Inventory getInventory() { return inventory; }
    }

    private final HeephCodeSmpPlugin plugin;
    private final NamespacedKey powerSlotKey;

    public HotbarPowerManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.powerSlotKey = new NamespacedKey(plugin, "heeph_hotbar_power_slot");
    }

    public Material materialForPowerSlot(int powerSlot) {
        return powerSlot == 2 ? Material.PRISMARINE_SHARD : Material.PAPER;
    }

    public int getPowerSlotOf(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return -1;
        Integer val = item.getItemMeta().getPersistentDataContainer().get(powerSlotKey, PersistentDataType.INTEGER);
        return val == null ? -1 : val;
    }

    public boolean isPowerItem(ItemStack item) {
        return getPowerSlotOf(item) > 0;
    }

    public ItemStack buildPowerItem(PowerType power, int powerSlot) {
        Material mat = plugin.useCustomTextures() ? materialForPowerSlot(powerSlot) : power.getIcon();
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Text.cc(power.getStyledName() + " &8(PPM)"));
            meta.lore(List.of(
                    Text.cc("&7" + power.getDescription()),
                    Text.cc("&7Odnowienie: &e" + power.getCooldownSeconds() + "s"),
                    Text.cc(""),
                    Text.cc("&e▸ Prawy klik: &fUżyj mocy"),
                    Text.cc("&7▸ Zmień slot na pasku: &f/pasek")
            ));
            if (plugin.useCustomTextures()) {
                meta.setCustomModelData(power.getCustomModelData());
            }
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            meta.getPersistentDataContainer().set(powerSlotKey, PersistentDataType.INTEGER, powerSlot);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public void applyVisualCooldown(Player p, int powerSlot, int cooldownSeconds) {
        if (!plugin.getData().isHotbarItemEnabled(p.getUniqueId(), powerSlot)) return;
        PowerType pow = plugin.getData().getPower(p.getUniqueId(), powerSlot);
        if (pow == null) return;
        Material mat = plugin.useCustomTextures() ? materialForPowerSlot(powerSlot) : pow.getIcon();
        p.setCooldown(mat, Math.max(1, cooldownSeconds) * 20);
    }

    /** Synchronizuje przedmioty mocy na pasku gracza bez utraty innych itemów! */
    public void syncHotbar(Player p) {
        if (p == null || !p.isOnline()) return;
        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(u);

        removeAllPowerItems(p);

        for (int ps = 1; ps <= 2; ps++) {
            if (ps > unlocked) continue;
            if (!data.isHotbarItemEnabled(u, ps)) continue;
            PowerType pow = data.getPower(u, ps);
            if (pow == null) continue;

            int targetIdx = data.getHotbarSlot(u, ps);
            // Unikaj kolizji slotu z mocą #1 jeśli gracz ustawił ten sam numer
            if (ps == 2 && data.isHotbarItemEnabled(u, 1) && data.getPower(u, 1) != null
                    && targetIdx == data.getHotbarSlot(u, 1)) {
                targetIdx = (targetIdx == 0) ? 1 : targetIdx - 1;
            }
            placeSafelyInHotbar(p, targetIdx, buildPowerItem(pow, ps));
        }
    }

    public void removeAllPowerItems(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            if (isPowerItem(inv.getItem(i))) {
                inv.setItem(i, null);
            }
        }
        if (isPowerItem(inv.getItemInOffHand())) {
            inv.setItemInOffHand(null);
        }
    }

    private void placeSafelyInHotbar(Player p, int hotbarIdx, ItemStack powerItem) {
        PlayerInventory inv = p.getInventory();
        ItemStack existing = inv.getItem(hotbarIdx);
        inv.setItem(hotbarIdx, powerItem);
        if (existing != null && !existing.getType().isAir() && !isPowerItem(existing)) {
            var leftover = inv.addItem(existing);
            for (ItemStack drop : leftover.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), drop);
            }
        }
    }

    // ==================== GUI USTAWIANIA PASKA (/pasek) ====================

    public void openHotbarGui(Player p, int powerSlot) {
        PlayerDataManager data = plugin.getData();
        UUID u = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(u);
        int slotNum = (powerSlot == 2 && unlocked >= 2) ? 2 : 1;

        HotbarGuiHolder holder = new HotbarGuiHolder(slotNum);
        Inventory inv = Bukkit.createInventory(holder, 36,
                Text.cc("&#FFD32A&l✦ PASEK MOCY &8▸ &fSlot Mocy #" + slotNum));
        holder.setInventory(inv);

        ItemStack border = uiItem(Material.BLACK_STAINED_GLASS_PANE, " ", false);
        ItemStack bg = uiItem(Material.GRAY_STAINED_GLASS_PANE, " ", false);
        for (int i = 0; i < 36; i++) {
            int r = i / 9;
            inv.setItem(i, (r == 0 || r == 3) ? border : bg);
        }

        boolean enabled = data.isHotbarItemEnabled(u, slotNum);
        int currentHotbarIdx = data.getHotbarSlot(u, slotNum);
        PowerType pow = data.getPower(u, slotNum);

        // Rząd 2 (sloty 9..17): Wizualny pasek 1..9 do kliknięcia!
        for (int i = 0; i < 9; i++) {
            boolean selected = enabled && (i == currentHotbarIdx);
            Material icon = selected ? Material.LIME_STAINED_GLASS_PANE : Material.LIGHT_GRAY_STAINED_GLASS_PANE;
            String title = selected
                    ? "&a&lSlot na Pasku #" + (i + 1) + " &a✔"
                    : "&e&lUstaw na Slocie #" + (i + 1);
            List<String> lore = new ArrayList<>();
            if (selected && pow != null) {
                lore.add("&7Tu znajduje się: " + pow.getStyledName());
                lore.add("&7Prawy klik = aktywacja mocy!");
            } else {
                lore.add("&7Kliknij, aby przenieść moc #" + slotNum);
                lore.add("&7na slot &f" + (i + 1) + " &7na swoim pasku.");
            }
            ItemStack btn = uiItem(icon, title, selected, lore.toArray(new String[0]));
            btn.setAmount(i + 1);
            inv.setItem(9 + i, btn);
        }

        // Rząd 3: Przełącznik ON/OFF, wybór Mocy #1/#2 (jeśli odblokowany), TXT
        inv.setItem(20, uiItem(enabled ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                "&f&lPrzedmiot na Pasku (#" + slotNum + "): " + (enabled ? "&aWŁĄCZONY" : "&cWYŁĄCZONY"), enabled,
                "&7Gdy włączone, masz swoją moc jako przedmiot",
                "&7na pasku (prawy klik = użyj mocy!).",
                "",
                "&e▸ Kliknij, aby przełączyć"));

        if (unlocked >= 2) {
            int other = slotNum == 1 ? 2 : 1;
            inv.setItem(22, uiItem(Material.NETHER_STAR, "&#7DF9FF&l⇄ Przełącz na Moc #" + other, false,
                    "&7Konfiguruj pasek dla Slotu Mocy #" + other));
        } else {
            inv.setItem(22, uiItem(Material.PAINTING, "&#FFD32A&l🎨 Paczka Tekstur (TXT)", true,
                    "&7Pobierz tekstury 21 mocy, żeby przedmioty",
                    "&7na pasku miały własne unikalne ikony!",
                    "",
                    "&e▸ Kliknij, aby załadować TXT (/txt)"));
        }

        inv.setItem(24, uiItem(Material.ENCHANTED_BOOK, "&#FFD32A&l✦ Zmień Moc &8(/wybierz)", false,
                "&7Otwiera osobny panel wyboru mocy"));

        // Dolny pasek
        inv.setItem(27, uiItem(Material.ARROW, "&e&l◀ Powrót do Menu", false));
        if (unlocked >= 2) {
            inv.setItem(31, uiItem(Material.PAINTING, "&#FFD32A&l🎨 Pobierz TXT Mocy &8(/txt)", true,
                    "&7Nakłada tekstury wszystkich 21 mocy"));
        }
        inv.setItem(35, uiItem(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij", false));

        p.openInventory(inv);
    }

    // ==================== EVENTY PRZEDMIOTU NA PASKU ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClickPowerItem(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!plugin.getAuth().isAuthenticated(p)) return;

        ItemStack held = p.getInventory().getItemInMainHand();
        int powerSlot = getPowerSlotOf(held);
        if (powerSlot <= 0) return;

        e.setCancelled(true);
        if (plugin.getData().canTriggerInteract(p.getUniqueId(), System.currentTimeMillis())) {
            plugin.getExecutor().tryUse(p, powerSlot);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDropPowerItem(PlayerDropItemEvent e) {
        if (isPowerItem(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeathKeepPowerItems(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isPowerItem);
    }

    @EventHandler
    public void onRespawnRestorePowerItems(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) syncHotbar(p);
        }, 5L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClickProtectAndGui(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;

        // 1. Obsługa GUI /pasek
        if (e.getInventory().getHolder() instanceof HotbarGuiHolder holder) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getInventory()) return;

            int s = e.getSlot();
            int ps = holder.getEditingPowerSlot();
            PlayerDataManager data = plugin.getData();
            UUID u = p.getUniqueId();

            if (s >= 9 && s <= 17) {
                int chosenIdx = s - 9;
                data.setHotbarItemEnabled(u, ps, true);
                data.setHotbarSlot(u, ps, chosenIdx);
                syncHotbar(p);
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                p.sendMessage(Text.cc("&8» &aUstawiono Moc #" + ps + " na slocie paska &e#" + (chosenIdx + 1) + "&a!"));
                openHotbarGui(p, ps);
                return;
            }
            if (s == 20) {
                boolean next = !data.isHotbarItemEnabled(u, ps);
                data.setHotbarItemEnabled(u, ps, next);
                syncHotbar(p);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                openHotbarGui(p, ps);
                return;
            }
            if (s == 22) {
                if (data.getUnlockedSlots(u) >= 2) {
                    p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                    openHotbarGui(p, ps == 1 ? 2 : 1);
                } else {
                    p.closeInventory();
                    plugin.sendResourcePack(p);
                }
                return;
            }
            if (s == 24) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                plugin.getGui().openDedicatedPickerGui(p, ps, false);
                return;
            }
            if (s == 27) { plugin.getGui().openMainMenu(p); return; }
            if (s == 31 && data.getUnlockedSlots(u) >= 2) { p.closeInventory(); plugin.sendResourcePack(p); return; }
            if (s == 35) { p.closeInventory(); }
            return;
        }

        // 2. Blokada wkładania przedmiotu mocy do skrzynek/pieców/kowadeł (można przesuwać w swoim EQ!)
        Inventory top = e.getView().getTopInventory();
        boolean externalContainer = top.getType() != InventoryType.CRAFTING && top.getType() != InventoryType.PLAYER;
        if (!externalContainer) return;

        if (isPowerItem(e.getCurrentItem()) || isPowerItem(e.getCursor())) {
            e.setCancelled(true);
            return;
        }
        if (e.getHotbarButton() >= 0) {
            ItemStack hotbar = p.getInventory().getItem(e.getHotbarButton());
            if (isPowerItem(hotbar)) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDragProtect(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        boolean externalContainer = top.getType() != InventoryType.CRAFTING && top.getType() != InventoryType.PLAYER;
        if (externalContainer && isPowerItem(e.getOldCursor())) {
            e.setCancelled(true);
        }
    }

    private ItemStack uiItem(Material mat, String name, boolean glow, String... lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Text.cc(name));
            if (lore.length > 0) {
                List<Component> lines = new ArrayList<>();
                for (String l : lore) lines.add(Text.cc(l));
                meta.lore(lines);
            }
            if (glow) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
