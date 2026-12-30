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

    public PowerExecutor(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
        this.fireballKey = new NamespacedKey(plugin, "smp_fireball");
    }

    public NamespacedKey getFireballKey() {
        return fireballKey;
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

        if (execute(player, power)) {
            if (plugin.getAntiCheat() != null) {
                plugin.getAntiCheat().grantGrace(player.getUniqueId(), 5000L);
            }
            if (!noCd) {
                data.setCooldownEnd(player.getUniqueId(), slot, now + power.getCooldownMillis());
                if (plugin.getHotbar() != null) {
                    plugin.getHotbar().applyVisualCooldown(player, slot, power.getCooldownSeconds());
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
            case BLACK_HOLE -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, dir, 10.0);
                Location center = (hit != null && hit.getHitPosition() != null)
                        ? hit.getHitPosition().toLocation(player.getWorld()).subtract(dir.clone().multiply(0.8)).add(0, 1.0, 0)
                        : eye.clone().add(dir.clone().multiply(7.0));
                player.getWorld().playSound(center, Sound.ENTITY_ENDERMAN_STARE, 0.8f, 0.6f);
                for (int pulse = 0; pulse < 6; pulse++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (center.getWorld() == null) return;
                        center.getWorld().spawnParticle(Particle.REVERSE_PORTAL, center, 45, 2.2, 1.4, 2.2, 0.2);
                        center.getWorld().spawnParticle(Particle.SQUID_INK, center, 18, 0.7, 0.7, 0.7, 0.05);
                        for (Entity e : center.getWorld().getNearbyEntities(center, 7.0, 5.0, 7.0)) {
                            if (e instanceof LivingEntity target && !e.equals(player)) {
                                Vector pull = safeDir(target.getLocation(), center).multiply(0.75);
                                target.setVelocity(pull.setY(Math.max(0.15, pull.getY())));
                                target.damage(1.5, player);
                            }
                        }
                    }, pulse * 10L);
                }
            }
            case TORNADO -> {
                Vector dir = loc.getDirection().setY(0);
                if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
                Vector step = dir.normalize().multiply(1.1);
                Location origin = loc.clone().add(0, 0.3, 0);
                player.getWorld().playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, 1.0f, 0.85f);
                for (int i = 1; i <= 9; i++) {
                    final int idx = i;
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        Location cur = origin.clone().add(step.clone().multiply(idx));
                        if (cur.getWorld() == null) return;
                        for (double h = 0.0; h <= 3.2; h += 0.4) {
                            double rad = 0.5 + h * 0.45;
                            double ang = (idx * 1.4) + h * 2.0;
                            cur.getWorld().spawnParticle(Particle.CLOUD,
                                    cur.clone().add(Math.cos(ang) * rad, h, Math.sin(ang) * rad), 2, 0.1, 0.05, 0.1, 0.02);
                        }
                        for (Entity e : cur.getWorld().getNearbyEntities(cur, 2.5, 3.0, 2.5)) {
                            if (e instanceof LivingEntity target && !e.equals(player)) {
                                target.setVelocity(new Vector((Math.random() - 0.5) * 0.7, 0.95, (Math.random() - 0.5) * 0.7));
                                target.damage(4.0, player);
                            }
                        }
                    }, i * 2L);
                }
            }
            case HEAL_AURA -> {
                healPlayer(player, 6.0);
                player.setFireTicks(0);
                player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 80, 1));
                player.getWorld().spawnParticle(Particle.HEART, loc.clone().add(0, 1.4, 0), 14, 0.8, 0.6, 0.8, 0.05);
                player.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.0, 0), 25, 0.8, 0.8, 0.8, 0.06);
                player.getWorld().playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, 1.0f, 1.35f);
            }
            case STUN -> {
                player.getWorld().playSound(loc, Sound.BLOCK_BELL_RESONATE, 1.0f, 0.85f);
                player.getWorld().spawnParticle(Particle.FLASH, loc.clone().add(0, 1.0, 0), 1);
                player.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc.clone().add(0, 1.0, 0), 45, 2.5, 0.8, 2.5, 0.12);
                for (Entity e : player.getNearbyEntities(6.0, 4.0, 6.0)) {
                    if (e instanceof LivingEntity target && !e.equals(player)) {
                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 50, 3));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0));
                        target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 1));
                    }
                }
            }
            case METEOR_RAIN -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTraceBlocks(eye, dir, 14.0);
                Location targetArea = (hit != null && hit.getHitPosition() != null)
                        ? hit.getHitPosition().toLocation(player.getWorld())
                        : eye.clone().add(dir.clone().multiply(11.0));
                player.getWorld().playSound(loc, Sound.ENTITY_BLAZE_AMBIENT, 1.0f, 0.7f);
                for (int i = 0; i < 5; i++) {
                    final int idx = i;
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (targetArea.getWorld() == null) return;
                        double ox = (Math.random() - 0.5) * 5.0;
                        double oz = (Math.random() - 0.5) * 5.0;
                        Location impact = targetArea.clone().add(ox, 0.4, oz);
                        Location sky = impact.clone().add(0, 10.0, 0);
                        drawParticleLine(sky, impact, Particle.FLAME);
                        impact.getWorld().spawnParticle(Particle.EXPLOSION, impact, 3, 0.6, 0.4, 0.6, 0.02);
                        impact.getWorld().playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.2f);
                        for (Entity e : impact.getWorld().getNearbyEntities(impact, 3.2, 3.2, 3.2)) {
                            if (e instanceof LivingEntity target && !e.equals(player)) {
                                target.setFireTicks(Math.max(target.getFireTicks(), 60));
                                target.damage(4.0, player);
                            }
                        }
                    }, idx * 6L);
                }
            }
            case CLONE_DASH -> {
                Location decoyLoc = loc.clone();
                Vector back = loc.getDirection().setY(0).multiply(-1);
                if (back.lengthSquared() < 1e-4) back = new Vector(0, 0, -1);
                player.setVelocity(back.normalize().multiply(1.35).setY(0.42));
                player.setFallDistance(0f);
                plugin.getData().setFallImmunity(player.getUniqueId(), System.currentTimeMillis() + 3000L);
                player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 40, 0, false, false));
                player.getWorld().spawnParticle(Particle.LARGE_SMOKE, decoyLoc.clone().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.05);
                player.getWorld().playSound(decoyLoc, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.0f, 1.2f);

                org.bukkit.entity.ArmorStand clone = decoyLoc.getWorld().spawn(decoyLoc, org.bukkit.entity.ArmorStand.class, as -> {
                    as.setArms(true);
                    as.setBasePlate(false);
                    as.setInvulnerable(true);
                    as.setGravity(false);
                    as.customName(Text.cc("&#74B9FF" + player.getName()));
                    as.setCustomNameVisible(true);
                    if (player.getEquipment() != null && as.getEquipment() != null) {
                        as.getEquipment().setHelmet(player.getEquipment().getHelmet());
                        as.getEquipment().setChestplate(player.getEquipment().getChestplate());
                        as.getEquipment().setLeggings(player.getEquipment().getLeggings());
                        as.getEquipment().setBoots(player.getEquipment().getBoots());
                    }
                });
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Location boom = clone.getLocation();
                    if (clone.isValid()) clone.remove();
                    if (boom.getWorld() == null) return;
                    boom.getWorld().spawnParticle(Particle.EXPLOSION, boom.clone().add(0, 1, 0), 4, 0.8, 0.8, 0.8, 0.02);
                    boom.getWorld().playSound(boom, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
                    for (Entity e : boom.getWorld().getNearbyEntities(boom, 4.5, 4.0, 4.5)) {
                        if (e instanceof LivingEntity target && !e.equals(player)) {
                            target.damage(4.5, player);
                            target.setVelocity(safeDir(boom, target.getLocation()).multiply(1.0).setY(0.4));
                        }
                    }
                }, 45L);
            }
            case BERSERK_LEAP -> {
                Location eye = player.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                RayTraceResult hit = player.getWorld().rayTraceEntities(
                        eye, dir, 12.0, 1.3, e -> e instanceof LivingEntity && !e.equals(player));
                if (hit == null || !(hit.getHitEntity() instanceof LivingEntity target)) {
                    player.sendActionBar(Text.cc(power.getStyledName() + " &8• &cNamierz cel (12m)"));
                    return false;
                }
                Location dest = target.getLocation().clone().subtract(dir.clone().setY(0).normalize().multiply(1.1));
                dest.setYaw(loc.getYaw());
                dest.setPitch(loc.getPitch());
                drawParticleLine(loc.clone().add(0, 1, 0), dest.clone().add(0, 1, 0), Particle.CRIT);
                player.teleport(dest);
                player.setFallDistance(0f);
                target.damage(4.0, player);
                target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0));
                player.getWorld().playSound(dest, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.85f);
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
