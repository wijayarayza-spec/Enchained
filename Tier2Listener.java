package com.elementalchains;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Tier II right-click abilities ("right-click with an empty offhand") + Basalt Walker + Nimbus protection.
 * Minecraft sends no empty-hand right-click in the air to the server, so the main hand must hold an item
 * (the soulbound chain is perfect). Items that have their own right-click use (food, bows, blocks...) are
 * never hijacked.
 */
public final class Tier2Listener implements Listener {
    private static final Set<Material> USABLE = EnumSet.of(Material.BOW, Material.CROSSBOW, Material.TRIDENT,
            Material.SHIELD, Material.FISHING_ROD, Material.ENDER_PEARL, Material.ENDER_EYE, Material.SNOWBALL,
            Material.EGG, Material.WIND_CHARGE, Material.EXPERIENCE_BOTTLE, Material.POTION, Material.SPLASH_POTION,
            Material.LINGERING_POTION, Material.FIREWORK_ROCKET, Material.ELYTRA, Material.FLINT_AND_STEEL,
            Material.SPYGLASS, Material.GOAT_HORN, Material.BRUSH, Material.BONE_MEAL, Material.FIRE_CHARGE,
            Material.LEAD, Material.NAME_TAG, Material.SADDLE, Material.COMPASS, Material.MAP, Material.FILLED_MAP);

    private final ElementalChainsPlugin plugin;

    public Tier2Listener(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean usableMainHand(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Material m = item.getType();
        // our own items are fine; anything with a vanilla right-click use is not
        if (plugin.chains().isBoundItem(item)) {
            return false;
        }
        return m.isEdible() || m.isBlock() || USABLE.contains(m) || m.name().endsWith("_BUCKET");
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player p = e.getPlayer();
        ChainType type = plugin.chains().getEquipped(p);
        if (type == null || plugin.chains().getTier(p) < 2 || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (!p.getInventory().getItemInOffHand().getType().isAir()) {
            return; // the offhand must be EMPTY
        }
        ItemStack main = p.getInventory().getItemInMainHand();
        if (plugin.chains().isSpecialItem(main) || (plugin.chains().getChainType(main) != null && !plugin.chains().isBoundItem(main))) {
            return; // Chain Remove / Evolve Soul / Book / chain tokens do their own thing
        }
        if (a == Action.RIGHT_CLICK_BLOCK) {
            Block b = e.getClickedBlock();
            if (b != null && b.getType().isInteractable() && !p.isSneaking()) {
                return; // opening a door/chest etc.
            }
            if (!main.getType().isAir() && !plugin.chains().isBoundItem(main)) {
                return; // never hijack tools / blocks used on blocks
            }
        } else if (usableMainHand(main)) {
            return;
        }

        switch (type) {
            case LIGHTNING -> plugin.tier2().abilities.lightningDash(p);
            case WATER -> plugin.tier2().abilities.sharkBite(p);
            case FIRE -> plugin.tier2().fireball.use(p);
            case AIR -> plugin.tier2().nimbus.summon(p);
            case EARTH -> plugin.tier2().drill.onHold(p);
        }
        e.setUseItemInHand(Event.Result.DENY);
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setCancelled(true);
    }

    // ------------------------------------------------------------ Basalt Walker

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedBlock()) {
            return;
        }
        Player p = e.getPlayer();
        if (plugin.chains().isTier2(p, ChainType.FIRE)) {
            plugin.tier2().basalt.onMove(p, e.getTo());
        }
    }

    // ---------------------------------------------------------- Last Stand

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && plugin.chains().isTier2(p, ChainType.EARTH)) {
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> plugin.tier2().lastStand.check(p));
        }
    }

    // ------------------------------------------------------ Nimbus protection

    /** Only the owner can ever get on a Nimbus (so nobody can steal control of it). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMount(EntityMountEvent e) {
        UUID owner = plugin.tier2().nimbus.ownerOf(e.getMount());
        if (owner != null && !owner.equals(e.getEntity().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Entity target = e.getRightClicked();
        UUID owner = plugin.tier2().nimbus.ownerOf(target);
        if (owner != null && !owner.equals(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
        }
    }
}
