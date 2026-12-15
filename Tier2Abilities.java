package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.NamespacedKey;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Tier II: Lightning Dash and Shark Bite. */
public final class Tier2Abilities {
    private static final Set<Material> HAZARDS = EnumSet.of(Material.LAVA, Material.FIRE, Material.SOUL_FIRE,
            Material.MAGMA_BLOCK, Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.CACTUS,
            Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE, Material.POWDER_SNOW);

    private final ElementalChainsPlugin plugin;
    private final Set<UUID> dashing = new HashSet<>();
    private final Set<UUID> biting = new HashSet<>();

    public Tier2Abilities(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public void forget(UUID id) {
        dashing.remove(id);
        biting.remove(id);
    }

    private ItemStack modelItem(String model) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(NamespacedKey.fromString("elementalchains:" + model));
        item.setItemMeta(meta);
        return item;
    }

    // ===================================================================== DASH

    private boolean isSafe(Location cand, int maxDrop) {
        World w = cand.getWorld();
        if (w == null || cand.getY() <= w.getMinHeight() + 1) {
            return false;
        }
        if (HAZARDS.contains(cand.getBlock().getType()) || HAZARDS.contains(cand.clone().add(0, 1, 0).getBlock().getType())) {
            return false;
        }
        for (int i = 0; i <= maxDrop; i++) {
            Block b = cand.clone().subtract(0, 0.01 + i, 0).getBlock();
            Material m = b.getType();
            if (HAZARDS.contains(m)) {
                return false;
            }
            if (!b.isPassable() || m == Material.WATER) {
                return true; // solid ground (or a water surface) within reach
            }
        }
        return false; // would drop into the void / a deep pit
    }

    public void lightningDash(Player p) {
        UUID id = p.getUniqueId();
        if (plugin.stun().isStunned(p)) {
            plugin.actionBar(p, "stunned");
            return;
        }
        if (dashing.contains(id) || p.isInsideVehicle()) {
            return;
        }
        if (!plugin.abilities().checkCooldown(p, "lightning_dash", "Lightning Dash")) {
            return;
        }
        double dist = Math.max(1.0, plugin.num("chains.lightning.tier2.dash.distance", 8.0));
        int maxDrop = Math.max(1, plugin.getConfig().getInt("chains.lightning.tier2.dash.max-drop", 5));
        World w = p.getWorld();
        Location start = p.getLocation();
        Vector dir = p.getEyeLocation().getDirection().normalize();
        if (p.isOnGround() && dir.getY() < 0) {
            dir.setY(0);
            if (dir.lengthSquared() < 1.0E-4) {
                plugin.actionBar(p, "dash-blocked");
                return;
            }
            dir.normalize();
        }
        BoundingBox box = p.getBoundingBox();
        Location best = null;
        for (double d = 0.5; d <= dist + 1.0E-6; d += 0.5) {
            BoundingBox moved = box.clone().shift(dir.clone().multiply(d));
            if (w.hasCollisionsIn(moved)) {
                break; // never through solid blocks
            }
            Location cand = start.clone().add(dir.clone().multiply(d));
            if (isSafe(cand, maxDrop)) {
                best = cand;
            }
        }
        if (best == null) {
            plugin.actionBar(p, "dash-blocked"); // no cooldown spent
            return;
        }
        plugin.chains().startCooldown(p, "lightning_dash", plugin.num("chains.lightning.tier2.dash.cooldown-seconds", 20));
        dashing.add(id);

        final Location from = start.clone();
        final Location to = best;
        final Vector total = to.toVector().subtract(from.toVector());
        final int steps = Math.max(1, plugin.getConfig().getInt("chains.lightning.tier2.dash.ticks", 4));
        plugin.fx().sounds(from, "chains.lightning.tier2.dash.sounds");
        plugin.fx().particle(Particle.ELECTRIC_SPARK, from.clone().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.3);
        spawnStreak(from.clone().add(0, 1, 0), to.clone().add(0, 1, 0));

        new BukkitRunnable() {
            int i = 0;
            Location prev = from.clone();

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || plugin.stun().isStunned(p)) {
                    dashing.remove(id);
                    cancel();
                    return;
                }
                i++;
                Location target = from.clone().add(total.clone().multiply((double) i / steps));
                target.setYaw(p.getLocation().getYaw());
                target.setPitch(p.getLocation().getPitch());
                trail(prev.clone().add(0, 1, 0), target.clone().add(0, 1, 0));
                p.teleport(target);
                p.setVelocity(new Vector(0, 0, 0));
                prev = target;
                if (i >= steps) {
                    plugin.fx().sounds(target, "chains.lightning.tier2.dash.sounds");
                    plugin.fx().particle(Particle.ELECTRIC_SPARK, target.clone().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.3);
                    dashing.remove(id);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void trail(Location a, Location b) {
        Vector d = b.toVector().subtract(a.toVector());
        double len = d.length();
        if (len < 0.01) {
            return;
        }
        d.normalize();
        for (double t = 0; t <= len; t += 0.35) {
            Location l = a.clone().add(d.clone().multiply(t));
            plugin.fx().particle(Particle.ELECTRIC_SPARK, l, 2, 0.15, 0.4, 0.15, 0.02);
            plugin.fx().dust(l, 2, 0.2, Color.fromRGB(80, 200, 255), 1.3f);
        }
    }

    /** A bright resource-pack streak model left along the dash path for a few ticks. */
    private void spawnStreak(Location a, Location b) {
        World w = a.getWorld();
        Vector d = b.toVector().subtract(a.toVector());
        double len = d.length();
        if (w == null || len < 0.5) {
            return;
        }
        Location mid = a.clone().add(d.clone().multiply(0.5));
        boolean flip = plugin.getConfig().getBoolean("settings.display-model-flip", true);
        ItemDisplay disp = w.spawn(mid, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setItemStack(modelItem("lightning_streak"));
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setViewRange(2.0f);
            e.setTransformation(new Transformation(new Vector3f(), Orient.aim(d, flip),
                    new Vector3f(1.2f, 1.2f, (float) len), new Quaternionf()));
        });
        Bukkit.getScheduler().runTaskLater(plugin, disp::remove, 7L);
    }

    // ================================================================= SHARK BITE

    public void sharkBite(Player owner) {
        UUID oid = owner.getUniqueId();
        if (biting.contains(oid)) {
            return;
        }
        if (!plugin.abilities().checkCooldown(owner, "shark_bite", "Shark Bite")) {
            return;
        }
        double range = Math.max(1.0, plugin.num("chains.water.tier2.bite.range", 10.0));
        long memoryMs = (long) (plugin.num("chains.water.tier2.bite.memory-seconds", 30.0) * 1000);
        UUID lastId = plugin.combat().lastHit(oid, memoryMs);
        Entity e = lastId == null ? null : Bukkit.getEntity(lastId);
        if (!(e instanceof LivingEntity target) || !plugin.targets().isValidEnemy(owner, target)
                || !target.getWorld().equals(owner.getWorld())
                || target.getLocation().distanceSquared(owner.getLocation()) > range * range) {
            plugin.actionBar(owner, "bite-no-target"); // no cooldown spent
            return;
        }
        plugin.chains().startCooldown(owner, "shark_bite", plugin.num("chains.water.tier2.bite.cooldown-seconds", 30));
        biting.add(oid);

        final double scale = Math.max(1.0, plugin.num("chains.water.tier2.bite.scale", 3.0));
        final float hidden = (float) -(scale * 1.0 + 1.2);
        final float up = (float) (scale * 0.3);
        World w = target.getWorld();
        Location base = target.getLocation();
        ItemDisplay mouth = w.spawn(base, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(modelItem("shark_mouth_open"));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setViewRange(3.0f);
            d.setTransformation(new Transformation(new Vector3f(0, hidden, 0), new Quaternionf(),
                    new Vector3f((float) scale), new Quaternionf()));
        });
        plugin.fx().sounds(base, "chains.water.tier2.bite.summon-sounds");
        plugin.fx().particle(Particle.SPLASH, base.clone().add(0, 0.2, 0), 60, 1.0, 0.2, 1.0, 0.3);
        plugin.fx().particle(Particle.BUBBLE_POP, base.clone().add(0, 0.2, 0), 30, 1.0, 0.3, 1.0, 0.05);

        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t++;
                if (!mouth.isValid() || !owner.isOnline()) {
                    finish();
                    return;
                }
                if (t < 12 && target.isValid() && !target.isDead() && t % 2 == 0) {
                    mouth.teleport(target.getLocation()); // follow the target while rising
                }
                if (t == 1) { // rise from the ground
                    mouth.setInterpolationDelay(0);
                    mouth.setInterpolationDuration(8);
                    mouth.setTransformation(new Transformation(new Vector3f(0, up, 0), new Quaternionf(),
                            new Vector3f((float) scale), new Quaternionf()));
                } else if (t == 10) { // SNAP
                    mouth.setItemStack(modelItem("shark_mouth_closed"));
                    bite();
                } else if (t == 16) { // sink again
                    mouth.setInterpolationDelay(0);
                    mouth.setInterpolationDuration(6);
                    mouth.setTransformation(new Transformation(new Vector3f(0, hidden, 0), new Quaternionf(),
                            new Vector3f((float) scale), new Quaternionf()));
                } else if (t >= 23) {
                    finish();
                }
            }

