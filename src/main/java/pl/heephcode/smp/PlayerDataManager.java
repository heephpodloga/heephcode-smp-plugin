package pl.heephcode.smp;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PlayerDataManager {
    private final HeephCodeSmpPlugin plugin;
    private final File file;
    private FileConfiguration config;

    private final Map<UUID, long[]> cooldowns = new HashMap<>();
    private final Map<UUID, Long> fallImmunity = new HashMap<>();
    private final Map<UUID, Long> reflectUntil = new HashMap<>();
    private final Set<UUID> reflectingNow = new HashSet<>();
    private final Map<UUID, Long> meteorSlamUntil = new HashMap<>();
    private final Map<UUID, Long> meteorLaunchedAt = new HashMap<>();
    private final Map<UUID, Long> lastSneakTap = new HashMap<>();
    private final Map<UUID, Long> lastInteractTrigger = new HashMap<>();
    private final Map<UUID, Long> lastElytraGlide = new HashMap<>();
    private final Map<UUID, Deque<Location>> locationHistory = new HashMap<>();
    private final Set<UUID> opNoCooldown = new HashSet<>();
    private final Set<Block> tempWallBlocks = new HashSet<>();

    // Pierwsze wybieranie mocy: nieśmiertelność podczas wyboru + 3s ochrony po wybraniu
    private final Set<UUID> pickingFirstPower = new HashSet<>();
    private final Map<UUID, Long> firstPickGraceUntil = new HashMap<>();

    // Status załadowania paczki tekstur TXT v2 (dla custom kwadracików na HUD!)
    private final Set<UUID> txtPackLoaded = new HashSet<>();

    public PlayerDataManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "players.yml");
        reload();
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        if (!file.exists()) {
            try {
                file.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Nie udalo sie utworzyc players.yml: " + e.getMessage());
            }
        }
        config = YamlConfiguration.loadConfiguration(file);
    }

    public void save() {
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Nie udalo sie zapisac players.yml: " + e.getMessage());
        }
    }

    public int getUnlockedSlots(UUID uuid) {
        int def = Math.max(1, Math.min(2, plugin.getConfig().getInt("start-slots", 1)));
        return Math.max(1, Math.min(2, config.getInt(uuid + ".unlocked", def)));
    }

    public void setUnlockedSlots(UUID uuid, int slots) {
        config.set(uuid + ".unlocked", Math.max(1, Math.min(2, slots)));
        save();
    }

    public PowerType getPower(UUID uuid, int slot) {
        String id = config.getString(uuid + ".slot" + slot, "");
        return PowerType.byId(id);
    }

    public void setPower(UUID uuid, int slot, PowerType power) {
        config.set(uuid + ".slot" + slot, power == null ? "" : power.getId());
        save();
    }

    public int findPowerSlot(UUID uuid, PowerType power) {
        if (power == null) return -1;
        if (power == getPower(uuid, 1)) return 1;
        if (getUnlockedSlots(uuid) >= 2 && power == getPower(uuid, 2)) return 2;
        return -1;
    }

    // --- DOWOLNE BINDY NA KAŻDY PRZYCISK (PER-SLOT) ---
    public BindTrigger getBindTrigger(UUID uuid, int slot) {
        String saved = config.getString(uuid + ".bind_slot_" + slot, "");
        BindTrigger parsed = BindTrigger.parse(saved);
        if (parsed != null) return parsed;
        String defKey = slot == 2 ? "default-bind-slot2" : "default-bind-slot1";
        String defVal = plugin.getConfig().getString(defKey, slot == 2 ? "2xshift" : "f");
        BindTrigger def = BindTrigger.parse(defVal);
        return def != null ? def : (slot == 2 ? BindTrigger.DOUBLE_SHIFT : BindTrigger.F);
    }

    public void setBindTrigger(UUID uuid, int slot, BindTrigger trigger) {
        config.set(uuid + ".bind_slot_" + slot, trigger.getId());
        save();
    }

    public boolean isHudEnabled(UUID uuid) {
        return config.getBoolean(uuid + ".hud", true);
    }

    public void setHudEnabled(UUID uuid, boolean enabled) {
        config.set(uuid + ".hud", enabled);
        save();
    }

    // --- NIEŚMIERTELNOŚĆ PODCZAS PIERWSZEGO WYBORU MOCY ---
    public void setPickingFirstPower(UUID uuid, boolean active) {
        if (active) pickingFirstPower.add(uuid);
        else pickingFirstPower.remove(uuid);
    }

    public void grantFirstPickGrace(UUID uuid, long durationMs) {
        pickingFirstPower.remove(uuid);
        firstPickGraceUntil.put(uuid, System.currentTimeMillis() + durationMs);
    }

    public boolean isFirstPickProtected(UUID uuid) {
        if (pickingFirstPower.contains(uuid)) return true;
        Long until = firstPickGraceUntil.get(uuid);
        if (until != null) {
            if (System.currentTimeMillis() <= until) return true;
            firstPickGraceUntil.remove(uuid);
        }
        return false;
    }

    // --- STATUS TXT RESOURCE PACK ---
    public void setTxtPackLoaded(UUID uuid, boolean loaded) {
        if (loaded) txtPackLoaded.add(uuid);
        else txtPackLoaded.remove(uuid);
    }

    public boolean hasTxtPackLoaded(UUID uuid) {
        return txtPackLoaded.contains(uuid);
    }

    // --- PRZEDMIOTY MOCY NA PASKU (/pasek) ---
    public boolean isHotbarItemEnabled(UUID uuid, int powerSlot) {
        boolean def = plugin.getConfig().getBoolean("hotbar-items.enabled-by-default", true);
        return config.getBoolean(uuid + ".hotbar.enabled_" + powerSlot, def);
    }

    public void setHotbarItemEnabled(UUID uuid, int powerSlot, boolean enabled) {
        config.set(uuid + ".hotbar.enabled_" + powerSlot, enabled);
        save();
    }

    public int getHotbarSlot(UUID uuid, int powerSlot) {
        int defHuman = plugin.getConfig().getInt("hotbar-items.default-slot-" + powerSlot, powerSlot == 1 ? 9 : 8);
        int defIdx = Math.max(0, Math.min(8, defHuman - 1));
        int saved = config.getInt(uuid + ".hotbar.slot_" + powerSlot, defIdx);
        return Math.max(0, Math.min(8, saved));
    }

    public void setHotbarSlot(UUID uuid, int powerSlot, int invSlot0to8) {
        config.set(uuid + ".hotbar.slot_" + powerSlot, Math.max(0, Math.min(8, invSlot0to8)));
        save();
    }

    public boolean isOpNoCooldown(UUID uuid) {
        return opNoCooldown.contains(uuid);
    }

    public boolean toggleOpNoCooldown(UUID uuid) {
        if (opNoCooldown.contains(uuid)) {
            opNoCooldown.remove(uuid);
            return false;
        }
        opNoCooldown.add(uuid);
        setCooldownEnd(uuid, 1, 0L);
        setCooldownEnd(uuid, 2, 0L);
        return true;
    }

    public long getCooldownEnd(UUID uuid, int slot) {
        long[] arr = cooldowns.computeIfAbsent(uuid, k -> new long[]{0L, 0L});
        return arr[slot - 1];
    }

    public void setCooldownEnd(UUID uuid, int slot, long endMillis) {
        long[] arr = cooldowns.computeIfAbsent(uuid, k -> new long[]{0L, 0L});
        arr[slot - 1] = endMillis;
    }

    public void resetAllCooldowns() {
        cooldowns.clear();
    }

    public void resetPlayerToStart(UUID uuid) {
        config.set(uuid.toString(), null);
        save();
        cooldowns.remove(uuid);
        opNoCooldown.remove(uuid);
        clearTransient(uuid);
    }

    public void resetAllToStart() {
        for (String key : new ArrayList<>(config.getKeys(false))) {
            config.set(key, null);
        }
        save();
        cooldowns.clear();
        opNoCooldown.clear();
        fallImmunity.clear();
        reflectUntil.clear();
        meteorSlamUntil.clear();
        meteorLaunchedAt.clear();
    }

    public void setFallImmunity(UUID uuid, long untilMillis) {
        fallImmunity.put(uuid, untilMillis);
    }

    public boolean hasFallImmunity(UUID uuid) {
        Long until = fallImmunity.get(uuid);
        return until != null && System.currentTimeMillis() <= until;
    }

    public void setReflectUntil(UUID uuid, long untilMillis) {
        reflectUntil.put(uuid, untilMillis);
    }

    public boolean isReflecting(UUID uuid) {
        Long until = reflectUntil.get(uuid);
        return until != null && System.currentTimeMillis() <= until;
    }

    public boolean startReflectPass(UUID uuid) { return reflectingNow.add(uuid); }
    public void endReflectPass(UUID uuid) { reflectingNow.remove(uuid); }

    public void markElytraGlide(UUID uuid, long now) { lastElytraGlide.put(uuid, now); }

    public boolean wasGlidingRecently(UUID uuid, long now, long graceMs) {
        Long last = lastElytraGlide.get(uuid);
        return last != null && (now - last) <= graceMs;
    }

    public void armMeteorSlam(UUID uuid, long now, long durationMs) {
        meteorLaunchedAt.put(uuid, now);
        meteorSlamUntil.put(uuid, now + durationMs);
    }

    public boolean isMeteorSlamReady(UUID uuid, long now) {
        Long until = meteorSlamUntil.get(uuid);
        Long launched = meteorLaunchedAt.get(uuid);
        if (until == null || launched == null) return false;
        if (now > until) { clearMeteorSlam(uuid); return false; }
        return (now - launched) >= 350L;
    }

    public void clearMeteorSlam(UUID uuid) {
        meteorSlamUntil.remove(uuid);
        meteorLaunchedAt.remove(uuid);
    }

    public boolean registerSneakTap(UUID uuid, long now, long windowMs) {
        Long prev = lastSneakTap.get(uuid);
        if (prev != null && (now - prev) <= windowMs) {
            lastSneakTap.remove(uuid);
            return true;
        }
        lastSneakTap.put(uuid, now);
        return false;
    }

    public boolean canTriggerInteract(UUID uuid, long now) {
        Long prev = lastInteractTrigger.get(uuid);
        if (prev != null && (now - prev) < 250L) return false;
        lastInteractTrigger.put(uuid, now);
        return true;
    }

    public void recordLocation(UUID uuid, Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        Deque<Location> hist = locationHistory.computeIfAbsent(uuid, k -> new ArrayDeque<>());
        if (!hist.isEmpty() && hist.peekLast().getWorld() != loc.getWorld()) hist.clear();
        hist.addLast(loc.clone());
        while (hist.size() > 5) hist.removeFirst();
    }

    public Location getRecallLocation(UUID uuid, Location current) {
        Deque<Location> hist = locationHistory.get(uuid);
        if (hist == null || hist.isEmpty() || current == null || current.getWorld() == null) return null;
        Location oldest = hist.peekFirst();
        if (oldest == null || oldest.getWorld() != current.getWorld()) return null;
        return oldest.clone();
    }

    public Set<Block> getTempWallBlocks() { return tempWallBlocks; }

    public void clearTransient(UUID uuid) {
        lastSneakTap.remove(uuid);
        lastInteractTrigger.remove(uuid);
        meteorSlamUntil.remove(uuid);
        meteorLaunchedAt.remove(uuid);
        reflectUntil.remove(uuid);
        reflectingNow.remove(uuid);
        lastElytraGlide.remove(uuid);
        locationHistory.remove(uuid);
        pickingFirstPower.remove(uuid);
        firstPickGraceUntil.remove(uuid);
        txtPackLoaded.remove(uuid);
    }
}
