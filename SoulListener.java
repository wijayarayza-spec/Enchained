package com.elementalchains;

import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Keeps the soulbound chain item locked to its owner: it cannot be dropped, moved, swapped to the
 * offhand, put into containers / crafting / anvils, or picked up by anybody else.
 * Items are recognised by their plugin tag (PDC), never by name.
 */
public final class SoulListener implements Listener {
    private final ElementalChainsPlugin plugin;

    public SoulListener(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean bound(ItemStack item) {
        return plugin.chains().isBoundItem(item);
    }

    private void deny(Player p) {
        plugin.actionBar(p, "soulbound-locked");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (bound(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
            deny(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        boolean involved = bound(e.getCurrentItem()) || bound(e.getCursor());
        if (!involved && e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) {
            involved = bound(p.getInventory().getItem(e.getHotbarButton()));
        }
        if (!involved && e.getClick() == ClickType.SWAP_OFFHAND) {
            involved = bound(p.getInventory().getItemInOffHand());
        }
        if (involved) {
            e.setCancelled(true);
            deny(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (bound(e.getOldCursor()) || e.getNewItems().values().stream().anyMatch(this::bound)) {
            e.setCancelled(true);
        }
    }

    /** F-swap: the chain item may never travel to / from the offhand (the ability itself still works). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (bound(e.getMainHandItem()) || bound(e.getOffHandItem())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        Item entity = e.getItem();
        UUID owner = plugin.chains().getBoundOwner(entity.getItemStack());
        if (owner == null) {
            return;
        }
        if (!(e.getEntity() instanceof Player p) || !p.getUniqueId().equals(owner)) {
            e.setCancelled(true); // nobody else can ever pick up someone's bound chain
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (bound(e.getPlayerItem()) || bound(e.getArmorStandItem())) {
            e.setCancelled(true);
        }
    }
}
