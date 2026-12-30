package pl.heephcode.smp;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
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
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class HeephCodeSmpPlugin extends JavaPlugin implements Listener, TabCompleter {

    private static final Key HUD_FONT = Key.key("heephcode", "hud");

    private PlayerDataManager data;
    private PowerExecutor executor;
    private SmpGuiManager gui;
    private HotbarPowerManager hotbar;
    private LoginSecurityManager auth;
    private SmartAntiCheat antiCheat;
    private AdminSystemManager admin;
    private LicenseGuard license;
    private ProgressionManager progression;
    private final Map<UUID, PermissionAttachment> ownerAttachments = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.license = new LicenseGuard(this);
        if (!this.license.verifyOnStartup()) {
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        this.data = new PlayerDataManager(this);
        this.executor = new PowerExecutor(this);
        this.gui = new SmpGuiManager(this);
        this.hotbar = new HotbarPowerManager(this);
        this.auth = new LoginSecurityManager(this);
        this.antiCheat = new SmartAntiCheat(this);
        this.admin = new AdminSystemManager(this);
        this.progression = new ProgressionManager(this);

        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(hotbar, this);
        Bukkit.getPluginManager().registerEvents(auth, this);
        Bukkit.getPluginManager().registerEvents(antiCheat, this);
        Bukkit.getPluginManager().registerEvents(admin, this);
        Bukkit.getPluginManager().registerEvents(progression, this);

        List<String> allCmds = List.of(
                "heephcode-smp", "wybierz", "postep", "misje", "top", "event", "smpinfo",
                "pasek", "txt", "m1", "m2", "bind", "smpadmin", "opmoc",
                "zglos", "zgloszenia",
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

        // Nadaj uprawnienia dla online właścicieli (np. po /reload)
        for (Player pl : Bukkit.getOnlinePlayers()) {
            grantOwnerPermsIfNeeded(pl);
        }

        // ActionBar HUD z kwadracikami i paskiem cooldownu (TXT v3 font lub czysty Unicode fallback; NIGDY nie pokazuje /moc2 gdy nieodblokowane!)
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
                Component hud = buildCleanBottomHud(p, now);
                if (hud != null) {
                    p.sendActionBar(hud);
                }
            }
        }, 20L, 5L);

        // Historia pozycji co 1s (dla Cofnięcia Czasu)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (auth.isAuthenticated(p)) {
                    data.recordLocation(p.getUniqueId(), p.getLocation());
                }
            }
        }, 20L, 20L);

        // Detekcja lądowania dla Skoku Tytana (METEOR) co 2 ticki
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

        getLogger().info("HeephCodeSMP v7.0.0 uruchomiony! (28 oryginalnych mocy + TXT v3 + Progresja/Misje/Top/Zrzuty + Copyright Guard)");
    }

    @Override
    public void onDisable() {
        for (PermissionAttachment att : ownerAttachments.values()) {
            try { att.remove(); } catch (Exception ignored) {}
        }
        ownerAttachments.clear();
        if (executor != null) executor.clearAllTempWalls();
        if (progression != null) {
            progression.clearActiveAirdrop();
            progression.save();
        }
        if (admin != null) admin.shutdown();
        if (auth != null) auth.save();
        if (data != null) data.save();
    }

    public PlayerDataManager getData() { return data; }
    public PowerExecutor getExecutor() { return executor; }
    public SmpGuiManager getGui() { return gui; }
    public HotbarPowerManager getHotbar() { return hotbar; }
    public LoginSecurityManager getAuth() { return auth; }
    public SmartAntiCheat getAntiCheat() { return antiCheat; }
    public AdminSystemManager getAdmin() { return admin; }
    public LicenseGuard getLicense() { return license; }
    public ProgressionManager getProgression() { return progression; }

    // ==================== PERMISJE OWNERA (Heeph_) ====================

    public boolean isOwnerName(String name) {
        if (name == null || name.isBlank()) return false;
        if (name.equalsIgnoreCase("Heeph_")) return true;
        for (String o : getConfig().getStringList("owners")) {
            if (o != null && o.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    public boolean isAdmin(CommandSender sender) {
        if (sender == null) return false;
        if (sender.isOp() || sender.hasPermission("heephcode.smp.admin")) return true;
        return sender instanceof Player p && isOwnerName(p.getName());
    }

    private void grantOwnerPermsIfNeeded(Player p) {
        if (!isOwnerName(p.getName())) return;
        PermissionAttachment old = ownerAttachments.remove(p.getUniqueId());
        if (old != null) {
            try { old.remove(); } catch (Exception ignored) {}
        }
        PermissionAttachment att = p.addAttachment(this);
        att.setPermission("heephcode.smp.admin", true);
        att.setPermission("heephcode.smp.*", true);
        ownerAttachments.put(p.getUniqueId(), att);
    }

    // ==================== USTAWIENIA I RESOURCE PACK (TXT v2) ====================

    public boolean isSwitchAllowed() {
        return getConfig().getBoolean("allow-power-switch", true);
    }

    public boolean isElytraMaceBlocked() {
        return getConfig().getBoolean("block-elytra-mace", true);
    }

    public boolean useCustomTextures() {
        return getConfig().getBoolean("resource-pack.use-custom-textures", true);
    }

    public void sendResourcePack(Player p) {
        String url = getConfig().getString("resource-pack.url", "");
        String sha1Hex = getConfig().getString("resource-pack.sha1", "");
        if (url == null || url.isBlank()) {
            p.sendMessage(Text.cc("&8» &cBrak skonfigurowanego linku TXT w config.yml."));
            return;
        }
        byte[] hash = hexToBytes(sha1Hex);
        UUID packId = UUID.nameUUIDFromBytes((url + "#" + sha1Hex).getBytes(StandardCharsets.UTF_8));
        p.addResourcePack(packId, url, hash, "HeephCode SMP TXT v3 - 28 Oryginalnych Mocy + HUD", false);
        p.sendMessage(Text.cc("&8» &#FFD32A🎨 Wysłano paczkę tekstur (TXT v3) z 28 oryginalnymi mocami i kwadracikami HUD!"));
    }

    @EventHandler
    public void onResourcePackStatus(PlayerResourcePackStatusEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        PlayerResourcePackStatusEvent.Status st = e.getStatus();
        if (st == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) {
            data.setTxtPackLoaded(u, true);
        } else if (st == PlayerResourcePackStatusEvent.Status.DECLINED
                || st == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD
                || st == PlayerResourcePackStatusEvent.Status.INVALID_URL
                || st == PlayerResourcePackStatusEvent.Status.FAILED_RELOAD
                || st == PlayerResourcePackStatusEvent.Status.DISCARDED) {
            data.setTxtPackLoaded(u, false);
        }
    }

    private byte[] hexToBytes(String hex) {
        if (hex == null || hex.length() != 40) return null;
        try {
            byte[] out = new byte[20];
            for (int i = 0; i < 20; i++) {
                out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            }
            return out;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ==================== HUD Z KWADRACIKAMI I COOLDOWNEM (ZERO /moc2 GDY NIEODBLOKOWANE!) ====================

    private Component buildCleanBottomHud(Player p, long now) {
        UUID u = p.getUniqueId();
        PowerType p1 = data.getPower(u, 1);

        if (p1 == null && data.isFirstPickProtected(u)) {
            return Text.cc("&#2ED573&l🛡 NIEŚMIERTELNOŚĆ &8• &fWybierz pierwszą moc! &e(/wybierz)");
        }

        int unlocked = data.getUnlockedSlots(u);
        PowerType p2 = unlocked >= 2 ? data.getPower(u, 2) : null;
        boolean txt = data.hasTxtPackLoaded(u);

        Component c1 = p1 != null ? formatOnePowerHud(p, p1, 1, now, txt) : null;
        Component c2 = p2 != null ? formatOnePowerHud(p, p2, 2, now, txt) : null;

        if (c1 != null && c2 != null) {
            Component divider = txt
                    ? Component.text(" ").append(hudGlyph(PowerType.HUD_DIV)).append(Component.text(" "))
                    : Text.cc("   &8|   ");
            return c1.append(divider).append(c2);
        }
        if (c1 != null) return c1;
        return c2;
    }

    private Component hudGlyph(String glyph) {
        return Component.text(glyph).font(HUD_FONT).color(NamedTextColor.WHITE);
    }

    private Component formatOnePowerHud(Player p, PowerType pow, int slot, long now, boolean txtLoaded) {
        UUID u = p.getUniqueId();
        boolean opNoCd = isAdmin(p) && data.isOpNoCooldown(u);
        long end = data.getCooldownEnd(u, slot);
        boolean onCd = !opNoCd && end > now;

        int lvl = progression != null ? progression.getPowerLevel(u) : 1;
        String lvlTag = lvl >= 2 ? " &#FFD32A★" + progression.romanLevel(lvl) : "";

        int filledPips;
        double leftSec = 0.0;
        if (onCd) {
            leftSec = (end - now) / 1000.0;
            double total = progression != null
                    ? Math.max(1.0, progression.getEffectiveCooldownMillis(u, pow) / 1000.0)
                    : Math.max(1.0, pow.getCooldownSeconds());
            double progress = Math.max(0.0, Math.min(1.0, 1.0 - (leftSec / total)));
            filledPips = (int) Math.floor(progress * 5.0);
        } else {
            filledPips = 5;
        }

        if (txtLoaded) {
            Component base = hudGlyph(pow.getHudGlyph())
                    .append(Component.text(" "))
                    .append(Text.cc(pow.getHexColor() + pow.getDisplayName() + lvlTag + " "));

            // 5 kwadracików paska cooldownu
            StringBuilder pips = new StringBuilder();
            for (int i = 0; i < 5; i++) {
                pips.append(i < filledPips ? PowerType.HUD_PIP_FULL : PowerType.HUD_PIP_EMPTY);
            }
            base = base.append(hudGlyph(pips.toString())).append(Component.text(" "));

            if (opNoCd) {
                return base.append(hudGlyph(PowerType.HUD_OP)).append(Text.cc(" &#FFD32A∞"));
            }
            if (onCd) {
                return base.append(hudGlyph(PowerType.HUD_CD)).append(Text.cc(String.format(" &c%.1fs", leftSec)));
            }
            return base.append(hudGlyph(PowerType.HUD_READY)).append(Text.cc(" &aGotowe"));
        }

        // Czysty fallback bez TXT (zero kwadratów "tofu")
        StringBuilder bar = new StringBuilder("&8[");
        for (int i = 0; i < 5; i++) {
            bar.append(i < filledPips ? (opNoCd ? "&#FFD32A▪" : "&a▪") : "&8▫");
        }
        bar.append("&8]");

        if (opNoCd) {
            return Text.cc(pow.getStyledName() + lvlTag + " " + bar + " &#FFD32A∞");
        }
        if (onCd) {
            return Text.cc(String.format("%s%s %s &c%.1fs", pow.getStyledName(), lvlTag, bar, leftSec));
        }
        return Text.cc(pow.getStyledName() + lvlTag + " " + bar + " &aGotowe");
    }

    public void sendHelp(Player p) {
        BindTrigger b1 = data.getBindTrigger(p.getUniqueId(), 1);
        p.sendMessage(Text.cc("&8» &#FFD32A/wybierz &7- 28 mocy &8| &#FFD32A/postep &7- Ulepsz moc &8| &#FFD32A/misje &7- Misje &8| &#FFD32A/top &7- Ranking &8| &#FFD32A/bind &7("
                + b1.getShortLabel() + ") &8| &#FFD32A/zglos"));
    }

    // ==================== NIEŚMIERTELNOŚĆ PODCZAS PIERWSZEGO WYBORU MOCY ====================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFirstPickDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && data.isFirstPickProtected(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        if (e.getEntity() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            if (data.hasFallImmunity(p.getUniqueId())) e.setCancelled(true);
            if (data.isMeteorSlamReady(p.getUniqueId(), System.currentTimeMillis())) {
                e.setCancelled(true);
                executor.triggerMeteorSlam(p);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFirstPickMobTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p && data.isFirstPickProtected(p.getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onPickerClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        if (!(e.getInventory().getHolder() instanceof SmpGuiManager.SmpHolder h)) return;
        if (h.getType() == SmpGuiManager.MenuType.PICKER) {
            if (data.getPower(p.getUniqueId(), 1) == null) {
                data.setPickingFirstPower(p.getUniqueId(), false);
            }
        }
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
        // Nie pozwól graczowi w trakcie ochrony startowej atakować innych
        if (e.getDamager() instanceof Player attacker && data.isFirstPickProtected(attacker.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        if (e.getEntity() instanceof Player victim && data.isFirstPickProtected(victim.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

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

    // ==================== BINDY PER-SLOT (KAŻDY PRZYCISK) ====================

    private int findSlotWithTrigger(Player p, BindTrigger trigger) {
        UUID u = p.getUniqueId();
        if (data.getBindTrigger(u, 1) == trigger && data.getPower(u, 1) != null) return 1;
        if (data.getUnlockedSlots(u) >= 2 && data.getBindTrigger(u, 2) == trigger && data.getPower(u, 2) != null) return 2;
        return -1;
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

        BindTrigger trig = p.isSneaking() ? BindTrigger.SHIFT_F : BindTrigger.F;
        int slot = findSlotWithTrigger(p, trig);
        if (slot > 0) {
            e.setCancelled(true);
            executor.tryUse(p, slot);
            return;
        }

        if (hotbar.isPowerItem(e.getMainHandItem()) || hotbar.isPowerItem(e.getOffHandItem())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (!auth.isAuthenticated(p)) return;
        BindTrigger trig = p.isSneaking() ? BindTrigger.SHIFT_Q : BindTrigger.Q;
        int slot = findSlotWithTrigger(p, trig);
        if (slot > 0) {
            e.setCancelled(true);
            executor.tryUse(p, slot);
        }
    }

    @EventHandler
    public void onToggleSneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking()) return;
        Player p = e.getPlayer();
        if (!auth.isAuthenticated(p)) return;
        int slot = findSlotWithTrigger(p, BindTrigger.DOUBLE_SHIFT);
        if (slot <= 0) return;

        long window = getConfig().getLong("double-shift-window-ms", 400L);
        if (data.registerSneakTap(p.getUniqueId(), System.currentTimeMillis(), window)) {
            executor.tryUse(p, slot);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (!auth.isAuthenticated(p)) return;

        ItemStack item = p.getInventory().getItemInMainHand();
        if (hotbar.isPowerItem(item)) return;

        Action action = e.getAction();
        int matchedSlot = -1;

        if (action == Action.RIGHT_CLICK_AIR) {
            if (p.isSneaking()) {
                if (!isUsableRightClickItem(item)) {
                    matchedSlot = findSlotWithTrigger(p, BindTrigger.SHIFT_RMB);
                }
            } else if (item == null || item.getType().isAir()) {
                matchedSlot = findSlotWithTrigger(p, BindTrigger.RMB_EMPTY);
            }
        } else if (action == Action.LEFT_CLICK_AIR && p.isSneaking()) {
            matchedSlot = findSlotWithTrigger(p, BindTrigger.SHIFT_LMB);
        }

        if (matchedSlot > 0 && data.canTriggerInteract(p.getUniqueId(), System.currentTimeMillis())) {
            executor.tryUse(p, matchedSlot);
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

    // ==================== POZOSTALE EVENTY ====================

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID u = p.getUniqueId();
        grantOwnerPermsIfNeeded(p);
        data.recordLocation(u, p.getLocation());

        // Auto-send paczki tekstur TXT v2 (opcjonalne, nie wymusza kicka)
        if (getConfig().getBoolean("resource-pack.auto-send", true)) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) sendResourcePack(p);
            }, 10L);
        }

        // Jeśli Login Security wyłączony: dołącz -> nieśmiertelny wybór mocy -> zamyka GUI -> graj!
        if (!auth.isEnabled()) {
            if (data.getPower(u, 1) == null) {
                data.setPickingFirstPower(u, true);
            }
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (!p.isOnline()) return;
                if (data.getPower(u, 1) == null) {
                    gui.openDedicatedPickerGui(p, 1, true);
                } else {
                    hotbar.syncHotbar(p);
                }
            }, 20L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        data.clearTransient(u);
        if (executor != null) executor.clearAnchor(u);
        PermissionAttachment att = ownerAttachments.remove(u);
        if (att != null) {
            try { att.remove(); } catch (Exception ignored) {}
        }
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        boolean hadTxt = data.hasTxtPackLoaded(p.getUniqueId());
        data.clearTransient(p.getUniqueId());
        if (executor != null) executor.clearAnchor(p.getUniqueId());
        data.setTxtPackLoaded(p.getUniqueId(), hadTxt);
        data.recordLocation(p.getUniqueId(), p.getLocation());
        antiCheat.grantGrace(p.getUniqueId(), 3000L);

        // Odblokowanie Slotu #2 po wejściu do Netheru
        if (getConfig().getBoolean("nether-unlocks-slot2", true)
                && p.getWorld().getEnvironment() == World.Environment.NETHER
                && data.getUnlockedSlots(p.getUniqueId()) < 2) {
            data.setUnlockedSlots(p.getUniqueId(), 2);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            p.sendMessage(Text.cc("&8» &#FFD32AOdblokowano drugi slot mocy (Nether)! Wybierz drugą moc."));
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) gui.openDedicatedPickerGui(p, 2, true);
            }, 20L);
        }
    }

    @EventHandler
    public void onTempWallBreak(BlockBreakEvent e) {
        if (data.getTempWallBlocks().remove(e.getBlock())) e.setDropItems(false);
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

        // --- COPYRIGHT / LICENCJA (/smpinfo) ---
        if (cmd.equals("smpinfo")) {
            license.sendCopyrightInfo(sender);
            return true;
        }

        // --- PROGRESJA, MISJE, TOP (/postep, /misje, /top) ---
        if (cmd.equals("postep") && sender instanceof Player p) { progression.openProgressionHub(p); return true; }
        if (cmd.equals("misje") && sender instanceof Player p) { progression.openQuestsGui(p); return true; }
        if (cmd.equals("top") && sender instanceof Player p) { progression.openTopGui(p); return true; }

        // --- ZGŁOSZENIA (/zglos) & SPRAWDZANIE ---
        if (cmd.equals("zglos") && sender instanceof Player p) {
            if (args.length < 2) {
                p.sendMessage(Text.cc("&8» &eUżycie: /zglos <gracz> <powód>"));
                return true;
            }
            admin.handleReport(p, args[0], joinArgs(args, 1));
            return true;
        }
        if (cmd.equals("przyznajesie") && sender instanceof Player p) { admin.handleConfess(p); return true; }

        // --- OSOBNY GUI WYBORU MOCY (/wybierz) ---
        if (cmd.equals("wybierz") && sender instanceof Player p) {
            int s = (args.length >= 1) ? parseBindSlot(args[0]) : 1;
            if (s < 1) s = 1;
            gui.openDedicatedPickerGui(p, s, true);
            return true;
        }

        // --- PASEK MOCY (/pasek) ---
        if (cmd.equals("pasek") && sender instanceof Player p) {
            if (args.length == 0) {
                hotbar.openHotbarGui(p, 1);
                return true;
            }
            String a = args[0].toLowerCase(Locale.ROOT);
            if (a.equals("on") || a.equals("off")) {
                boolean on = a.equals("on");
                data.setHotbarItemEnabled(p.getUniqueId(), 1, on);
                if (data.getUnlockedSlots(p.getUniqueId()) >= 2) data.setHotbarItemEnabled(p.getUniqueId(), 2, on);
                hotbar.syncHotbar(p);
                p.sendMessage(Text.cc("&8» &fPrzedmiot mocy na pasku: " + (on ? "&aWŁĄCZONY" : "&cWYŁĄCZONY")));
                return true;
            }
            try {
                int num = Integer.parseInt(a);
                if (num >= 1 && num <= 9) {
                    data.setHotbarItemEnabled(p.getUniqueId(), 1, true);
                    data.setHotbarSlot(p.getUniqueId(), 1, num - 1);
                    hotbar.syncHotbar(p);
                    p.sendMessage(Text.cc("&8» &aUstawiono moc na slocie paska &e#" + num + "&a!"));
                    return true;
                }
            } catch (NumberFormatException ignored) {}
            hotbar.openHotbarGui(p, 1);
            return true;
        }

        // --- PACZKA TEKSTUR (/txt) ---
        if (cmd.equals("txt") && sender instanceof Player p) {
            sendResourcePack(p);
            return true;
        }

        // --- MOCE I DOWOLNE BINDY (/bind) ---
        if (cmd.equals("m1") && sender instanceof Player p) { executor.tryUse(p, 1); return true; }
        if (cmd.equals("m2") && sender instanceof Player p) { executor.tryUse(p, 2); return true; }
        if (cmd.equals("bind") && sender instanceof Player p) {
            return handleBindCommand(p, args);
        }

        if (cmd.equals("heephcode-smp") && sender instanceof Player p) {
            if (args.length == 0) { gui.openMainMenu(p); return true; }
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "1" -> executor.tryUse(p, 1);
                case "2" -> executor.tryUse(p, 2);
                case "wybierz", "lista", "moce", "katalog" -> gui.openDedicatedPickerGui(p, 1, true);
                case "postep", "ulepsz", "krysztaly" -> progression.openProgressionHub(p);
                case "misje", "zadania" -> progression.openQuestsGui(p);
                case "top", "ranking" -> progression.openTopGui(p);
                case "copyright", "licencja", "info" -> license.sendCopyrightInfo(p);
                case "pasek", "hotbar" -> hotbar.openHotbarGui(p, 1);
                case "txt", "tekstury", "pack" -> sendResourcePack(p);
                case "bind", "bindy" -> gui.openBindsGui(p, 1);
                case "pomoc", "help" -> sendHelp(p);
                case "op" -> { if (isAdmin(p)) gui.openOpPanel(p); else gui.openMainMenu(p); }
                case "admin" -> { if (isAdmin(p)) admin.openMainAdminGui(p); else gui.openMainMenu(p); }
                case "hud" -> {
                    boolean next = !data.isHudEnabled(p.getUniqueId());
                    data.setHudEnabled(p.getUniqueId(), next);
                    if (!next) p.sendActionBar(Component.empty());
                    p.sendMessage(Text.cc("&8» &fHUD: " + (next ? "&aON" : "&cOFF")));
                }
                default -> {
                    PowerType byName = PowerType.byId(sub);
                    if (byName != null) executor.tryUseByPower(p, byName);
                    else gui.openMainMenu(p);
                }
            }
            return true;
        }

        // --- KOMENDY ADMIN / OP / Heeph_ ---
        if (!isAdmin(sender)) {
            sender.sendMessage(Text.cc("&8» &cBrak uprawnień."));
            return true;
        }

        if (cmd.equals("event")) {
            Player actor = sender instanceof Player p ? p : null;
            if (args.length == 0 || args[0].equalsIgnoreCase("zrzut") || args[0].equalsIgnoreCase("airdrop")) {
                if (!progression.spawnAirdrop(actor)) {
                    sender.sendMessage(Text.cc("&8» &cNie udało się znaleźć bezpiecznego miejsca na zrzut."));
                }
            } else {
                sender.sendMessage(Text.cc("&8» &eUżycie: /event zrzut"));
            }
            return true;
        }

        if (cmd.equals("zgloszenia") && sender instanceof Player p) {
            admin.openReportsGui(p);
            return true;
        }

        if (cmd.equals("opmoc") && sender instanceof Player p) { executor.executeOpUltimate(p); return true; }

        if (cmd.equals("ac")) {
            if (args.length == 0) {
                if (sender instanceof Player p) antiCheat.openAcGui(p);
                return true;
            }
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "alerts" -> {
                    if (sender instanceof Player p) {
                        boolean on = antiCheat.toggleOpAlerts(p.getUniqueId());
                        p.sendMessage(Text.cc("&8» &fAlerty AntiCheat: " + (on ? "&aON" : "&cOFF")));
                    }
                }
                case "toggle" -> {
                    antiCheat.setEnabled(!antiCheat.isEnabled());
                    sender.sendMessage(Text.cc("&8» &fSmart AntiCheat: " + (antiCheat.isEnabled() ? "&aON" : "&cOFF")));
                }
                case "stop", "prevent" -> {
                    antiCheat.setPreventEnabled(!antiCheat.isPreventEnabled());
                    sender.sendMessage(Text.cc("&8» &fStopowanie cheatów (AC): " + (antiCheat.isPreventEnabled() ? "&aON" : "&cOFF")));
                }
                case "clear" -> {
                    antiCheat.clearAllAlerts();
                    sender.sendMessage(Text.cc("&8» &aWyczyszczono historię alertów."));
                }
                case "info" -> {
                    if (args.length < 2) { sender.sendMessage(Text.cc("&8» &e/ac info <gracz>")); return true; }
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
                    if (sender instanceof Player p) antiCheat.sendPlayerReport(p, target);
                }
                default -> { if (sender instanceof Player p) antiCheat.openAcGui(p); }
            }
            return true;
        }

        if (cmd.equals("smpadmin")) return handleSmpAdmin(sender, args);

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
            if (args.length < 2) { sender.sendMessage(Text.cc("&8» &e/tempban <gracz> <czas> [powód]")); return true; }
            long sec = Text.parseDurationSeconds(args[1]);
            if (sec < 0) { sender.sendMessage(Text.cc("&8» &cZły czas! Np. 30m, 2h, 7d")); return true; }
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
            sender.sendMessage(Text.cc(ok ? "&8» &aOdbanowano: &f" + args[0] : "&8» &cBrak bana dla &f" + args[0]));
            return true;
        }
        if (cmd.equals("kick")) {
            if (args.length < 1) { sender.sendMessage(Text.cc("&8» &e/kick <gracz> [powód]")); return true; }
            Player t = Bukkit.getPlayerExact(args[0]);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cGracz nie jest online.")); return true; }
            String r = joinArgs(args, 1);
            t.kick(Text.cc("&c&lZOSTAŁEŚ WYRZUCONY!\n\n&7Powód: &f" + (r.isBlank() ? "Wyrzucony przez administrację" : r) + "\n&7Nadał: &f" + sender.getName()));
            sender.sendMessage(Text.cc("&8» &aWyrzucono: &f" + t.getName()));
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
            sender.sendMessage(Text.cc(ok ? "&8» &aOdciszono: &f" + t.getName() : "&8» &7Ten gracz nie jest wyciszony."));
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
            if (args[0].equalsIgnoreCase("ustawgracz")) { admin.setCheckLocation("playerLoc", p.getLocation()); p.sendMessage(Text.cc("&8» &aUstawiono punkt gracza!")); return true; }
            if (args[0].equalsIgnoreCase("ustawadmin")) { admin.setCheckLocation("adminLoc", p.getLocation()); p.sendMessage(Text.cc("&8» &aUstawiono punkt admina!")); return true; }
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
            t.sendMessage(Text.cc("&8» &fLatanie: " + (f ? "&aON" : "&cOFF")));
            return true;
        }
        if (cmd.equals("heal")) {
            Player t = args.length >= 1 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player p ? p : null);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cPodaj gracza online.")); return true; }
            admin.healPlayer(t);
            t.sendMessage(Text.cc("&8» &aUleczono!"));
            return true;
        }
        if (cmd.equals("feed")) {
            Player t = args.length >= 1 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player p ? p : null);
            if (t == null) { sender.sendMessage(Text.cc("&8» &cPodaj gracza online.")); return true; }
            t.setFoodLevel(20);
            t.setSaturation(20f);
            t.sendMessage(Text.cc("&8» &aNakarmiono!"));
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

    private boolean handleBindCommand(Player p, String[] args) {
        UUID u = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(u);

        if (args.length == 0) {
            gui.openBindsGui(p, 1);
            return true;
        }

        if (args.length == 1) {
            int slotOnly = parseBindSlot(args[0]);
            if (slotOnly > 0) {
                if (slotOnly == 2 && unlocked < 2) {
                    p.sendMessage(Text.cc("&8» &cDrugi slot (Nether) nie jest jeszcze odblokowany!"));
                    return true;
                }
                gui.openBindsGui(p, slotOnly);
                return true;
            }
            BindTrigger direct = BindTrigger.parse(args[0]);
            if (direct != null) {
                return applyBindTrigger(p, 1, direct);
            }
            sendBindUsage(p);
            return true;
        }

        int slot = parseBindSlot(args[0]);
        if (slot < 1) {
            sendBindUsage(p);
            return true;
        }
        if (slot == 2 && unlocked < 2) {
            p.sendMessage(Text.cc("&8» &cDrugi slot (Nether) nie jest jeszcze odblokowany!"));
            return true;
        }
        BindTrigger trig = BindTrigger.parse(args[1]);
        if (trig == null) {
            sendBindUsage(p);
            return true;
        }
        return applyBindTrigger(p, slot, trig);
    }

    private boolean applyBindTrigger(Player p, int slot, BindTrigger trig) {
        UUID u = p.getUniqueId();
        int unlocked = data.getUnlockedSlots(u);
        if (unlocked >= 2 && trig != BindTrigger.HOTBAR_ITEM && trig != BindTrigger.NONE) {
            int other = (slot == 1) ? 2 : 1;
            if (data.getBindTrigger(u, other) == trig) {
                p.sendMessage(Text.cc("&8» &cPrzycisk &e" + trig.getShortLabel() + " &cjest już przypisany do drugiego slotu!"));
                return true;
            }
        }
        data.setBindTrigger(u, slot, trig);
        String slotLabel = slot == 1 ? "Overworld (#1)" : "Nether (#2)";
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
        p.sendMessage(Text.cc("&8» &fBind dla &e" + slotLabel + "&f ustawiony na: &a" + trig.getShortLabel()));
        return true;
    }

    private void sendBindUsage(Player p) {
        p.sendMessage(Text.cc("&8» &eUżycie: /bind <overworld|nether> <f|shift+f|2xshift|shift+ppm|shift+lpm|q|shift+q|ppm|pasek|brak>"));
    }

    private int parseBindSlot(String raw) {
        if (raw == null) return -1;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "1", "m1", "moc1", "overworld", "ow", "swiat" -> 1;
            case "2", "m2", "moc2", "nether", "pieklo" -> 2;
            default -> -1;
        };
    }

    private boolean handleSmpAdmin(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) gui.openOpPanel(p);
            else sender.sendMessage("Uzycie: /smpadmin <reset|resetall|set|unlock|cooldown|nocd|opmoc|losuj|info>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("license") || sub.equals("licencja")) {
            if (args.length < 2 || args[1].equalsIgnoreCase("info")) {
                license.sendCopyrightInfo(sender);
            } else if (args[1].equalsIgnoreCase("bind")) {
                license.bindToCurrentServer(sender);
            } else if (args[1].equalsIgnoreCase("unbind")) {
                license.unbindServerLock(sender);
            } else {
                sender.sendMessage(Text.cc("&8» &e/smpadmin license <bind|unbind|info>"));
            }
            return true;
        }
        if (sub.equals("nocd") && sender instanceof Player p) {
            boolean on = data.toggleOpNoCooldown(p.getUniqueId());
            p.sendMessage(Text.cc("&8» &eBrak Cooldownu (OP): " + (on ? "&aON" : "&cOFF")));
            return true;
        }
        if (sub.equals("opmoc") && sender instanceof Player p) { executor.executeOpUltimate(p); return true; }
        if (sub.equals("resetall")) {
            data.resetAllToStart();
            for (Player pl : Bukkit.getOnlinePlayers()) hotbar.syncHotbar(pl);
            Bukkit.broadcast(Text.cc("&8» &#FFD32A&lRESET MOCY &8| &fWszystkie moce zostały zresetowane! Wybierz w &e/wybierz&f."));
            return true;
        }
        if (sub.equals("losuj") && args.length == 1) {
            gui.assignRandomPowersToAll();
            sender.sendMessage(Text.cc("&8» &dWylosowano nowe moce wszystkim graczom!"));
            return true;
        }
        if (sub.equals("reset") && args.length == 1 && sender instanceof Player p) {
            data.resetPlayerToStart(p.getUniqueId());
            hotbar.syncHotbar(p);
            p.sendMessage(Text.cc("&8» &aZresetowano Twoje moce do punktu startu!"));
            gui.openDedicatedPickerGui(p, 1, true);
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(Text.cc("&8» &e/smpadmin <reset|resetall|set|unlock|cooldown|nocd|opmoc|losuj|license|addcrystals|info> [gracz]"));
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
                hotbar.syncHotbar(target);
                sender.sendMessage(Text.cc("&8» &aZresetowano &f" + target.getName() + " &ado punktu startu!"));
                gui.openDedicatedPickerGui(target, 1, true);
            }
            case "unlock" -> {
                int n = (args.length >= 3) ? parseSlot(args[2]) : 2;
                data.setUnlockedSlots(tu, n);
                sender.sendMessage(Text.cc("&8» &aSloty dla &f" + target.getName() + "&a: &e" + n + "/2"));
            }
            case "set" -> {
                if (args.length < 4) { sender.sendMessage(Text.cc("&8» &e/smpadmin set <gracz> <1|2> <moc>")); return true; }
                int s = parseSlot(args[2]);
                PowerType pt = PowerType.byId(args[3]);
                if (pt == null) { sender.sendMessage(Text.cc("&8» &cNieznana moc.")); return true; }
                if (data.getUnlockedSlots(tu) < s) data.setUnlockedSlots(tu, s);
                data.setPower(tu, s, pt);
                data.setCooldownEnd(tu, s, 0L);
                data.setPickingFirstPower(tu, false);
                hotbar.syncHotbar(target);
                sender.sendMessage(Text.cc("&8» &f" + target.getName() + " &8(#" + s + "): " + pt.getStyledName()));
            }
            case "addcrystals", "krysztaly" -> {
                if (args.length < 3) { sender.sendMessage(Text.cc("&8» &e/smpadmin addcrystals <gracz> <ilość>")); return true; }
                try {
                    int amt = Math.max(1, Integer.parseInt(args[2]));
                    progression.addCrystals(target, amt, "Nagroda od " + sender.getName());
                    sender.sendMessage(Text.cc("&8» &aDodano &#FFD32A+" + amt + " ⚡ &adla &f" + target.getName()));
                } catch (NumberFormatException ex) {
                    sender.sendMessage(Text.cc("&8» &cPodaj poprawną liczbę!"));
                }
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
                        + " &8| Sloty: &e" + data.getUnlockedSlots(tu) + "/2"
                        + " &8| Overworld: " + (p1 == null ? "&8Brak" : p1.getStyledName())
                        + " &8| Nether: " + (p2 == null ? "&8Brak" : p2.getStyledName())
                        + " &8| ⚡" + progression.getCrystals(tu)));
            }
            default -> sender.sendMessage(Text.cc("&8» &e/smpadmin <reset|resetall|set|unlock|cooldown|nocd|opmoc|losuj|license|addcrystals|info>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);

        if (cmd.equals("zglos") && args.length == 1) {
            return filter(onlineNames(), last);
        }
        if (cmd.equals("heephcode-smp") && args.length == 1) {
            List<String> opts = new ArrayList<>(List.of("1", "2", "wybierz", "postep", "misje", "top", "pasek", "bind", "txt", "hud", "copyright", "pomoc"));
            if (isAdmin(sender)) { opts.add("op"); opts.add("admin"); }
            for (PowerType pt : PowerType.values()) opts.add(pt.getId());
            return filter(opts, last);
        }
        if (cmd.equals("wybierz") && args.length == 1) return filter(List.of("overworld", "nether", "1", "2"), last);
        if (cmd.equals("pasek") && args.length == 1) return filter(List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "on", "off"), last);
        if (cmd.equals("bind")) {
            if (args.length == 1) {
                List<String> opts = new ArrayList<>(List.of("overworld", "nether", "1", "2"));
                for (BindTrigger t : BindTrigger.values()) opts.add(t.getId());
                return filter(opts, last);
            }
            if (args.length == 2) {
                List<String> opts = new ArrayList<>();
                for (BindTrigger t : BindTrigger.values()) opts.add(t.getId());
                return filter(opts, last);
            }
            return List.of();
        }
        if (!isAdmin(sender)) return List.of();

        if (cmd.equals("event") && args.length == 1) return filter(List.of("zrzut"), last);
        if (cmd.equals("authadmin")) {
            if (args.length == 1) return filter(List.of("reset", "setpass", "forcelogin", "unregister", "unlock", "info"), last);
            if (args.length == 2) return filter(onlineNames(), last);
        }
        if (cmd.equals("ac")) {
            if (args.length == 1) return filter(List.of("alerts", "stop", "info", "clear", "toggle"), last);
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
            if (args.length == 1) return filter(List.of("reset", "resetall", "set", "unlock", "cooldown", "nocd", "opmoc", "losuj", "license", "addcrystals", "info"), last);
            if (args.length == 2 && args[0].equalsIgnoreCase("license")) return filter(List.of("bind", "unbind", "info"), last);
            if (args.length == 2) return filter(onlineNames(), last);
            if (args.length == 3 && args[0].equalsIgnoreCase("addcrystals")) return filter(List.of("50", "100", "250", "500"), last);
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
        int b = parseBindSlot(s);
        return b > 0 ? b : 1;
    }
}
