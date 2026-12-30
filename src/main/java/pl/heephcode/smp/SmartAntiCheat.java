package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Smart AntiCheat — ALERTY DO OP + SOFT STOPOWANIE CHEATÓW (ZERO auto-banów i auto-kicków!).
 * Blokuje nadmiarowe niszczenie/stawianie bloków, niemożliwe hity (Reach/KillAura/CPS)
 * oraz cofa przy Fly/Speed, jednocześnie chroniąc uczciwych graczy (Eff/Haste/Ping/Moce/Elytra).
 */
public class SmartAntiCheat implements Listener {

    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("HH:mm:ss");

    public static class AcHolder implements InventoryHolder {
        private final Map<Integer, UUID> playerSlots = new HashMap<>();
        private Inventory inventory;

        public Map<Integer, UUID> getPlayerSlots() { return playerSlots; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }
        @Override
        public Inventory getInventory() { return inventory; }
    }

    public record AlertEntry(String time, UUID playerId, String playerName, String check, String detail) {}

    private static class PlayerTracker {
        final Deque<Long> allBreaks = new ArrayDeque<>();
        final Deque<Long> hardBreaks = new ArrayDeque<>();
        final Deque<Long> blockPlaces = new ArrayDeque<>();
        final Deque<Long> diamondMines = new ArrayDeque<>();
        final Deque<Long> debrisMines = new ArrayDeque<>();
        final Deque<Long> attacks = new ArrayDeque<>();
        final Deque<Long> reachHits = new ArrayDeque<>();
        final Deque<Long> backHits = new ArrayDeque<>();
        final Deque<Long> scaffoldFlags = new ArrayDeque<>();
        final Deque<Long> cpsFlags = new ArrayDeque<>();
        final Map<UUID, Long> recentTargets = new HashMap<>();
        final Map<String, Long> lastAlertByCheck = new HashMap<>();
        final List<String> recentAlerts = new ArrayList<>();

        Location lastSafeGround = null;
        long graceUntil = 0L;
        long lastWarnActionBar = 0L;
        int airHoverTicks = 0;
        int speedStreak = 0;
        int totalAlerts = 0;
        int totalBlocked = 0;
    }

    private final HeephCodeSmpPlugin plugin;
    private final Map<UUID, PlayerTracker> trackers = new ConcurrentHashMap<>();
    private final Set<UUID> mutedAlertsOps = ConcurrentHashMap.newKeySet();
    private final Deque<AlertEntry> globalLog = new ArrayDeque<>();

    public SmartAntiCheat(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("anticheat.enabled", true);
    }

    public void setEnabled(boolean enabled) {
        plugin.getConfig().set("anticheat.enabled", enabled);
        plugin.saveConfig();
    }

    public boolean isPreventEnabled() {
        return plugin.getConfig().getBoolean("anticheat.prevent-cheats", true);
    }

    public void setPreventEnabled(boolean prevent) {
        plugin.getConfig().set("anticheat.prevent-cheats", prevent);
        plugin.saveConfig();
    }

    public boolean isOpReceivingAlerts(UUID opUuid) {
        return !mutedAlertsOps.contains(opUuid);
    }

    public boolean toggleOpAlerts(UUID opUuid) {
        if (mutedAlertsOps.contains(opUuid)) {
            mutedAlertsOps.remove(opUuid);
            return true;
        }
        mutedAlertsOps.add(opUuid);
        return false;
    }

    /** Wywoływane przy użyciu mocy ruchowych lub teleportów, żeby nie było false alertów Fly/Speed. */
    public void grantGrace(UUID uuid, long durationMs) {
        PlayerTracker t = trackers.computeIfAbsent(uuid, k -> new PlayerTracker());
        t.graceUntil = Math.max(t.graceUntil, System.currentTimeMillis() + durationMs);
        t.airHoverTicks = 0;
        t.speedStreak = 0;
    }

    private boolean isExempt(Player p) {
        if (!isEnabled()) return true;
        GameMode gm = p.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return true;
        if (!plugin.getAuth().isAuthenticated(p)) return true;
        return false;
    }

