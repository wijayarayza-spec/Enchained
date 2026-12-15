package com.elementalchains;

import org.bukkit.entity.Player;

import java.util.UUID;

/** Holds every Tier II ability manager and cleans them all up together. */
public final class Tier2 {
    public final Tier2Abilities abilities;
    public final FireballManager fireball;
    public final NimbusManager nimbus;
    public final DrillManager drill;
    public final BasaltWalker basalt;
    public final LastStand lastStand;

    public Tier2(ElementalChainsPlugin plugin) {
        this.abilities = new Tier2Abilities(plugin);
        this.fireball = new FireballManager(plugin);
        this.nimbus = new NimbusManager(plugin);
        this.drill = new DrillManager(plugin);
        this.basalt = new BasaltWalker(plugin);
        this.lastStand = new LastStand(plugin);
    }

    /** Removes everything a player's Tier II abilities created (unbind, quit, death...). */
    public void cleanup(Player p) {
        UUID id = p.getUniqueId();
        fireball.remove(id);
        nimbus.remove(id);
        drill.remove(id);
        basalt.restoreOwner(id);
        lastStand.clear(p);
        abilities.forget(id);
    }

    public void cleanup(UUID id) {
        fireball.remove(id);
        nimbus.remove(id);
        drill.remove(id);
        basalt.restoreOwner(id);
        abilities.forget(id);
    }

    public void clearAll() {
        fireball.clearAll();
        nimbus.clearAll();
        drill.clearAll();
        basalt.restoreAll();
    }
}
