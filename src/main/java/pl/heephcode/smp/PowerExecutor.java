package pl.heephcode.smp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

public class PowerExecutor {
    private static final List<PotionEffectType> NEGATIVE_EFFECTS = List.of(
            PotionEffectType.POISON,
            PotionEffectType.WITHER,
            PotionEffectType.SLOWNESS,
            PotionEffectType.WEAKNESS,
            PotionEffectType.BLINDNESS,
            PotionEffectType.DARKNESS,
            PotionEffectType.NAUSEA,
            PotionEffectType.HUNGER,
            PotionEffectType.MINING_FATIGUE
    );

    private final HeephCodeSmpPlugin plugin;
    private final NamespacedKey fireballKey;
    private final java.util.Map<java.util.UUID, Location> activeAnchors = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, Long> anchorExpiresAt = new java.util.HashMap<>();

    public PowerExecutor(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.fireballKey = new NamespacedKey(plugin, "smp_fireball");
    }

    public NamespacedKey getFireballKey() {
        return fireballKey;
    }

    public void clearAnchor(java.util.UUID uuid) {
        activeAnchors.remove(uuid);
        anchorExpiresAt.remove(uuid);
    }

    public void tryUse(Player player, int slot) {
        PlayerDataManager data = plugin.getData();
        if (slot > data.getUnlockedSlots(player.getUniqueId())) {
            return;
        }
        PowerType power = data.getPower(player.getUniqueId(), slot);
        if (power == null) {
            plugin.getGui().openDedicatedPickerGui(player, slot, true);
            return;
        }

        boolean noCd = plugin.isAdmin(player) && data.isOpNoCooldown(player.getUniqueId());
        long now = System.currentTimeMillis();
        if (!noCd) {
            long end = data.getCooldownEnd(player.getUniqueId(), slot);
            if (end > now) {
                double left = (end - now) / 1000.0;
                player.sendActionBar(Text.cc(String.format("%s &8• &c%.1fs", power.getStyledName(), left)));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.7f);
                return;
            }
        }

        boolean placingAnchorStage1 = (power == PowerType.PHANTOM_ANCHOR
                && (!activeAnchors.containsKey(player.getUniqueId())
                || anchorExpiresAt.getOrDefault(player.getUniqueId(), 0L) <= now));