    private PlayerTracker tracker(Player p) {
        return trackers.computeIfAbsent(p.getUniqueId(), k -> new PlayerTracker());
    }

    private void prune(Deque<Long> q, long now, long windowMs) {
        while (!q.isEmpty() && (now - q.peekFirst()) > windowMs) {
            q.removeFirst();
        }
    }

    private void warnSuspect(Player p, PlayerTracker t, String msg) {
        long now = System.currentTimeMillis();
        if (now - t.lastWarnActionBar >= 1500L) {
            t.lastWarnActionBar = now;
            p.sendActionBar(Text.cc("&c⚠ " + msg));
        }
    }

    // ==================== 1. NUKER / FASTBREAK (STOP + ALERT) + X-RAY (ALERT) ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (isExempt(p)) return;

        long now = System.currentTimeMillis();
        PlayerTracker t = tracker(p);
        Block b = e.getBlock();
        Material mat = b.getType();
        float hardness = mat.getHardness();

        t.allBreaks.addLast(now);
        prune(t.allBreaks, now, 1000L);

        boolean isHard = hardness >= 1.2f && mat != Material.NETHERRACK && mat != Material.SLIME_BLOCK && mat != Material.HONEY_BLOCK;
        if (isHard) {
            t.hardBreaks.addLast(now);
            prune(t.hardBreaks, now, 1000L);
        }

        ItemStack tool = p.getInventory().getItemInMainHand();
        int eff = tool != null ? tool.getEnchantmentLevel(Enchantment.EFFICIENCY) : 0;
        PotionEffect hasteEff = p.getPotionEffect(PotionEffectType.HASTE);
        int haste = hasteEff != null ? (hasteEff.getAmplifier() + 1) : 0;

        int baseHardLimit = plugin.getConfig().getInt("anticheat.hard-blocks-per-sec-base", 12);
        int maxHardLimit = plugin.getConfig().getInt("anticheat.hard-blocks-per-sec-max", 24);
        int totalLimit = plugin.getConfig().getInt("anticheat.total-blocks-per-sec-max", 28);

        int allowedHard = baseHardLimit;
        if (eff >= 5 && haste >= 2) allowedHard = maxHardLimit;
        else if (eff >= 4 || haste >= 1) allowedHard = Math.min(maxHardLimit, baseHardLimit + 6);

        int hardBps = t.hardBreaks.size();
        int totalBps = t.allBreaks.size();

        if (hardBps > allowedHard) {
            boolean blocked = false;
            if (isPreventEnabled()) {
                e.setCancelled(true);
                t.totalBlocked++;
                blocked = true;
                warnSuspect(p, t, "Zwolnij! Zbyt szybkie niszczenie bloków.");
            }
            flag(p, "Nuker/FastBreak", "niszczy " + hardBps + " twardych bloków/s (limit: " + allowedHard + "/s)", blocked);
            return;
        } else if (totalBps > totalLimit) {
            boolean blocked = false;
            if (isPreventEnabled()) {
                e.setCancelled(true);
                t.totalBlocked++;
                blocked = true;
                warnSuspect(p, t, "Zwolnij! Zbyt szybkie niszczenie bloków.");
            }
            flag(p, "Nuker", "niszczy " + totalBps + " bloków/s (limit " + totalLimit + "/s)", blocked);
            return;
        }

