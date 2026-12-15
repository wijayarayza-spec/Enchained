package com.elementalchains;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.scoreboard.Team;

import java.util.EnumSet;
import java.util.Set;

/** Decides who counts as an "enemy" - the owner, their pets and teammates never do. */
public final class TargetUtil {
    private static final Set<Material> WATER_BLOCKS = EnumSet.of(
            Material.WATER, Material.BUBBLE_COLUMN, Material.KELP, Material.KELP_PLANT,
            Material.SEAGRASS, Material.TALL_SEAGRASS);

    private final ElementalChainsPlugin plugin;

    public TargetUtil(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isValidEnemy(Player owner, LivingEntity target) {
        if (owner == null || target == null) {
            return false;
        }
        if (target.getUniqueId().equals(owner.getUniqueId())) {
            return false;
        }
        if (target instanceof ArmorStand || !target.isValid() || target.isDead()) {
            return false;
        }
        if (plugin.fireCircles() != null && plugin.fireCircles().isCore(target)) {
            return false; // a Fire Chain healing core is never an "enemy"
        }
        if (target instanceof Tameable tame && tame.isTamed()
                && owner.getUniqueId().equals(tame.getOwnerUniqueId())) {
            return false;
        }
        if (target instanceof Player p) {
            GameMode gm = p.getGameMode();
            if (gm == GameMode.SPECTATOR) {
                return false;
            }
            if (gm == GameMode.CREATIVE && !plugin.getConfig().getBoolean("settings.affect-creative-players", false)) {
                return false;
            }
            return !isProtectedTeammate(owner, p);
        }
        return plugin.getConfig().getBoolean("settings.affect-mobs", true);
    }

    private boolean isProtectedTeammate(Player owner, Player other) {
        if (plugin.getConfig().getBoolean("settings.team-friendly-fire", false)) {
            return false;
        }
        Team team = owner.getScoreboard().getEntryTeam(owner.getName());
        return team != null && !team.allowFriendlyFire() && team.hasEntry(other.getName());
    }

    /** Nearest valid enemy player or hostile mob to the owner within the radius, or null. */
    public LivingEntity nearestEnemy(Player owner, double radius) {
        return nearestEnemy(owner, radius, false);
    }

    /** includePassive=true also considers non-hostile mobs (cows, villagers...). */
    public LivingEntity nearestEnemy(Player owner, double radius, boolean includePassive) {
        LivingEntity best = null;
        double bestDist = radius * radius;
        for (Entity e : owner.getNearbyEntities(radius, radius, radius)) {
            if (!(e instanceof LivingEntity le)) {
                continue;
            }
            if (!includePassive && !(le instanceof Player) && !(le instanceof Enemy)) {
                continue;
            }
            if (!isValidEnemy(owner, le)) {
                continue;
            }
            double d = le.getLocation().distanceSquared(owner.getLocation());
            if (d <= bestDist) {
                bestDist = d;
                best = le;
            }
        }
        return best;
    }

    public static boolean isUnderwater(Player p) {
        Block b = p.getEyeLocation().getBlock();
        if (WATER_BLOCKS.contains(b.getType())) {
            return true;
        }
        BlockData data = b.getBlockData();
        return data instanceof Waterlogged w && w.isWaterlogged();
    }

    /** Y of the walkable surface near (x, y, z), searching a few blocks down. */
    public static double surfaceY(org.bukkit.World world, double x, double y, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int by = (int) Math.floor(y) + 1;
        for (int i = 0; i < 6; i++) {
            Block b = world.getBlockAt(bx, by - i, bz);
            if (!b.isPassable()) {
                return by - i + 1.0;
            }
        }
        return y;
    }
}
