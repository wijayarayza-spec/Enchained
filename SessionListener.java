package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;

/** Join / quit / death / respawn handling and optional resource-pack delivery. */
public final class SessionListener implements Listener {
    private final ElementalChainsPlugin plugin;

    public SessionListener(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.doubleJump().cleanupStale(p);
        plugin.data().get(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                plugin.chains().refresh(p);
            }
        }, 5L);
        sendResourcePack(p);
    }

    private void sendResourcePack(Player p) {
        if (!plugin.getConfig().getBoolean("resource-pack.enabled", false)) {
            return;
        }
        String url = plugin.getConfig().getString("resource-pack.url", "");
        if (url == null || url.isBlank()) {
            return;
        }
        String sha = plugin.getConfig().getString("resource-pack.sha1", "").trim();
        byte[] hash = null;
        if (sha.length() == 40) {
            try {
                hash = new byte[20];
                for (int i = 0; i < 20; i++) {
                    hash[i] = (byte) Integer.parseInt(sha.substring(i * 2, i * 2 + 2), 16);
                }
            } catch (NumberFormatException ex) {
                plugin.getLogger().warning("resource-pack.sha1 is not valid hex - sending the pack without a hash.");
                hash = null;
            }
        } else if (!sha.isEmpty()) {
            plugin.getLogger().warning("resource-pack.sha1 must be 40 hex characters - sending the pack without a hash.");
        }
        final byte[] finalHash = hash;
        boolean force = plugin.getConfig().getBoolean("resource-pack.required", false);
        var prompt = plugin.mm(plugin.getConfig().getString("resource-pack.prompt", ""));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                p.setResourcePack(url, finalHash, prompt, force);
            }
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        var id = p.getUniqueId();
        plugin.bleed().remove(id);
        plugin.stun().release(id);
        plugin.combat().forget(id);
        plugin.hud().forget(id);
        plugin.specials().forget(id);
        plugin.tier2().cleanup(id);
        plugin.soul().forget(id);
        plugin.chains().onQuit(p);
        plugin.data().saveIfDirty(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        if (e.getKeepInventory()) {
            return;
        }
        boolean dropTokens = plugin.getConfig().getBoolean("settings.drop-chain-items-on-death", false);
        Iterator<ItemStack> it = e.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack drop = it.next();
            if (plugin.chains().isBoundItem(drop)) {
                it.remove(); // the bound chain never drops; it is re-issued on respawn
            } else if (!dropTokens && plugin.chains().getChainType(drop) != null) {
                it.remove();
            }
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                plugin.chains().refresh(p);
            }
        }, 2L);
    }
}