        // X-Ray (TYLKO alert — nigdy nie blokujemy wykopania rudy uczciwemu graczowi)
        if (mat == Material.DIAMOND_ORE || mat == Material.DEEPSLATE_DIAMOND_ORE) {
            t.diamondMines.addLast(now);
            prune(t.diamondMines, now, 180_000L);
            int limit = plugin.getConfig().getInt("anticheat.xray-diamonds-3min", 16);
            if (t.diamondMines.size() >= limit) {
                flag(p, "X-Ray", "wykopał " + t.diamondMines.size() + " rud diamentów w 3 min!", false);
            }
        } else if (mat == Material.ANCIENT_DEBRIS) {
            t.debrisMines.addLast(now);
            prune(t.debrisMines, now, 180_000L);
            int limit = plugin.getConfig().getInt("anticheat.xray-debris-3min", 8);
            if (t.debrisMines.size() >= limit) {
                flag(p, "X-Ray", "wykopał " + t.debrisMines.size() + " Ancient Debris w 3 min!", false);
            }
        }
    }

    // ==================== 2. FASTPLACE & SCAFFOLD (STOP + ALERT) ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (isExempt(p)) return;

        long now = System.currentTimeMillis();
        PlayerTracker t = tracker(p);

        t.blockPlaces.addLast(now);
        prune(t.blockPlaces, now, 1000L);

        int placeLimit = plugin.getConfig().getInt("anticheat.place-blocks-per-sec-max", 15);
        if (t.blockPlaces.size() > placeLimit) {
            boolean blocked = false;
            if (isPreventEnabled()) {
                e.setCancelled(true);
                t.totalBlocked++;
                blocked = true;
                warnSuspect(p, t, "Zwolnij stawianie bloków!");
            }
            flag(p, "FastPlace", "stawia " + t.blockPlaces.size() + " bloków/s", blocked);
            return;
        }

        // Scaffold: stawia blok pod stopami patrząc prosto przed siebie podczas sprintu
        Location pLoc = p.getLocation();
        Block placed = e.getBlockPlaced();
        if (p.isSprinting()
                && pLoc.getPitch() < 48.0f
                && placed.getY() == pLoc.getBlockY() - 1
                && Math.abs(placed.getX() - pLoc.getBlockX()) <= 1
                && Math.abs(placed.getZ() - pLoc.getBlockZ()) <= 1) {
            t.scaffoldFlags.addLast(now);
            prune(t.scaffoldFlags, now, 3000L);
            if (t.scaffoldFlags.size() >= 3) {
                boolean blocked = false;
                if (isPreventEnabled()) {
                    e.setCancelled(true);
                    t.totalBlocked++;
                    blocked = true;
                    warnSuspect(p, t, "Podejrzane budowanie (Scaffold) zablokowane!");
                }
                flag(p, "Scaffold", "stawia bloki pod sobą patrząc prosto (pitch " + String.format("%.0f°", pLoc.getPitch()) + ")", blocked);
            }
        }
    }

    // ==================== 3. REACH, AUTOCLICKER (CPS), KILLAURA (STOP + ALERT) ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombat(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player attacker)) return;
        if (isExempt(attacker)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && e.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;

        Entity victim = e.getEntity();
        long now = System.currentTimeMillis();
        PlayerTracker t = tracker(attacker);

        // A) CPS / AutoClicker
        t.attacks.addLast(now);
        prune(t.attacks, now, 1000L);
        int maxCps = plugin.getConfig().getInt("anticheat.max-cps", 20);
        if (t.attacks.size() > maxCps) {
            t.cpsFlags.addLast(now);
            prune(t.cpsFlags, now, 3000L);
            if (t.cpsFlags.size() >= 2) {
                boolean blocked = false;
                if (isPreventEnabled()) {
                    e.setCancelled(true);
                    t.totalBlocked++;
                    blocked = true;
                }
                flag(attacker, "AutoClicker", t.attacks.size() + " CPS (uderzeń/s)", blocked);
                if (blocked) return;
            }
        }

        // B) Precyzyjny 3D Bounding-Box Reach z uwzględnieniem pingu
        double boxDist = distanceToBox(attacker.getEyeLocation(), victim.getBoundingBox());
        double pingBonus = Math.min(0.55, Math.max(0, attacker.getPing()) * 0.0025);
        double maxReach = plugin.getConfig().getDouble("anticheat.max-reach", 3.45) + pingBonus;
        if (boxDist > maxReach) {
            t.reachHits.addLast(now);
            prune(t.reachHits, now, 4500L);
            if (t.reachHits.size() >= 2) {
                boolean blocked = false;
                if (isPreventEnabled()) {
                    e.setCancelled(true);
                    t.totalBlocked++;
                    blocked = true;
                }
                flag(attacker, "Reach", String.format("dystans %.2fm (ping %dms)", boxDist, attacker.getPing()), blocked);
                if (blocked) return;
            }
        }

        // C) KillAura (uderzenie za plecami)
        if (victim instanceof LivingEntity && boxDist > 1.7) {
            Vector toVictim = victim.getBoundingBox().getCenter().subtract(attacker.getEyeLocation().toVector());
            if (toVictim.lengthSquared() > 0.01) {
                double angleDeg = Math.toDegrees(attacker.getEyeLocation().getDirection().angle(toVictim));
                if (angleDeg > 110.0) {
                    t.backHits.addLast(now);
                    prune(t.backHits, now, 4000L);
                    if (t.backHits.size() >= 2) {
                        boolean blocked = false;
                        if (isPreventEnabled()) {
                            e.setCancelled(true);
                            t.totalBlocked++;
                            blocked = true;
                        }
                        flag(attacker, "KillAura", String.format("atak pod kątem %.0f° (za plecami)", angleDeg), blocked);
                        if (blocked) return;
                    }
                }
            }
        }

        // D) MultiAura (3+ różnych graczy w 150ms)
        if (victim instanceof Player) {
            t.recentTargets.entrySet().removeIf(en -> (now - en.getValue()) > 150L);
            t.recentTargets.put(victim.getUniqueId(), now);
            if (t.recentTargets.size() >= 3) {
                boolean blocked = false;
                if (isPreventEnabled()) {
                    e.setCancelled(true);
                    t.totalBlocked++;
                    blocked = true;
                }
                flag(attacker, "MultiAura", "uderzył " + t.recentTargets.size() + " graczy naraz w 150ms", blocked);
                t.recentTargets.clear();
            }
        }
    }

    // ==================== 4. FLY & SPEED (COFKA + ALERT, BEZPIECZNE DLA MOCY I ELYTRY) ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (isExempt(p)) return;
        PlayerTracker t = tracker(p);

        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getWorld() != to.getWorld()) {
            t.lastSafeGround = to.clone();
            return;
        }

        // Zapisujemy ostatnią bezpieczną pozycję na ziemi do cofki przy Fly/Speed
        if (from.clone().subtract(0, 0.25, 0).getBlock().getType().isSolid()) {
            t.lastSafeGround = from.clone();
        }

        if (p.getAllowFlight() || p.isFlying() || p.isGliding() || p.isInsideVehicle()
                || p.isInWater() || p.isSwimming() || p.isRiptiding() || p.isClimbing()) {
            t.airHoverTicks = 0;
            t.speedStreak = 0;
            return;
        }

        long now = System.currentTimeMillis();
        if (now < t.graceUntil) return;
        if (p.hasPotionEffect(PotionEffectType.LEVITATION) || p.hasPotionEffect(PotionEffectType.SLOW_FALLING)) {
            t.airHoverTicks = 0;
            return;
        }

        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        double horiz = Math.hypot(dx, dz);

        // Fly / Air-Hover check + cofnięcie na ziemię / ściągnięcie w dół
        if (!hasSupportNearby(to) && dy >= -0.02 && dy <= 0.65) {
            t.airHoverTicks++;
            if (t.airHoverTicks >= 42) {
                boolean blocked = false;
                if (isPreventEnabled()) {
                    blocked = true;
                    t.totalBlocked++;
                    if (t.lastSafeGround != null && t.lastSafeGround.getWorld() == to.getWorld()
                            && t.lastSafeGround.distanceSquared(to) <= 900.0) {
                        e.setTo(t.lastSafeGround);
                    } else {
                        e.setTo(from);
                        p.setVelocity(new Vector(0, -0.5, 0));
                    }
                    warnSuspect(p, t, "Latanie (Fly) zostało cofnięte!");
                }
                flag(p, "Fly/Hover", "unosi się w powietrzu bez bloków pod sobą", blocked);
                t.airHoverTicks = 25;
                return;
            }
        } else {
            t.airHoverTicks = 0;
        }

        // Speed check + cofnięcie pozycji (rubberband)
        PotionEffect spd = p.getPotionEffect(PotionEffectType.SPEED);
        double spdMult = spd != null ? (1.0 + 0.25 * (spd.getAmplifier() + 1)) : 1.0;
        boolean onIce = isIceBelow(to);
        double maxHoriz = (onIce ? 1.25 : 0.78) * spdMult;
        if (horiz > maxHoriz && horiz < 4.0) {
            t.speedStreak++;
            if (t.speedStreak >= 6) {
                boolean blocked = false;
                if (isPreventEnabled()) {
                    blocked = true;
                    t.totalBlocked++;
                    e.setTo(from);
                    p.setVelocity(new Vector(0, Math.min(0, p.getVelocity().getY()), 0));
                    warnSuspect(p, t, "Zbyt wysoka prędkość (Speed) — cofnięto!");
                }
                flag(p, "Speed", String.format("prędkość %.2f b/tick (norma: %.2f)", horiz, maxHoriz), blocked);
                t.speedStreak = 2;
            }
        } else {
            t.speedStreak = Math.max(0, t.speedStreak - 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKnockbackDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            grantGrace(p.getUniqueId(), 1500L);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        PlayerTracker t = trackers.get(e.getPlayer().getUniqueId());
        if (t != null) {
            t.airHoverTicks = 0;
            t.speedStreak = 0;
            t.lastSafeGround = null;
        }
    }

    // ==================== WYSYLANIE ALERTU DO OP (NIGDY NIE BANUJE!) ====================

    private void flag(Player suspect, String checkName, String detail, boolean blocked) {
        long now = System.currentTimeMillis();
        PlayerTracker t = tracker(suspect);
        long cd = plugin.getConfig().getLong("anticheat.alert-cooldown-ms", 4000L);
        Long last = t.lastAlertByCheck.get(checkName);
        if (last != null && (now - last) < cd) return;
        t.lastAlertByCheck.put(checkName, now);
        t.totalAlerts++;

        String timeStr = TIME_FMT.format(new Date(now));
        String tag = blocked ? " &c[STOP]" : "";
        String shortLog = "&8[" + timeStr + "] &e" + checkName + tag + "&7: &f" + detail;
        t.recentAlerts.add(0, shortLog);
        while (t.recentAlerts.size() > 12) t.recentAlerts.remove(t.recentAlerts.size() - 1);

        globalLog.addFirst(new AlertEntry(timeStr, suspect.getUniqueId(), suspect.getName(), checkName, detail));
        while (globalLog.size() > 30) globalLog.removeLast();

        Component tpBtn = Text.cc(" &8[&#7DF9FFTP&8]")
                .clickEvent(ClickEvent.runCommand("/tp " + suspect.getName()))
                .hoverEvent(HoverEvent.showText(Text.cc("&7Kliknij, aby przeteleportować się do &f" + suspect.getName())));

        Component ssBtn = Text.cc(" &8[&#FF4757Sprawdź&8]")
                .clickEvent(ClickEvent.runCommand("/sprawdz " + suspect.getName()))
                .hoverEvent(HoverEvent.showText(Text.cc("&7Kliknij, aby wezwać &f" + suspect.getName() + " &7na sprawdzanie")));

        Component panelBtn = Text.cc(" &8[&#FFD32APanel&8]")
                .clickEvent(ClickEvent.runCommand("/admin " + suspect.getName()))
                .hoverEvent(HoverEvent.showText(Text.cc("&7Kliknij, aby otworzyć Panel Admina dla &f" + suspect.getName())));

        Component alertMsg = Text.cc("&#FF4757&l⚠ AC &8» &f" + suspect.getName()
                + " &8[&#FFD32A" + checkName + "&8]" + tag + " &7" + detail)
                .append(tpBtn).append(ssBtn).append(panelBtn);

        for (Player op : Bukkit.getOnlinePlayers()) {
            if (op.hasPermission("heephcode.smp.admin") && isOpReceivingAlerts(op.getUniqueId())) {
                op.sendMessage(alertMsg);
                op.playSound(op.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.45f, 1.8f);
            }
        }
    }

    // ==================== GUI I KOMENDA /ac ====================

    public void openAcGui(Player op) {
        if (!op.hasPermission("heephcode.smp.admin")) return;
        AcHolder holder = new AcHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, Text.cc("&#FF4757&l⚠ SMART ANTICHEAT &8▸ &fAlerty & Stop"));
        holder.setInventory(inv);

        ItemStack border = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack bg = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) {
            int r = i / 9, c = i % 9;
            inv.setItem(i, (r == 0 || r == 5 || c == 0 || c == 8) ? border : bg);
        }

        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.sort((a, b) -> Integer.compare(getAlertCount(b.getUniqueId()), getAlertCount(a.getUniqueId())));

        int idx = 0;
        for (Player pl : players) {
            if (idx >= 28) break;
            int slot = (1 + idx / 7) * 9 + (1 + idx % 7);
            PlayerTracker t = trackers.get(pl.getUniqueId());
            int count = t != null ? t.totalAlerts : 0;
            int blocked = t != null ? t.totalBlocked : 0;

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(pl);
                sm.displayName(Text.cc((count > 0 ? "&#FF4757&l" : "&a&l") + pl.getName() + " &8(" + count + " alertów)"));
                List<Component> lore = new ArrayList<>();
                lore.add(Text.cc("&7Ping: &f" + pl.getPing() + "ms &8| &7Zablokowane akcje: &e" + blocked));
                if (t != null && !t.recentAlerts.isEmpty()) {
                    lore.add(Text.cc("&7Ostatnie alerty:"));
                    for (int i = 0; i < Math.min(4, t.recentAlerts.size()); i++) {
                        lore.add(Text.cc(" " + t.recentAlerts.get(i)));
                    }
                } else {
                    lore.add(Text.cc("&a✔ Brak podejrzanych akcji"));
                }
                lore.add(Text.cc(""));
                lore.add(Text.cc("&e▸ LPM: &fTeleportuj się do gracza"));
                lore.add(Text.cc("&c▸ PPM: &fOtwórz Panel Admina gracza"));
                sm.lore(lore);
                head.setItemMeta(sm);
            }
            inv.setItem(slot, head);
            holder.getPlayerSlots().put(slot, pl.getUniqueId());
            idx++;
        }

        // Dolny pasek opcji
        inv.setItem(45, item(Material.ARROW, "&e&l◀ Powrót do Panelu Admina"));
        inv.setItem(47, item(isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                "&f&lAntiCheat: " + (isEnabled() ? "&aWŁĄCZONY" : "&cWYŁĄCZONY"),
                "&7Nigdy nie banuje automatycznie!"));
        inv.setItem(48, item(isPreventEnabled() ? Material.SHIELD : Material.BARRIER,
                "&#7DF9FF&l🛡 Stopowanie Cheatów: " + (isPreventEnabled() ? "&aON" : "&cOFF"),
                "&7Blokuje Nuker/FastPlace/Scaffold/Reach/CPS",
                "&7i cofa przy Fly/Speed (bez banowania!)"));
        inv.setItem(50, item(isOpReceivingAlerts(op.getUniqueId()) ? Material.BELL : Material.GRAY_CONCRETE,
                "&f&lMoje Alerty: " + (isOpReceivingAlerts(op.getUniqueId()) ? "&aWŁĄCZONE" : "&cWYCISZONE"),
                "&7Kliknij, aby przełączyć powiadomienia"));
        inv.setItem(51, item(Material.BUCKET, "&c&lWyczyść Historię",
                "&7Zeruje liczniki podejrzeń dla wszystkich"));
        inv.setItem(53, item(Material.RED_STAINED_GLASS_PANE, "&c&lZamknij"));

        op.openInventory(inv);
    }

    @EventHandler
    public void onAcGuiClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player op)) return;
        if (!(e.getInventory().getHolder() instanceof AcHolder holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;

        int slot = e.getSlot();
        if (slot == 45) { plugin.getAdmin().openMainAdminGui(op); return; }
        if (slot == 53) { op.closeInventory(); return; }
        if (slot == 47) {
            setEnabled(!isEnabled());
            op.playSound(op.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
            openAcGui(op);
            return;
        }
        if (slot == 48) {
            setPreventEnabled(!isPreventEnabled());
            op.playSound(op.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
            op.sendMessage(Text.cc("&8» &fStopowanie cheatów (AC): " + (isPreventEnabled() ? "&aWŁĄCZONE" : "&cWYŁĄCZONE")));
            openAcGui(op);
            return;
        }
        if (slot == 50) {
            boolean on = toggleOpAlerts(op.getUniqueId());
            op.sendMessage(Text.cc("&8» &fAlerty AntiCheat: " + (on ? "&aWŁĄCZONE" : "&cWYCISZONE")));
            openAcGui(op);
            return;
        }
        if (slot == 51) {
            clearAllAlerts();
            op.sendMessage(Text.cc("&8» &aWyczyszczono historię alertów AntiCheat."));
            openAcGui(op);
            return;
        }

        UUID targetId = holder.getPlayerSlots().get(slot);
        if (targetId == null) return;
        Player target = Bukkit.getPlayer(targetId);
        if (target == null) { openAcGui(op); return; }

        if (e.isRightClick()) {
            plugin.getAdmin().openTargetGui(op, target);
        } else {
            op.closeInventory();
            op.teleport(target.getLocation());
            op.sendMessage(Text.cc("&8» &aPrzeteleportowano do &f" + target.getName() + "&a."));
        }
    }

    public int getAlertCount(UUID uuid) {
        PlayerTracker t = trackers.get(uuid);
        return t != null ? t.totalAlerts : 0;
    }

    public void clearAllAlerts() {
        trackers.values().forEach(t -> {
            t.totalAlerts = 0;
            t.totalBlocked = 0;
            t.recentAlerts.clear();
        });
        globalLog.clear();
    }

    public void sendPlayerReport(Player op, Player target) {
        PlayerTracker t = trackers.get(target.getUniqueId());
        op.sendMessage(Text.cc("&8» &#FF4757&lAC Raport: &f" + target.getName()
                + " &8| Alerty: &e" + (t != null ? t.totalAlerts : 0)
                + " &8| Zablokowane: &c" + (t != null ? t.totalBlocked : 0)
                + " &8| Ping: &7" + target.getPing() + "ms"));
        if (t == null || t.recentAlerts.isEmpty()) {
            op.sendMessage(Text.cc(" &a✔ Brak podejrzanych zdarzeń."));
            return;
        }
        for (int i = 0; i < Math.min(8, t.recentAlerts.size()); i++) {
            op.sendMessage(Text.cc(" " + t.recentAlerts.get(i)));
        }
    }

    // ==================== POMOCNICZE GEOMETRIA ====================

    private double distanceToBox(Location eye, BoundingBox box) {
        double x = Math.max(box.getMinX(), Math.min(eye.getX(), box.getMaxX()));
        double y = Math.max(box.getMinY(), Math.min(eye.getY(), box.getMaxY()));
        double z = Math.max(box.getMinZ(), Math.min(eye.getZ(), box.getMaxZ()));
        double dx = eye.getX() - x;
        double dy = eye.getY() - y;
        double dz = eye.getZ() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private boolean hasSupportNearby(Location loc) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -2; dy <= 0; dy++) {
                    Material m = loc.clone().add(dx, dy, dz).getBlock().getType();
                    if (!m.isAir()) return true;
                }
            }
        }
        return false;
    }

    private boolean isIceBelow(Location loc) {
        for (int dy = -2; dy <= 0; dy++) {
            Material m = loc.clone().add(0, dy, 0).getBlock().getType();
            if (m == Material.ICE || m == Material.PACKED_ICE || m == Material.BLUE_ICE || m == Material.FROSTED_ICE) {
                return true;
            }
        }
        return false;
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
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
