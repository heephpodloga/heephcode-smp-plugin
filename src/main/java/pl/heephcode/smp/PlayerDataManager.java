package pl.heephcode.smp;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class PlayerDataManager {
    private final HeephCodeSmpPlugin plugin;
    private final File file;
    private FileConfiguration config;

    private final Map<UUID, long[]> cooldowns = new HashMap<>();
    private final Map<UUID, Long> fallImmunity = new HashMap<>();
    private final Map<UUID, Integer> openGuiSlot = new HashMap<>();

    public PlayerDataManager(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "players.yml");
        reload();
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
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
        return Math.max(1, config.getInt(uuid + ".unlocked", 1));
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

    public boolean hasPower(UUID uuid, PowerType power) {
        if (power == null) return false;
        return power == getPower(uuid, 1) || power == getPower(uuid, 2);
    }

    public long getCooldownEnd(UUID uuid, int slot) {
        long[] arr = cooldowns.computeIfAbsent(uuid, k -> new long[]{0L, 0L});
        return arr[slot - 1];
    }

    public void setCooldownEnd(UUID uuid, int slot, long endMillis) {
        long[] arr = cooldowns.computeIfAbsent(uuid, k -> new long[]{0L, 0L});
        arr[slot - 1] = endMillis;
    }

    public void setFallImmunity(UUID uuid, long untilMillis) {
        fallImmunity.put(uuid, untilMillis);
    }

    public boolean hasFallImmunity(UUID uuid) {
        Long until = fallImmunity.get(uuid);
        return until != null && System.currentTimeMillis() <= until;
    }

    public void setOpenGuiSlot(UUID uuid, Integer slot) {
        if (slot == null) openGuiSlot.remove(uuid);
        else openGuiSlot.put(uuid, slot);
    }

    public Integer getOpenGuiSlot(UUID uuid) {
        return openGuiSlot.get(uuid);
    }
}
