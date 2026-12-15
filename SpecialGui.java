package com.elementalchains;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Evolve Soul (confirmation + evolution animation) and Book of Chain (opening + roulette animation). */
public final class SpecialGui implements Listener {
    private static final int SIZE = 27;

    private static final class EvolveHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class BookHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final ElementalChainsPlugin plugin;
    private final Map<UUID, UUID> pendingEvolve = new HashMap<>();
    private final Map<UUID, BukkitRunnable> animations = new HashMap<>();

    public SpecialGui(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private ItemStack named(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(plugin.mm(name).decoration(TextDecoration.ITALIC, false));
        if (lore.length > 0) {
            List<Component> l = new ArrayList<>();
            for (String s : lore) {
                l.add(plugin.mm(s).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(l);
        }
        it.setItemMeta(meta);
        return it;
    }

    private void fill(Inventory inv, Material pane) {
        ItemStack p = named(pane, " ");
        for (int i = 0; i < SIZE; i++) {
            inv.setItem(i, p);
        }
    }

    private static Color elementColor(ChainType t) {
        return switch (t) {
            case LIGHTNING -> Color.fromRGB(80, 200, 255);
            case FIRE -> Color.fromRGB(255, 120, 20);
            case WATER -> Color.fromRGB(40, 170, 240);
            case AIR -> Color.fromRGB(235, 245, 255);
            case EARTH -> Color.fromRGB(90, 200, 80);
        };
    }

    private int findSlot(Player p, UUID id, boolean evolve) {
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length; i++) {
            UUID found = evolve ? plugin.chains().getEvolveId(c[i]) : plugin.chains().getBookId(c[i]);
            if (id.equals(found)) {
                return i;
            }
        }
        return -1;
    }

    /** Removes exactly ONE of the item in the slot. */
    private void consumeOne(Player p, int slot) {
        ItemStack stack = p.getInventory().getItem(slot);
        if (stack == null) {
            return;
        }
        if (stack.getAmount() > 1) {
            stack.setAmount(stack.getAmount() - 1);
            p.getInventory().setItem(slot, stack);
        } else {
            p.getInventory().setItem(slot, null);
        }
    }

    // ================================================================= EVOLVE

    public void startEvolve(Player p, UUID itemId) {
        if (plugin.data().isRemoverUsed(itemId)) {
            plugin.send(p, "item-used");
            return;
        }
        ChainType bound = plugin.chains().getBound(p);
        if (bound == null) {
            plugin.send(p, "evolve-none"); // not consumed
            return;
        }
        if (plugin.chains().getTier(p) >= 2) {
            plugin.send(p, "evolve-already"); // not consumed
            return;
        }
        pendingEvolve.put(p.getUniqueId(), itemId);

        EvolveHolder holder = new EvolveHolder();
        Inventory inv = Bukkit.createInventory(holder, SIZE, plugin.mm("<gradient:#FFD24A:#FF8A00><bold>Evolve your Soul?</bold></gradient>"));
        holder.inventory = inv;
        fill(inv, Material.GRAY_STAINED_GLASS_PANE);

        ItemStack current = plugin.chains().createDisplay(bound, 1);
        ItemMeta cm = current.getItemMeta();
        List<Component> cl = new ArrayList<>();
        cl.add(plugin.mm("<gray>Your current chain (<gold>Tier I</gold><gray>)").decoration(TextDecoration.ITALIC, false));
        cl.add(Component.empty());
        for (String s : ChainInfo.describe(plugin, bound)) {
            cl.add(plugin.mm(s).decoration(TextDecoration.ITALIC, false));
        }
        cm.lore(cl);
        current.setItemMeta(cm);
        inv.setItem(10, current);

        ItemStack next = plugin.chains().createDisplay(bound, 2);
        ItemMeta nm = next.getItemMeta();
        List<Component> nl = new ArrayList<>();
        nl.add(plugin.mm("<gray>Your chain after evolving").decoration(TextDecoration.ITALIC, false));
        nl.add(Component.empty());
        for (String s : ChainInfo.describeTier2(plugin, bound)) {
            nl.add(plugin.mm(s).decoration(TextDecoration.ITALIC, false));
        }
        nm.lore(nl);
        next.setItemMeta(nm);
        inv.setItem(16, next);

        inv.setItem(13, named(Material.NETHER_STAR, "<gradient:#FFD24A:#FF8A00><bold>Evolution</bold></gradient>",
                "<gray>Same element, same binding.", "<gray>You keep every Tier I ability."));
        inv.setItem(12, named(Material.LIME_CONCRETE, "\u00a7aConfirm", "<gray>Evolve now.", "<red>Uses up one Evolve Soul."));
        inv.setItem(14, named(Material.RED_CONCRETE, "\u00a7cCancel", "<gray>Nothing is consumed."));
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.0f, 1.2f);
    }

    private void confirmEvolve(Player p) {
        UUID itemId = pendingEvolve.remove(p.getUniqueId()); // can only be confirmed once
        p.closeInventory();
        if (itemId == null) {
            return;
        }
        ChainType bound = plugin.chains().getBound(p);
        if (bound == null) {
            plugin.send(p, "evolve-none");
            return;
        }
        if (plugin.chains().getTier(p) >= 2) {
            plugin.send(p, "evolve-already");
            return;
        }
        if (plugin.data().isRemoverUsed(itemId)) {
            plugin.send(p, "item-used");
            return;
        }
        int slot = findSlot(p, itemId, true);
        if (slot < 0) {
            plugin.send(p, "remover-missing");
            return;
        }
        consumeOne(p, slot);
        plugin.data().markRemoverUsed(itemId); // burned: copies of this item can never be used
        if (!plugin.chains().evolve(p)) {
            plugin.getLogger().warning("Evolution failed for " + p.getName() + " after the item was consumed!");
            return;
        }
        plugin.send(p, "evolved", "chain", bound.coloredName());
        playEvolution(p, bound);
    }

    /** The evolution cinematic: spiral, orbiting chains, energy explosion, sound and title. */
    private void playEvolution(Player p, ChainType type) {
        cancelAnimation(p.getUniqueId());
        final Color color = elementColor(type);
        final ItemStack orbitItem = plugin.chains().createDisplay(type, 2);
        final int total = Math.max(40, plugin.getConfig().getInt("evolution.duration-ticks", 70));
        final int climax = total - 20;
        final List<ItemDisplay> orbs = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            orbs.add(p.getWorld().spawn(p.getLocation().add(0, 1, 0), ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(orbitItem);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTeleportDuration(1);
                d.setViewRange(3.0f);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(1.1f), new Quaternionf()));
            }));
        }
        plugin.fx().sounds(p.getLocation(), "evolution.start-sounds");

        BukkitRunnable r = new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead()) {
                    end();
                    return;
                }
                t++;
                Location base = p.getLocation();
                double rise = Math.min(1.0, t / (double) climax);
                // Chains orbiting and spinning around the player.
                for (int i = 0; i < orbs.size(); i++) {
                    ItemDisplay d = orbs.get(i);
                    if (!d.isValid()) {
                        continue;
                    }
                    double a = t * 0.22 + i * (Math.PI * 2 / orbs.size());
                    double radius = 1.6 - 0.5 * rise;
                    Location pos = base.clone().add(Math.cos(a) * radius, 0.8 + 0.6 * Math.sin(t * 0.12 + i) + rise * 0.8, Math.sin(a) * radius);
                    d.teleport(pos);
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(1);
                    d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateY((float) (t * 0.35 + i)).rotateZ((float) (Math.sin(t * 0.2) * 0.3)),
                            new Vector3f(1.1f), new Quaternionf()));
                }
                // Rising double helix of magical particles.
                for (int k = 0; k < 2; k++) {
                    double a = t * 0.45 + k * Math.PI;
                    double h = (t % 24) * 0.1;
                    Location l = base.clone().add(Math.cos(a) * (1.1 - 0.4 * rise), h, Math.sin(a) * (1.1 - 0.4 * rise));
                    plugin.fx().particle(Particle.DUST, l, 2, 0.05, 0.05, 0.05, 0.0, new Particle.DustOptions(color, 1.5f));
                    plugin.fx().particle(Particle.END_ROD, l, 1, 0.0, 0.0, 0.0, 0.0);
                }
                plugin.fx().particle(Particle.ENCHANT, base.clone().add(0, 1, 0), 8, 0.8, 0.9, 0.8, 0.6);
                if (t % 5 == 0) {
                    plugin.fx().particle(Particle.TOTEM_OF_UNDYING, base.clone().add(0, 0.5, 0), 6, 0.6, 0.3, 0.6, 0.2);
                }
                if (t == climax) { // bright energy explosion
                    Location c = base.clone().add(0, 1, 0);
                    plugin.fx().particle(Particle.EXPLOSION, c, 4, 0.8, 0.6, 0.8, 0.0);
                    plugin.fx().particle(Particle.END_ROD, c, 160, 0.3, 0.3, 0.3, 0.55);
                    plugin.fx().particle(Particle.FIREWORK, c, 120, 0.4, 0.4, 0.4, 0.4);
                    plugin.fx().particle(Particle.DUST, c, 120, 1.0, 1.0, 1.0, 0.0, new Particle.DustOptions(color, 2.2f));
                    plugin.fx().particle(Particle.FLAME, c, 40, 0.3, 0.3, 0.3, 0.3);
                    for (int i = 0; i < 40; i++) {
                        double a = Math.PI * 2 * i / 40;
                        c.getWorld().spawnParticle(Particle.END_ROD, c.clone().add(Math.cos(a) * 0.5, 0, Math.sin(a) * 0.5), 0, Math.cos(a), 0.05, Math.sin(a), 0.9);
                    }
                    plugin.fx().sounds(c, "evolution.climax-sounds");
                    p.showTitle(Title.title(plugin.mm(plugin.getConfig().getString("messages.evolve-title", "<gold><bold>SOUL EVOLVED!")),
                            plugin.mm(plugin.getConfig().getString("messages.evolve-subtitle", "<yellow>TIER II UNLOCKED")),
                            Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(3200), Duration.ofMillis(900))));
                }
                if (t >= total) {
                    end();
                }
            }

            private void end() {
                animations.remove(p.getUniqueId());
                cancel();
            }

            /** Always cleans the orbiting chains up, however the animation ends (quit, reload, disable). */
            @Override
            public synchronized void cancel() {
                for (ItemDisplay d : orbs) {
                    if (d.isValid()) {
                        d.remove();
                    }
                }
                super.cancel();
            }
        };
        animations.put(p.getUniqueId(), r);
        r.runTaskTimer(plugin, 1L, 1L);
    }

    // ============================================================ BOOK OF CHAIN

    public void useBook(Player p, UUID bookId) {
        if (plugin.data().isRemoverUsed(bookId)) {
            plugin.send(p, "item-used");
            return;
        }
        if (plugin.chains().getBound(p) != null) {
            plugin.send(p, "book-bound"); // not consumed
            return;
        }
        List<ChainType> pool = new ArrayList<>();
        for (ChainType t : ChainType.values()) {
            if (plugin.chains().isEnabled(t)) {
                pool.add(t);
            }
        }
        if (pool.isEmpty()) {
            plugin.send(p, "book-none-enabled");
            return;
        }
        int slot = findSlot(p, bookId, false);
        if (slot < 0) {
            plugin.send(p, "remover-missing");
            return;
        }
        final int idx = ThreadLocalRandom.current().nextInt(pool.size()); // equal chance for every chain
        final ChainType chosen = pool.get(idx);
        if (!plugin.chains().bindDirect(p, chosen)) { // bind first: if it fails nothing is consumed
            plugin.send(p, "book-bound");
            return;
        }
        consumeOne(p, slot);
        plugin.data().markRemoverUsed(bookId);
        plugin.getLogger().info(p.getName() + " opened a Book of Chain and received the " + chosen.displayName());

        BookHolder holder = new BookHolder();
        Inventory inv = Bukkit.createInventory(holder, SIZE, plugin.mm("<gradient:#B06CFF:#5AD1FF><bold>Book of Chain</bold></gradient>"));
        holder.inventory = inv;
        fill(inv, Material.BLACK_STAINED_GLASS_PANE);
        ItemStack book = named(Material.BOOK, "<light_purple><bold>Book of Chain</bold>", "<gray>The pages turn...");
        ItemMeta bm = book.getItemMeta();
        bm.setItemModel(NamespacedKey.fromString("elementalchains:book_of_chain"));
        bm.setEnchantmentGlintOverride(true);
        book.setItemMeta(bm);
        inv.setItem(4, book);
        p.openInventory(inv);
        runBookAnimation(p, pool, idx, holder);
    }

    private int[] slotsFor(int n) {
        int[] s = new int[n];
        int start = 13 - n / 2;
        for (int i = 0; i < n; i++) {
            s[i] = start + i;
        }
        return s;
    }

    private ItemStack bookChainItem(ChainType t, boolean highlighted, int pool) {
        ItemStack it = plugin.chains().createDisplay(t, 1);
        ItemMeta m = it.getItemMeta();
        List<Component> lore = new ArrayList<>();
        lore.add(plugin.mm("<gray>Chance: <white>" + ChainInfo.fmt(100.0 / pool) + "%").decoration(TextDecoration.ITALIC, false));
        m.lore(lore);
        m.setEnchantmentGlintOverride(highlighted);
        if (highlighted) {
            m.displayName(plugin.mm("<white>\u25B6 </white>" + t.coloredName()).decoration(TextDecoration.ITALIC, false));
        }
        it.setItemMeta(m);
        return it;
    }

    private void runBookAnimation(Player p, List<ChainType> pool, int idx, BookHolder holder) {
        cancelAnimation(p.getUniqueId());
        final int n = pool.size();
        final int[] slots = slotsFor(n);
        final int last = 20 + idx;               // the roulette ends exactly on the chosen chain
        final int[] times = new int[last + 1];
        int acc = 0;
        for (int k = 0; k <= last; k++) {
            acc += k < 10 ? 2 : k < 16 ? 3 : k < 20 ? 4 : 6;
            times[k] = acc;
        }
        final ChainType chosen = pool.get(idx);

        BukkitRunnable r = new BukkitRunnable() {
            int t = 0;
            int step = 0;

            private boolean guiOpen() {
                return p.isOnline() && p.getOpenInventory().getTopInventory().getHolder() instanceof BookHolder;
            }

            @Override
            public void run() {
                if (!p.isOnline()) {
                    animations.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                t++;
                Location c = p.getLocation().add(0, 1.2, 0);
                if (t == 1) {
                    plugin.fx().sounds(p.getLocation(), "book.open-sounds");
                }
                if (t <= 10) { // book opens: the chains appear one by one
                    plugin.fx().particle(Particle.ENCHANT, c, 12, 0.8, 0.6, 0.8, 0.8);
                    if (t % 2 == 0 && guiOpen()) {
                        int i = t / 2 - 1;
                        if (i >= 0 && i < n) {
                            holder.inventory.setItem(slots[i], bookChainItem(pool.get(i), false, n));
                            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.0f + i * 0.1f);
                        }
                    }
                    return;
                }
                int st = t - 10;
                while (step <= last && st >= times[step]) {
                    int hi = step % n;
                    if (step < last) {
                        if (guiOpen()) {
                            for (int i = 0; i < n; i++) {
                                holder.inventory.setItem(slots[i], bookChainItem(pool.get(i), i == hi, n));
                            }
                        }
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 0.8f + 0.04f * Math.min(step, 20));
                    } else {
                        reveal();
                        animations.remove(p.getUniqueId());
                        cancel();
                        return;
                    }
                    step++;
                }
            }

            private void reveal() {
                if (guiOpen()) {
                    for (int i = 0; i < SIZE; i++) {
                        if (i != 4) {
                            holder.inventory.setItem(i, named(Material.PURPLE_STAINED_GLASS_PANE, " "));
                        }
                    }
                    ItemStack won = plugin.chains().createDisplay(chosen, 1);
                    ItemMeta wm = won.getItemMeta();
                    List<Component> lore = new ArrayList<>();
                    lore.add(plugin.mm("<green><bold>YOU RECEIVED THIS CHAIN").decoration(TextDecoration.ITALIC, false));
                    lore.add(Component.empty());
                    for (String s : ChainInfo.describe(plugin, chosen)) {
                        lore.add(plugin.mm(s).decoration(TextDecoration.ITALIC, false));
                    }
                    wm.lore(lore);
                    wm.setEnchantmentGlintOverride(true);
                    won.setItemMeta(wm);
                    holder.inventory.setItem(13, won);
                }
                Location c = p.getLocation().add(0, 1.2, 0);
                plugin.fx().particle(Particle.TOTEM_OF_UNDYING, c, 80, 0.6, 0.8, 0.6, 0.5);
                plugin.fx().particle(Particle.END_ROD, c, 60, 0.4, 0.4, 0.4, 0.4);
                plugin.fx().particle(Particle.DUST, c, 60, 0.8, 0.8, 0.8, 0.0, new Particle.DustOptions(elementColor(chosen), 1.8f));
                plugin.fx().sounds(p.getLocation(), "book.reveal-sounds");
                p.showTitle(Title.title(plugin.mm(plugin.getConfig().getString("messages.book-title", "{chain}").replace("{chain}", chosen.coloredName())),
                        plugin.mm(plugin.getConfig().getString("messages.book-subtitle", "")),
                        Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(3000), Duration.ofMillis(800))));
                plugin.send(p, "book-received", "chain", chosen.coloredName());
            }
        };
        animations.put(p.getUniqueId(), r);
        r.runTaskTimer(plugin, 1L, 1L);
    }

    // ================================================================== EVENTS

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (!(h instanceof EvolveHolder) && !(h instanceof BookHolder)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) {
            return;
        }
        if (h instanceof EvolveHolder) {
            if (e.getSlot() == 12) {
                confirmEvolve(p);
            } else if (e.getSlot() == 14) {
                pendingEvolve.remove(p.getUniqueId());
                p.closeInventory();
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 0.8f);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (h instanceof EvolveHolder || h instanceof BookHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof EvolveHolder) {
            pendingEvolve.remove(e.getPlayer().getUniqueId()); // closing = cancel
        }
    }

    private void cancelAnimation(UUID id) {
        BukkitRunnable r = animations.remove(id);
        if (r != null) {
            r.cancel();
        }
    }

    public void forget(UUID id) {
        pendingEvolve.remove(id);
        cancelAnimation(id);
    }

    public void clearAll() {
        for (UUID id : new ArrayList<>(animations.keySet())) {
            cancelAnimation(id);
        }
        pendingEvolve.clear();
    }
}
