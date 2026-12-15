package com.elementalchains;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import net.kyori.adventure.title.Title;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Stun (Earth tremor: camera shake) and paralysis (Lightning bolt: no shake, also works on mobs).
 * Players: horizontal + upward movement and attacks are blocked (enforced by AbilityListener).
 * Mobs: awareness is switched off, so they neither move nor attack. One shared per-tick task runs
 * only while a player is stunned.
 */
public final class StunManager {
    private static final int SLOWNESS_AMPLIFIER = 6;

    private static final class MobState {
        BukkitTask task;
        boolean wasAware;
    }

    private final ElementalChainsPlugin plugin;
    private final Map<UUID, Long> stunnedUntil = new HashMap<>();
    private final Set<UUID> shakers = new HashSet<>();
    private final Map<UUID, MobState> paralyzedMobs = new HashMap<>();
    private BukkitTask shakeTask;
    private int shakeTick;

    public StunManager(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean hasAny() {
        return !stunnedUntil.isEmpty();
    }

    public boolean isStunned(Player p) {
        Long end = stunnedUntil.get(p.getUniqueId());
        if (end == null) {
            return false;
        }
        if (System.currentTimeMillis() >= end) {
            release(p.getUniqueId());
            return false;
        }
        return true;
    }

    /** Earth tremor stun - with screen shake. */
    public void stun(Player p, int ticks) {
        apply(p, ticks, true, "stun-title", "stun-subtitle");
    }

    /** Lightning paralysis for a player (no shake) or a mob. Other entity types are ignored. */
    public void paralyze(LivingEntity target, int ticks) {
        if (ticks <= 0) {
            return;
        }
        if (target instanceof Player p) {
            apply(p, ticks, false, "paralyze-title", "paralyze-subtitle");
        } else if (target instanceof Mob m) {
            paralyzeMob(m, ticks);
        }
    }

    private void apply(Player p, int ticks, boolean shake, String titleKey, String subKey) {
        if (ticks <= 0) {
            return;
        }
        long end = System.currentTimeMillis() + ticks * 50L;
        stunnedUntil.merge(p.getUniqueId(), end, Long::max);
        if (shake) {
            shakers.add(p.getUniqueId());
        }
        if (p.isInsideVehicle()) {
            p.leaveVehicle();
        }
        if (p.isGliding()) {
            p.setGliding(false);
        }
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, SLOWNESS_AMPLIFIER, true, false, false));
        p.showTitle(Title.title(plugin.mm(plugin.getConfig().getString("messages." + titleKey, "")),
                plugin.mm(plugin.getConfig().getString("messages." + subKey, "")),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L), Duration.ofMillis(300))));
        if (shakeTask == null) {
            shakeTick = 0;
            shakeTask = Bukkit.getScheduler().runTaskTimer(plugin, this::shake, 1L, 1L);
        }
    }

    private void paralyzeMob(Mob m, int ticks) {
        MobState st = paralyzedMobs.get(m.getUniqueId());
        if (st == null) {
            st = new MobState();
            st.wasAware = m.isAware();
            paralyzedMobs.put(m.getUniqueId(), st);
        } else if (st.task != null) {
            st.task.cancel();
        }
        m.setAware(false);
        m.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, SLOWNESS_AMPLIFIER, true, false, false));
        final UUID id = m.getUniqueId();
        st.task = Bukkit.getScheduler().runTaskLater(plugin, () -> releaseMob(id), ticks);
    }

    private void releaseMob(UUID id) {
        MobState st = paralyzedMobs.remove(id);
        if (st == null) {
            return;
        }
        if (st.task != null) {
            st.task.cancel();
        }
        Entity e = Bukkit.getEntity(id);
        if (e instanceof Mob m && m.isValid()) {
            m.setAware(st.wasAware);
            PotionEffect cur = m.getPotionEffect(PotionEffectType.SLOWNESS);
            if (cur != null && cur.getAmplifier() == SLOWNESS_AMPLIFIER) {
                m.removePotionEffect(PotionEffectType.SLOWNESS);
            }
        }
    }

    private void shake() {
        shakeTick++;
        double intensity = plugin.num("chains.earth.tremor.shake-intensity", 3.0);
        boolean hurt = plugin.getConfig().getBoolean("chains.earth.tremor.shake-hurt-animation", true);
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = stunnedUntil.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null || !p.isOnline() || p.isDead() || now >= e.getValue()) {
                it.remove();
                shakers.remove(e.getKey());
                if (p != null) {
                    endEffects(p);
                }
                continue;
            }
            if (!shakers.contains(e.getKey())) {
                continue; // paralysis: movement lock only, no camera shake
            }
            if (intensity > 0) {
                ThreadLocalRandom r = ThreadLocalRandom.current();
                float sign = (shakeTick % 2 == 0) ? 1f : -1f;
                float dy = (float) (sign * intensity * (0.5 + r.nextDouble() * 0.5));
                float dp = (float) (-sign * intensity * 0.6 * (0.5 + r.nextDouble() * 0.5));
                float pitch = Math.max(-90f, Math.min(90f, p.getLocation().getPitch() + dp));
                p.setRotation(p.getLocation().getYaw() + dy, pitch);
            }
            if (hurt && shakeTick % 8 == 0) {
                p.playHurtAnimation(0f);
            }
        }
        if (stunnedUntil.isEmpty() && shakeTask != null) {
            shakeTask.cancel();
            shakeTask = null;
        }
    }

    private void endEffects(Player p) {
        PotionEffect cur = p.getPotionEffect(PotionEffectType.SLOWNESS);
        if (cur != null && cur.getAmplifier() == SLOWNESS_AMPLIFIER) {
            p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    public void release(UUID uuid) {
        stunnedUntil.remove(uuid);
        shakers.remove(uuid);
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) {
            endEffects(p);
        }
        releaseMob(uuid);
    }

    public void clearAll() {
        for (UUID id : new ArrayList<>(stunnedUntil.keySet())) {
            release(id);
        }
        for (UUID id : new ArrayList<>(paralyzedMobs.keySet())) {
            releaseMob(id);
        }
        if (shakeTask != null) {
            shakeTask.cancel();
            shakeTask = null;
        }
    }
}
