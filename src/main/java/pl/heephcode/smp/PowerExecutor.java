package pl.heephcode.smp;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

public class PowerExecutor {
    private final HeephCodeSmpPlugin plugin;

    public PowerExecutor(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
    }

    public void tryUse(Player player, int slot) {
        PlayerDataManager data = plugin.getData();
        int unlocked = data.getUnlockedSlots(player.getUniqueId());

        if (slot > unlocked) {
            player.sendMessage("§7[§eHEEPHCODE§7] §fSlot #" + slot + " jest zablokowany! Odblokujesz go po wejsciu do Netheru.");
            return;
        }

        PowerType power = data.getPower(player.getUniqueId(), slot);
        if (power == null) {
            plugin.openPowerGui(player, slot);
            return;
        }

        long now = System.currentTimeMillis();
        long end = data.getCooldownEnd(player.getUniqueId(), slot);
        if (end > now) {
            double left = (end - now) / 1000.0;
            player.sendActionBar(Component.text(String.format("§7[§e%s§7] §fOdnowienie: §c%.1fs", power.getDisplayName(), left)));
            return;
        }

        execute(player, power);
        data.setCooldownEnd(player.getUniqueId(), slot, now + power.getCooldownMillis());
    }

    private void execute(Player player, PowerType power) {
        Location loc = player.getLocation();

        switch (power) {
            case DASH -> {
                Vector dir = loc.getDirection().normalize();
                Vector vel = new Vector(dir.getX() * 1.65, Math.max(0.32, dir.getY() * 0.95 + 0.25), dir.getZ() * 1.65);
                player.setVelocity(vel);
                player.setFallDistance(0f);
                plugin.getData().setFallImmunity(player.getUniqueId(), System.currentTimeMillis() + 3500L);
                player.getWorld().spawnParticle(Particle.CLOUD, loc.clone().add(0, 0.5, 0), 18, 0.3, 0.2, 0.3, 0.08);
                player.getWorld().playSound(loc, Sound.ENTITY_BREEZE_JUMP, 1.0f, 1.25f);
            }
            case BLINK -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, dir, 7.0);
                Location target = (hit != null && hit.getHitPosition() != null)
                        ? hit.getHitPosition().toLocation(player.getWorld()).subtract(dir.clone().multiply(0.6))
                        : eye.clone().add(dir.clone().multiply(7.0));

                target.setYaw(loc.getYaw());
                target.setPitch(loc.getPitch());
                if (target.getBlock().getType().isSolid()) {
                    target.add(0, 1.0, 0);
                }

                player.getWorld().spawnParticle(Particle.PORTAL, loc.clone().add(0, 1, 0), 25, 0.4, 0.6, 0.4, 0.1);
                player.teleport(target);
                player.setFallDistance(0f);
                player.getWorld().spawnParticle(Particle.REVERSE_PORTAL, target.clone().add(0, 1, 0), 25, 0.4, 0.6, 0.4, 0.08);
                player.getWorld().playSound(target, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.15f);
            }
            case SHOCKWAVE -> {
                player.getWorld().spawnParticle(Particle.EXPLOSION, loc.clone().add(0, 0.5, 0), 3, 1.0, 0.2, 1.0, 0.0);
                player.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
                for (Entity e : player.getNearbyEntities(5.5, 5.5, 5.5)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        Vector push = target.getLocation().toVector().subtract(loc.toVector()).normalize();
                        target.setVelocity(push.multiply(1.35).setY(0.5));
                        target.damage(4.0, player);
                    }
                }
            }
            case FROST -> {
                player.getWorld().spawnParticle(Particle.SNOWFLAKE, loc.clone().add(0, 0.8, 0), 40, 2.0, 0.5, 2.0, 0.05);
                player.getWorld().playSound(loc, Sound.ENTITY_PLAYER_HURT_FREEZE, 1.0f, 1.0f);
                for (Entity e : player.getNearbyEntities(6.0, 6.0, 6.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 2));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 80, 1));
                        target.setFreezeTicks(160);
                    }
                }
            }
            case BLOOD -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 120, 0));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 120, 0));
                player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
                player.getWorld().spawnParticle(Particle.CRIMSON_SPORE, loc.clone().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.05);
                player.getWorld().playSound(loc, Sound.ENTITY_WARDEN_HEARTBEAT, 1.0f, 1.2f);
            }
            case AEGIS -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100, 1));
                player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 0));
                player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc.clone().add(0, 1, 0), 20, 0.5, 0.6, 0.5, 0.1);
                player.getWorld().playSound(loc, Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.1f);
            }
        }
    }
}
