package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Summons a resource-pack shark (an ItemDisplay using the model elementalchains:shark).
 * The shark is purely visual: it has no AI, so it cannot attack anything by itself. After a short
 * lunge, the plugin applies ONE bite to the chosen target and the shark disappears immediately.
 */
public final class SharkSummoner {
    private final ElementalChainsPlugin plugin;
    private final Set<ItemDisplay> active = new HashSet<>();

    public SharkSummoner(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private ItemStack sharkItem() {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(org.bukkit.NamespacedKey.fromString("elementalchains:shark"));
        item.setItemMeta(meta);
        return item;
    }

    /** Returns true if a shark was summoned. */
    public boolean summon(Player owner) {
        double radius = Math.max(2.0, plugin.num("chains.water.shark.search-radius", 16.0));
        LivingEntity target = plugin.targets().nearestEnemy(owner, radius,
                plugin.getConfig().getBoolean("chains.water.shark.target-passive-mobs", false));
        if (target == null) {
            return false;
        }

        double startDistance = Math.max(2.0, plugin.num("chains.water.shark.start-distance", 5.0));
        double scale = Math.max(0.3, plugin.num("chains.water.shark.scale", 2.4));
        int lunge = Math.max(4, plugin.getConfig().getInt("chains.water.shark.lunge-ticks", 9));
        double yawOffset = Math.toRadians(plugin.getConfig().getDouble("chains.water.shark.model-yaw-offset-degrees", 180));

        double bodyHeight = target.getHeight() * 0.5;
        Location targetPoint = target.getLocation().add(0, bodyHeight, 0);
        double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        Vector away = new Vector(Math.cos(a), 0, Math.sin(a));
        Location start = targetPoint.clone().add(away.clone().multiply(startDistance));
        // Face the target: model nose points to +Z, so rotate about Y by atan2(dx, dz).
        float facing = (float) (Math.atan2(-away.getX(), -away.getZ()) + yawOffset);

        ItemDisplay display = start.getWorld().spawn(start, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(sharkItem());
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTeleportDuration(3);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(2.0f);
            d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateY(facing),
                    new Vector3f((float) scale), new Quaternionf()));
        });
        active.add(display);

        plugin.fx().particle(Particle.SPLASH, start, 40, 0.8, 0.5, 0.8, 0.2);
        plugin.fx().particle(Particle.BUBBLE_POP, start, 25, 0.8, 0.5, 0.8, 0.05);
        plugin.fx().sounds(start, "chains.water.shark.summon-sounds");

        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t++;
                if (!display.isValid()) {
                    finish();
                    return;
                }
                if (!owner.isOnline() || owner.isDead() || !target.isValid() || target.isDead()
                        || !target.getWorld().equals(display.getWorld())) {
                    finish();
                    return;
                }
                Location dest = target.getLocation().add(0, bodyHeight, 0);
                if (t < lunge) {
                    if (t % 3 == 1) {
                        display.teleport(dest);
                    }
                    return;
                }
                // ---- the single bite ----
                if (plugin.targets().isValidEnemy(owner, target)) {
                    double dmg = plugin.num("chains.water.shark.damage", 6.0);
                    DamageUtil.trueDamage(target, dmg, owner);
                    if (target.isValid() && !target.isDead()) {
                        plugin.bleed().apply(target, owner);
                    }
                    Location hit = target.getLocation().add(0, bodyHeight, 0);
                    plugin.fx().particle(Particle.SPLASH, hit, 50, 0.6, 0.6, 0.6, 0.3);
                    plugin.fx().particle(Particle.BUBBLE_POP, hit, 20, 0.5, 0.5, 0.5, 0.05);
                    plugin.fx().dust(hit, 12, 0.4, org.bukkit.Color.fromRGB(170, 0, 0), 1.3f);
                    plugin.fx().sounds(hit, "chains.water.shark.attack-sounds");
                }
                finish();
            }

            private void finish() {
                active.remove(display);
                if (display.isValid()) {
                    display.remove();
                }
                cancel();
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    public void clearAll() {
        for (ItemDisplay d : new HashSet<>(active)) {
            if (d.isValid()) {
                d.remove();
            }
        }
        active.clear();
    }
}