        if (execute(player, power)) {
            if (plugin.getAntiCheat() != null) {
                plugin.getAntiCheat().grantGrace(player.getUniqueId(), 5000L);
            }
            if (plugin.getProgression() != null && !placingAnchorStage1) {
                plugin.getProgression().onPowerUsed(player);
            }
            if (!noCd) {
                if (placingAnchorStage1) {
                    // 1. etap Kotwicy Astralnej: tylko 0.5s przerwy, żeby móc cofnąć się w dowolnym momencie przez 15s!
                    data.setCooldownEnd(player.getUniqueId(), slot, now + 500L);
                } else {
                    long cdMs = plugin.getProgression() != null
                            ? plugin.getProgression().getEffectiveCooldownMillis(player.getUniqueId(), power)
                            : power.getCooldownMillis();
                    data.setCooldownEnd(player.getUniqueId(), slot, now + cdMs);
                    if (plugin.getHotbar() != null) {
                        plugin.getHotbar().applyVisualCooldown(player, slot, (int) Math.max(1, Math.round(cdMs / 1000.0)));
                    }
                }
            }
        }
    }

    public void tryUseByPower(Player player, PowerType power) {
        if (power == null) return;
        int slot = plugin.getData().findPowerSlot(player.getUniqueId(), power);
        if (slot == -1) {
            player.sendMessage(Text.cc("&8» &7Nie masz mocy " + power.getStyledName() + " &8(/moce)"));
            return;
        }
        tryUse(player, slot);
    }

    // Ekskluzywna moc OP: Sąd Ostateczny
    public void executeOpUltimate(Player player) {
        Location center = player.getLocation();
        player.getWorld().playSound(center, Sound.ENTITY_WITHER_SPAWN, 0.8f, 1.1f);
        player.getWorld().playSound(center, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 0.9f);
        player.getWorld().spawnParticle(Particle.EXPLOSION, center.clone().add(0, 1, 0), 8, 3.0, 1.0, 3.0, 0.05);
        player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, center.clone().add(0, 1.2, 0), 80, 4.0, 1.5, 4.0, 0.2);

        for (int i = 0; i < 8; i++) {
            double angle = (Math.PI * 2.0 / 8.0) * i;
            Location bolt = center.clone().add(Math.cos(angle) * 5.0, 0, Math.sin(angle) * 5.0);
            player.getWorld().strikeLightningEffect(bolt);
        }

        for (Entity e : player.getNearbyEntities(10.0, 6.0, 10.0)) {
            if (e instanceof LivingEntity target && !e.equals(player)) {
                Vector push = safeDir(center, target.getLocation());
                target.setVelocity(push.multiply(1.8).setY(0.85));
                target.damage(10.0, player);
                target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 120, 0));
            }
        }
        player.sendActionBar(Text.cc("&#FFD32A👑 Sąd Ostateczny &8• &aAktywowano!"));
    }

    public void triggerMeteorSlam(Player player) {
        Location loc = player.getLocation();
        plugin.getData().clearMeteorSlam(player.getUniqueId());
        player.setFallDistance(0f);

        player.getWorld().spawnParticle(Particle.EXPLOSION, loc.clone().add(0, 0.3, 0), 6, 1.6, 0.2, 1.6, 0.02);
        player.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0, 0.3, 0), 40, 2.2, 0.3, 2.2, 0.08);
        player.getWorld().playSound(loc, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.0f, 0.9f);
        player.getWorld().playSound(loc, Sound.BLOCK_ANVIL_LAND, 0.7f, 0.7f);

        for (Entity e : player.getNearbyEntities(5.0, 4.0, 5.0)) {
            if (e instanceof LivingEntity target && !e.equals(player)) {
                Vector push = safeDir(loc, target.getLocation());
                target.setVelocity(push.multiply(1.15).setY(0.65));
                target.damage(5.0, player);
            }
        }
    }

    public void handleFireballImpact(Fireball fb, Location hitLoc) {
        Player shooter = (fb.getShooter() instanceof Player p) ? p : null;
        Location center = hitLoc != null ? hitLoc : fb.getLocation();
        center.getWorld().spawnParticle(Particle.EXPLOSION, center, 4, 0.8, 0.8, 0.8, 0.02);
        center.getWorld().spawnParticle(Particle.FLAME, center, 35, 1.5, 1.0, 1.5, 0.1);
        center.getWorld().playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.85f, 1.15f);

        for (Entity e : center.getWorld().getNearbyEntities(center, 3.8, 3.8, 3.8)) {
            if (e instanceof LivingEntity target && (shooter == null || !target.equals(shooter))) {
                target.setFireTicks(Math.max(target.getFireTicks(), 60));
                Vector push = safeDir(center, target.getLocation());
                target.setVelocity(push.multiply(0.85).setY(0.4));
                if (shooter != null) target.damage(5.0, shooter);
                else target.damage(5.0);
            }
        }
    }

    public void clearAllTempWalls() {
        for (Block b : new ArrayList<>(plugin.getData().getTempWallBlocks())) {
            if (b.getType() == Material.DEEPSLATE_BRICKS) {
                b.setType(Material.AIR);
            }
        }
        plugin.getData().getTempWallBlocks().clear();
    }

    private boolean execute(Player player, PowerType power) {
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
            case PHANTOM -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 90, 0, false, false));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 90, 1));
                player.getWorld().spawnParticle(Particle.LARGE_SMOKE, loc.clone().add(0, 1, 0), 35, 0.6, 0.8, 0.6, 0.04);
                player.getWorld().playSound(loc, Sound.ENTITY_PHANTOM_FLAP, 1.0f, 1.2f);
            }
            case TIME_RECALL -> {
                Location prev = plugin.getData().getRecallLocation(player.getUniqueId(), loc);
                if (prev == null) {
                    player.sendActionBar(Text.cc(power.getStyledName() + " &8• &cBrak pozycji!"));
                    return false;
                }
                player.getWorld().spawnParticle(Particle.ENCHANT, loc.clone().add(0, 1, 0), 35, 0.6, 0.8, 0.6, 0.2);
                player.teleport(prev);
                player.setFallDistance(0f);
                player.setFireTicks(0);
                healPlayer(player, 4.0);
                player.getWorld().spawnParticle(Particle.PORTAL, prev.clone().add(0, 1, 0), 35, 0.6, 0.8, 0.6, 0.12);
                player.getWorld().playSound(prev, Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.6f);
            }
            case GRAPPLE -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTrace(eye, dir, 18.0,
                        org.bukkit.FluidCollisionMode.NEVER, true, 0.6, e -> !e.equals(player));
                if (hit == null || hit.getHitPosition() == null) {
                    player.sendActionBar(Text.cc(power.getStyledName() + " &8• &cBrak celu (18m)"));
                    return false;
                }
                Location anchor = hit.getHitPosition().toLocation(player.getWorld());
                drawParticleLine(eye, anchor, Particle.CRIT);
                Vector pull = safeDir(loc, anchor).multiply(1.95);
                pull.setY(Math.max(0.45, pull.getY() + 0.35));
                player.setVelocity(pull);
                player.setFallDistance(0f);
                plugin.getData().setFallImmunity(player.getUniqueId(), System.currentTimeMillis() + 4500L);
                player.getWorld().playSound(loc, Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 1.0f, 1.3f);
            }
            case SWAP -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTraceEntities(
                        eye, dir, 15.0, 1.0, e -> e instanceof LivingEntity && !e.equals(player));
                if (hit == null || !(hit.getHitEntity() instanceof LivingEntity target)) {
                    player.sendActionBar(Text.cc(power.getStyledName() + " &8• &cNamierz cel (15m)"));
                    return false;
                }
                Location pLoc = loc.clone();
                Location tLoc = target.getLocation().clone();
                drawParticleLine(pLoc.clone().add(0, 1, 0), tLoc.clone().add(0, 1, 0), Particle.PORTAL);
                player.teleport(tLoc);
                target.teleport(pLoc);
                player.setFallDistance(0f);
                target.setFallDistance(0f);
                player.getWorld().playSound(tLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.85f);
                player.getWorld().playSound(pLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.35f);
            }
            case GRAVITY -> {
                Vector flatDir = loc.getDirection().setY(0);
                if (flatDir.lengthSquared() < 1e-4) flatDir = new Vector(0, 0, 1);
                Location pullPoint = loc.clone().add(flatDir.normalize().multiply(2.0)).add(0, 0.5, 0);
                player.getWorld().spawnParticle(Particle.REVERSE_PORTAL, pullPoint, 50, 2.2, 0.8, 2.2, 0.15);
                player.getWorld().playSound(loc, Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 0.8f);
                for (Entity e : player.getNearbyEntities(8.0, 6.0, 8.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        Vector pull = safeDir(target.getLocation(), pullPoint);
                        target.setVelocity(pull.multiply(1.15).setY(0.38));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
                    }
                }
            }
            case SHOCKWAVE -> {
                player.getWorld().spawnParticle(Particle.EXPLOSION, loc.clone().add(0, 0.5, 0), 3, 1.0, 0.2, 1.0, 0.0);
                player.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
                for (Entity e : player.getNearbyEntities(5.5, 5.5, 5.5)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        Vector push = safeDir(loc, target.getLocation());
                        target.setVelocity(push.multiply(1.35).setY(0.5));
                        target.damage(4.0, player);
                    }
                }
            }
            case LIGHTNING -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult entityHit = player.getWorld().rayTraceEntities(
                        eye, dir, 14.0, 1.2, e -> e instanceof LivingEntity && !e.equals(player));
                Location strikeLoc;
                if (entityHit != null && entityHit.getHitEntity() != null) {
                    strikeLoc = entityHit.getHitEntity().getLocation();
                } else {
                    RayTraceResult blockHit = player.getWorld().rayTraceBlocks(eye, dir, 14.0);
                    strikeLoc = (blockHit != null && blockHit.getHitPosition() != null)
                            ? blockHit.getHitPosition().toLocation(player.getWorld())
                            : eye.clone().add(dir.clone().multiply(10.0));
                }

                player.getWorld().strikeLightningEffect(strikeLoc);
                player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, strikeLoc.clone().add(0, 1, 0), 35, 1.2, 1.2, 1.2, 0.15);
                player.getWorld().playSound(strikeLoc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7f, 1.1f);

                for (Entity e : strikeLoc.getWorld().getNearbyEntities(strikeLoc, 3.5, 3.5, 3.5)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        target.damage(6.0, player);
                        target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0));
                    }
                }
            }
            case FIREBALL -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                Fireball fb = player.getWorld().spawn(eye.clone().add(dir.clone().multiply(1.2)), Fireball.class, spawned -> {
                    spawned.setShooter(player);
                    spawned.setDirection(dir.clone().multiply(1.35));
                    spawned.setVelocity(dir.clone().multiply(1.35));
                    spawned.setYield(0f);
                    spawned.setIsIncendiary(false);
                    spawned.getPersistentDataContainer().set(fireballKey, PersistentDataType.BYTE, (byte) 1);
                });
                player.getWorld().spawnParticle(Particle.FLAME, fb.getLocation(), 16, 0.2, 0.2, 0.2, 0.05);
                player.getWorld().playSound(loc, Sound.ENTITY_BLAZE_SHOOT, 1.0f, 1.0f);
            }
            case METEOR -> {
                Vector horiz = loc.getDirection().setY(0);
                if (horiz.lengthSquared() > 0.001) horiz.normalize().multiply(0.75);
                player.setVelocity(new Vector(horiz.getX(), 1.32, horiz.getZ()));
                player.setFallDistance(0f);
                long now = System.currentTimeMillis();
                plugin.getData().setFallImmunity(player.getUniqueId(), now + 6000L);
                plugin.getData().armMeteorSlam(player.getUniqueId(), now, 5500L);
                player.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0, 0.5, 0), 25, 0.4, 0.3, 0.4, 0.08);
                player.getWorld().playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.9f);
            }
            case SONIC_BOOM -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                player.getWorld().playSound(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 1.1f);
                List<LivingEntity> hitTargets = new ArrayList<>();
                for (double d = 1.0; d <= 14.0; d += 1.0) {
                    Location pt = eye.clone().add(dir.clone().multiply(d));
                    player.getWorld().spawnParticle(Particle.SONIC_BOOM, pt, 1, 0, 0, 0, 0);
                    for (Entity e : player.getWorld().getNearbyEntities(pt, 1.4, 1.4, 1.4)) {
                        if (e instanceof LivingEntity target && !e.equals(player) && !hitTargets.contains(target)) {
                            hitTargets.add(target);
                            target.damage(6.0, player);
                            target.setVelocity(dir.clone().multiply(1.1).setY(0.35));
                        }
                    }
                }
            }
            case NOVA -> {
                player.getWorld().playSound(loc, Sound.ENTITY_BLAZE_SHOOT, 1.0f, 0.7f);
                for (int i = 0; i < 36; i++) {
                    double angle = (Math.PI * 2.0 / 36.0) * i;
                    Location ring = loc.clone().add(Math.cos(angle) * 3.5, 0.6, Math.sin(angle) * 3.5);
                    player.getWorld().spawnParticle(Particle.FLAME, ring, 3, 0.2, 0.2, 0.2, 0.08);
                }
                for (Entity e : player.getNearbyEntities(6.0, 4.0, 6.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        target.setFireTicks(Math.max(target.getFireTicks(), 80));
                        Vector push = safeDir(loc, target.getLocation());
                        target.setVelocity(push.multiply(1.1).setY(0.4));
                        target.damage(4.5, player);
                    }
                }
            }
            case SHARPSHOOT -> {
                Location eye = player.getEyeLocation();
                Vector baseDir = eye.getDirection().normalize();
                double[] yawOffsets = {-0.18, -0.09, 0.0, 0.09, 0.18};
                for (double off : yawOffsets) {
                    Vector shotDir = baseDir.clone().rotateAroundY(off).normalize();
                    Arrow arrow = player.getWorld().spawnArrow(eye.clone().add(shotDir.clone().multiply(0.9)), shotDir, 2.2f, 1.0f);
                    arrow.setShooter(player);
                    arrow.setFireTicks(100);
                    arrow.setDamage(2.5);
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                }
                player.getWorld().playSound(loc, Sound.ITEM_CROSSBOW_SHOOT, 1.0f, 1.15f);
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
            case VENOM -> {
                for (PotionEffectType neg : NEGATIVE_EFFECTS) {
                    player.removePotionEffect(neg);
                }
                player.getWorld().spawnParticle(Particle.WITCH, loc.clone().add(0, 1, 0), 50, 2.4, 0.7, 2.4, 0.08);
                player.getWorld().playSound(loc, Sound.ENTITY_WITCH_DRINK, 1.0f, 0.9f);
                for (Entity e : player.getNearbyEntities(6.0, 5.0, 6.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 80, 0));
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
            case VAMPIRE -> {
                int hits = 0;
                for (Entity e : player.getNearbyEntities(6.0, 5.0, 6.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        target.damage(4.0, player);
                        drawParticleLine(target.getLocation().add(0, 1, 0), loc.clone().add(0, 1, 0), Particle.CRIMSON_SPORE);
                        hits++;
                    }
                }
                if (hits > 0) {
                    healPlayer(player, Math.min(8.0, hits * 3.0));
                    player.getWorld().spawnParticle(Particle.HEART, loc.clone().add(0, 1.5, 0), 10, 0.5, 0.5, 0.5, 0.05);
                } else {
                    healPlayer(player, 2.0);
                    player.getWorld().spawnParticle(Particle.CRIMSON_SPORE, loc.clone().add(0, 1, 0), 25, 1.2, 0.6, 1.2, 0.05);
                }
                player.getWorld().playSound(loc, Sound.ENTITY_WITHER_HURT, 0.7f, 1.4f);
            }
            case REFLECT -> {
                plugin.getData().setReflectUntil(player.getUniqueId(), System.currentTimeMillis() + 4000L);
                player.getWorld().spawnParticle(Particle.ENCHANT, loc.clone().add(0, 1, 0), 40, 0.7, 0.9, 0.7, 0.15);
                player.getWorld().playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.2f);
            }
            case EARTH_WALL -> {
                Vector forward = loc.getDirection().setY(0);
                if (forward.lengthSquared() < 1e-4) forward = new Vector(0, 0, 1);
                forward.normalize();
                Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();
                Location base = loc.clone().add(forward.multiply(2.8));

                List<Block> placed = new ArrayList<>();
                for (int w = -2; w <= 2; w++) {
                    for (int h = 0; h < 3; h++) {
                        Location bLoc = base.clone().add(right.clone().multiply(w)).add(0, h, 0);
                        Block b = bLoc.getBlock();
                        if (b.getType().isAir()) {
                            b.setType(Material.DEEPSLATE_BRICKS);
                            placed.add(b);
                            plugin.getData().getTempWallBlocks().add(b);
                        }
                    }
                }
                if (placed.isEmpty()) {
                    player.sendActionBar(Text.cc(power.getStyledName() + " &8• &cBrak miejsca na mur!"));
                    return false;
                }
                player.getWorld().playSound(base, Sound.BLOCK_DEEPSLATE_BRICKS_PLACE, 1.0f, 0.8f);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    for (Block b : placed) {
                        if (plugin.getData().getTempWallBlocks().remove(b) && b.getType() == Material.DEEPSLATE_BRICKS) {
                            b.setType(Material.AIR);
                        }
                    }
                }, 100L);
            }
            case MIRROR_DOMAIN -> {
                Location center = loc.clone();
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1));
                player.getWorld().playSound(center, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.0f, 1.15f);
                for (Entity e : player.getNearbyEntities(7.0, 4.5, 7.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        Location flipped = target.getLocation().clone();
                        flipped.setYaw((flipped.getYaw() + 180.0f) % 360.0f);
                        target.teleport(flipped);
                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0));
                        target.damage(2.5, player);
                        if (target instanceof Player tp) {
                            tp.sendActionBar(Text.cc("&#81ECEC❖ Wymiar Lustra obrócił Twój wzrok!"));
                        }
                    }
                }
                for (int pulse = 0; pulse < 5; pulse++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (center.getWorld() == null) return;
                        for (int i = 0; i < 24; i++) {
                            double ang = (Math.PI * 2.0 / 24.0) * i;
                            center.getWorld().spawnParticle(Particle.END_ROD,
                                    center.clone().add(Math.cos(ang) * 7.0, 0.8, Math.sin(ang) * 7.0), 1, 0, 0.3, 0, 0.01);
                        }
                    }, pulse * 20L);
                }
            }
            case SOUL_CHAIN -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTraceEntities(
                        eye, dir, 12.0, 1.2, e -> e instanceof LivingEntity && !e.equals(player));
                if (hit == null || !(hit.getHitEntity() instanceof LivingEntity target)) {
                    player.sendActionBar(Text.cc(power.getStyledName() + " &8• &cNamierz cel (12m)"));
                    return false;
                }
                Location anchor = target.getLocation().clone();
                player.getWorld().playSound(anchor, Sound.BLOCK_CHAIN_PLACE, 1.2f, 0.75f);
                if (target instanceof Player tp) {
                    tp.sendActionBar(Text.cc("&#00E5FF⛓ Zostałeś przypięty Łańcuchem Dusz na 5s!"));
                }
                final long[] lastYank = {0L};
                for (int step = 0; step < 20; step++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!target.isValid() || target.isDead()) return;
                        if (target.getWorld() != anchor.getWorld()) return;
                        drawParticleLine(anchor.clone().add(0, 0.8, 0), target.getLocation().clone().add(0, 1.0, 0), Particle.SOUL_FIRE_FLAME);
                        double dist = target.getLocation().distance(anchor);
                        long now = System.currentTimeMillis();
                        if (dist > 4.2 && (now - lastYank[0]) >= 900L) {
                            lastYank[0] = now;
                            Vector pull = safeDir(target.getLocation(), anchor).multiply(1.35).setY(0.32);
                            target.setVelocity(pull);
                            target.damage(3.5, player);
                            target.getWorld().playSound(target.getLocation(), Sound.BLOCK_CHAIN_BREAK, 1.0f, 1.2f);
                        }
                    }, step * 5L);
                }
            }
            case SHADOW_PACT -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTraceEntities(
                        eye, dir, 14.0, 1.2, e -> e instanceof LivingEntity && !e.equals(player));
                if (hit == null || !(hit.getHitEntity() instanceof LivingEntity target)) {
                    player.sendActionBar(Text.cc(power.getStyledName() + " &8• &cNamierz wroga (14m)"));
                    return false;
                }
                target.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0));
                target.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 50, 0));
                player.getWorld().playSound(target.getLocation(), Sound.ENTITY_ENDERMAN_STARE, 0.9f, 0.8f);
                player.sendActionBar(Text.cc("&#FF4757☾ Pakt Cienia aktywny — wybuch za 3.5s!"));
                if (target instanceof Player tp) {
                    tp.sendActionBar(Text.cc("&#FF4757☾ Oznaczono Cię Paktem Cienia (3.5s)!"));
                }
                for (int t = 0; t < 7; t++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!target.isValid() || target.isDead()) return;
                        target.getWorld().spawnParticle(Particle.WITCH, target.getLocation().add(0, 1.1, 0), 14, 0.5, 0.6, 0.5, 0.05);
                    }, t * 10L);
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline() || !target.isValid() || target.isDead()) return;
                    if (player.getWorld() != target.getWorld()) return;
                    if (player.getLocation().distanceSquared(target.getLocation()) > 35.0 * 35.0) return;

                    Location tLoc = target.getLocation();
                    Vector behind = tLoc.getDirection().setY(0);
                    if (behind.lengthSquared() < 1e-4) behind = new Vector(0, 0, 1);
                    Location backstab = tLoc.clone().subtract(behind.normalize().multiply(1.4));
                    backstab.setYaw(tLoc.getYaw());
                    backstab.setPitch(0f);
                    if (backstab.getBlock().getType().isSolid() || backstab.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
                        backstab = tLoc.clone();
                    }
                    if (plugin.getAntiCheat() != null) plugin.getAntiCheat().grantGrace(player.getUniqueId(), 4000L);
                    player.teleport(backstab);
                    player.setFallDistance(0f);
                    target.damage(5.0, player);
                    tLoc.getWorld().spawnParticle(Particle.SWEEP_ATTACK, tLoc.clone().add(0, 1.0, 0), 4, 0.4, 0.3, 0.4, 0.0);
                    tLoc.getWorld().spawnParticle(Particle.PORTAL, tLoc.clone().add(0, 1.0, 0), 35, 0.7, 0.8, 0.7, 0.2);
                    tLoc.getWorld().playSound(tLoc, Sound.ENTITY_WITHER_BREAK_BLOCK, 0.8f, 1.5f);
                }, 70L);
            }
            case CHRONO_BUBBLE -> {
                Location center = loc.clone().add(0, 0.5, 0);
                player.getWorld().playSound(center, Sound.BLOCK_CONDUIT_ACTIVATE, 1.0f, 1.3f);
                for (int step = 0; step < 22; step++) {
                    final int idx = step;
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (center.getWorld() == null) return;
                        if (idx % 2 == 0) {
                            for (int i = 0; i < 20; i++) {
                                double ang = (Math.PI * 2.0 / 20.0) * i;
                                center.getWorld().spawnParticle(Particle.ELECTRIC_SPARK,
                                        center.clone().add(Math.cos(ang) * 6.0, 0.4 + (idx % 3) * 0.6, Math.sin(ang) * 6.0), 1, 0, 0, 0, 0);
                            }
                        }
                        for (Entity e : center.getWorld().getNearbyEntities(center, 6.0, 5.0, 6.0)) {
                            if (e.equals(player)) continue;
                            if (e instanceof LivingEntity target) {
                                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 16, 4, false, false));
                                target.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 16, 2, false, false));
                            } else if (e instanceof org.bukkit.entity.Projectile proj) {
                                // Zamrożenie pocisków w powietrzu (efekt Bullet-Time!)
                                proj.setVelocity(proj.getVelocity().multiply(0.08));
                            }
                        }
                    }, step * 4L);
                }
            }
            case MAGNET_PULSE -> {
                Location center = loc.clone().add(0, 1.0, 0);
                player.getWorld().playSound(center, Sound.BLOCK_LODESTONE_PLACE, 1.2f, 1.4f);
                player.getWorld().playSound(center, Sound.ENTITY_BREEZE_WIND_BURST, 0.8f, 1.3f);
                for (int i = 0; i < 28; i++) {
                    double ang = (Math.PI * 2.0 / 28.0) * i;
                    center.getWorld().spawnParticle(Particle.ELECTRIC_SPARK,
                            center.clone().add(Math.cos(ang) * 4.5, 0, Math.sin(ang) * 4.5), 2, 0.2, 0.2, 0.2, 0.05);
                }
                for (Entity e : player.getNearbyEntities(8.0, 4.5, 8.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        target.damage(3.5, player);
                        Vector push = safeDir(center, target.getLocation()).multiply(0.75).setY(0.55);
                        target.setVelocity(push);
                        if (target instanceof Player tp) {
                            int cur = tp.getInventory().getHeldItemSlot();
                            int next = (cur + 2 + (int) (Math.random() * 5)) % 9;
                            tp.getInventory().setHeldItemSlot(next);
                            tp.sendActionBar(Text.cc("&#FF5252Ω Impuls Magnetyczny przestawił Twój pasek!"));
                        }
                    }
                }
            }
            case PHANTOM_ANCHOR -> {
                java.util.UUID u = player.getUniqueId();
                long now = System.currentTimeMillis();
                Location saved = activeAnchors.get(u);
                long exp = anchorExpiresAt.getOrDefault(u, 0L);

                if (saved != null && exp > now) {
                    activeAnchors.remove(u);
                    anchorExpiresAt.remove(u);
                    if (saved.getWorld() != player.getWorld()) {
                        player.sendActionBar(Text.cc("&#FFD32A⚓ Kotwica była w innym świecie — usunięto!"));
                        return true;
                    }
                    drawParticleLine(loc.clone().add(0, 1, 0), saved.clone().add(0, 1, 0), Particle.END_ROD);
                    if (plugin.getAntiCheat() != null) plugin.getAntiCheat().grantGrace(u, 4000L);
                    player.teleport(saved);
                    player.setFallDistance(0f);
                    healPlayer(player, 3.0);
                    saved.getWorld().spawnParticle(Particle.EXPLOSION, saved.clone().add(0, 1, 0), 3, 0.7, 0.5, 0.7, 0.02);
                    saved.getWorld().playSound(saved, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 1.0f, 1.3f);
                    for (Entity e : player.getNearbyEntities(4.5, 3.5, 4.5)) {
                        if (e instanceof LivingEntity target && !e.equals(player)) {
                            target.damage(4.0, player);
                            target.setVelocity(safeDir(saved, target.getLocation()).multiply(1.1).setY(0.4));
                        }
                    }
                    player.sendActionBar(Text.cc("&#FFD32A⚓ Powrót do Kotwicy Astralnej! (+3 HP)"));
                } else {
                    Location anchorPos = loc.clone();
                    long expireAt = now + 15000L;
                    activeAnchors.put(u, anchorPos);
                    anchorExpiresAt.put(u, expireAt);
                    player.playSound(anchorPos, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.0f, 1.2f);
                    player.sendActionBar(Text.cc("&#FFD32A⚓ Kotwica postawiona (15s) — użyj ponownie, aby wrócić!"));

                    // Widoczny tylko dla właściciela marker Kotwicy przez 15s
                    for (int t = 0; t < 15; t++) {
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (!player.isOnline()) return;
                            if (!anchorPos.equals(activeAnchors.get(u))) return;
                            player.spawnParticle(Particle.END_ROD, anchorPos.clone().add(0, 0.8, 0), 6, 0.25, 0.5, 0.25, 0.01);
                            player.spawnParticle(Particle.PORTAL, anchorPos.clone().add(0, 0.4, 0), 8, 0.3, 0.2, 0.3, 0.05);
                        }, t * 20L);
                    }
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (anchorPos.equals(activeAnchors.get(u))) {
                            activeAnchors.remove(u);
                            anchorExpiresAt.remove(u);
                            if (player.isOnline()) {
                                player.sendActionBar(Text.cc("&#FFD32A⚓ Kotwica Astralna wygasła."));
                            }
                        }
                    }, 300L);
                }
            }
            case RIFT_WALKER -> {
                java.util.UUID u = player.getUniqueId();
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 50, 0, false, false));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 55, 2));
                plugin.getData().setFallImmunity(u, System.currentTimeMillis() + 4000L);
                player.getWorld().playSound(loc, Sound.BLOCK_PORTAL_TRAVEL, 0.55f, 1.5f);
                player.getWorld().spawnParticle(Particle.REVERSE_PORTAL, loc.clone().add(0, 1, 0), 40, 0.6, 0.9, 0.6, 0.15);
                player.sendActionBar(Text.cc("&#E056FD✦ Faza Pustki (2.5s)!"));

                for (int t = 1; t <= 10; t++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!player.isOnline()) return;
                        player.getWorld().spawnParticle(Particle.DRAGON_BREATH, player.getLocation().add(0, 1.0, 0), 8, 0.35, 0.5, 0.35, 0.02);
                    }, t * 5L);
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) return;
                    Location exit = player.getLocation();
                    exit.getWorld().spawnParticle(Particle.PORTAL, exit.clone().add(0, 1, 0), 50, 1.5, 1.0, 1.5, 0.25);
                    exit.getWorld().playSound(exit, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.7f);
                    for (Entity e : player.getNearbyEntities(5.0, 4.0, 5.0)) {
                        if (e instanceof LivingEntity target && !e.equals(player)) {
                            target.damage(5.0, player);
                            target.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 30, 1));
                        }
                    }
                }, 50L);
            }
        }
        return true;
    }

    private Vector safeDir(Location from, Location to) {
        Vector diff = to.toVector().subtract(from.toVector());
        if (diff.lengthSquared() < 1.0e-4) {
            return new Vector(0.0, 0.2, 0.5).normalize();
        }
        return diff.normalize();
    }

    private void healPlayer(Player p, double amount) {
        AttributeInstance attr = p.getAttribute(Attribute.MAX_HEALTH);
        double max = attr != null ? attr.getValue() : 20.0;
        p.setHealth(Math.min(max, p.getHealth() + amount));
    }

    private void drawParticleLine(Location from, Location to, Particle particle) {
        Vector delta = to.toVector().subtract(from.toVector());
        double len = delta.length();
        if (len < 0.1) return;
        int steps = Math.min(24, (int) (len * 3));
        Vector step = delta.multiply(1.0 / Math.max(1, steps));
        Location cur = from.clone();
        for (int i = 0; i <= steps; i++) {
            cur.getWorld().spawnParticle(particle, cur, 2, 0.05, 0.05, 0.05, 0.0);
            cur.add(step);
        }
    }
}