            private void bite() {
                if (!plugin.targets().isValidEnemy(owner, target)) {
                    return; // never the owner; target may have died/left
                }
                DamageUtil.trueDamage(target, plugin.num("chains.water.tier2.bite.damage", 7.0), owner);
                Location hit = target.getLocation().add(0, 0.6, 0);
                plugin.fx().sounds(hit, "chains.water.tier2.bite.attack-sounds");
                plugin.fx().particle(Particle.SPLASH, hit, 80, 0.6, 0.5, 0.6, 0.4);
                plugin.fx().particle(Particle.CRIT, hit, 30, 0.5, 0.5, 0.5, 0.3);
                plugin.fx().dust(hit, 20, 0.5, Color.fromRGB(170, 0, 0), 1.4f);
                if (target.isValid() && !target.isDead()) {
                    int slowTicks = (int) Math.round(plugin.num("chains.water.tier2.bite.slowness-seconds", 6.0) * 20);
                    int amp = Math.max(0, plugin.getConfig().getInt("chains.water.tier2.bite.slowness-amplifier", 1));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, amp, false, true, true));
                }
                // Heal ONLY the owner (blocked while the owner is bleeding).
                double heal = plugin.num("chains.water.tier2.bite.heal", 3.0);
                if (heal > 0 && !owner.isDead() && !plugin.bleed().isBleeding(owner.getUniqueId())) {
                    AttributeInstance max = owner.getAttribute(Attribute.MAX_HEALTH);
                    double maxHp = max == null ? 20.0 : max.getValue();
                    owner.setHealth(Math.min(maxHp, owner.getHealth() + heal));
                    plugin.fx().particle(Particle.HEART, owner.getLocation().add(0, 2, 0), 4, 0.3, 0.2, 0.3, 0.0);
                }
            }

            private void finish() {
                biting.remove(oid);
                if (mouth.isValid()) {
                    mouth.remove();
                }
                cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
