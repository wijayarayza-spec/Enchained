package com.elementalchains;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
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
import org.bukkit.Bukkit;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /soul menu (3 rows, bound chain in the middle slot) and the Chain Remove confirmation menu. */
public final class SoulGui implements Listener {
    private static final int SIZE = 27;
    private static final int CENTER = 13;
    private static final int CONFIRM_SLOT = 11;
    private static final int CANCEL_SLOT = 15;

    private static final class SoulHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class ConfirmHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final ElementalChainsPlugin plugin;
    /** player -> id of the Chain Remove item they are confirming with. */
    private final Map<UUID, UUID> pending = new HashMap<>();

    public SoulGui(ElementalChainsPlugin plugin) {
        this.plugin = plugin;
    }

    private ItemStack named(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(plugin.mm(name).decoration(TextDecoration.ITALIC, false));
        if (lore.length > 0) {
            meta.lore(java.util.Arrays.stream(lore)
                    .map(l -> plugin.mm(l).decoration(TextDecoration.ITALIC, false)).toList());
        }
        it.setItemMeta(meta);
        return it;
    }

    // ---------------------------------------------------------------- /soul

    public void openSoul(Player p) {
        SoulHolder holder = new SoulHolder();
        Inventory inv = Bukkit.createInventory(holder, SIZE,
                plugin.mm("<gradient:#B06CFF:#5AD1FF><bold>Soul Binding</bold></gradient>"));
        holder.inventory = inv;

        ItemStack pane = named(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < SIZE; i++) {
            inv.setItem(i, pane);
        }
        ItemStack violet = named(Material.PURPLE_STAINED_GLASS_PANE, "<light_purple>Whispering Soul");
        for (int s : new int[]{3, 5}) {
            inv.setItem(s, violet);
        }
        for (int s : new int[]{12, 14}) {
            inv.setItem(s, named(Material.SOUL_LANTERN, "<aqua>Soul Flame"));
        }
        for (int s : new int[]{0, 8, 18, 26}) {
            inv.setItem(s, named(Material.CRYING_OBSIDIAN, "<dark_purple>Binding Stone"));
        }
        inv.setItem(4, named(Material.AMETHYST_SHARD, "<light_purple>Spirit Shard"));
        inv.setItem(22, named(Material.KNOWLEDGE_BOOK, "<gradient:#B06CFF:#5AD1FF>About Soul Binding</gradient>",
                "<gray>Your soul can be bound to <white>one</white> chain.",
                "<gray>The bound chain stays with you through",
                "<gray>death and logging out. It cannot be",
                "<gray>dropped, moved or traded.",
                "",
                "<red>Only a <white>Chain Remove</white><red> can free your soul."));

        ChainType bound = plugin.chains().getBound(p);
        if (bound != null) {
            int tier = plugin.chains().getTier(p);
            PlayerData d = plugin.data().peek(p.getUniqueId());
            inv.setItem(CENTER, plugin.chains().createIcon(p, bound));

            String since = (d == null || d.boundAt <= 0) ? "unknown"
                    : java.time.LocalDate.ofInstant(java.time.Instant.ofEpochMilli(d.boundAt), java.time.ZoneId.systemDefault()).toString();
            inv.setItem(10, named(Material.PAPER, "<light_purple>Binding",
                    "<gray>Bound chain: " + bound.coloredName(),
                    "<gray>Tier: " + (tier >= 2 ? "<gradient:#FFD24A:#FF8A00><bold>II</bold></gradient>" : "<gold>I</gold>"),
                    "<gray>Bound since: <white>" + since,
                    "<gray>Status: <light_purple>Soulbound",
                    "",
                    "<red>Only a Chain Remove can free you."));

            ItemStack evo = named(tier >= 2 ? Material.NETHER_STAR : Material.GLOWSTONE_DUST,
                    tier >= 2 ? "<gradient:#FFD24A:#FF8A00><bold>TIER II</bold></gradient> <gray>- Evolved" : "<gold>Evolution: <gray>Tier I",
                    tier >= 2 ? new String[]{"<green>Your soul has evolved!", "<gray>All Tier I and Tier II abilities unlocked."}
                            : new String[]{"<gray>Not evolved yet.", "<gray>Use an <gold>Evolve Soul</gold><gray> to unlock Tier II."});
            if (tier >= 2) {
                ItemMeta em = evo.getItemMeta();
                em.setEnchantmentGlintOverride(true);
                evo.setItemMeta(em);
            }
            inv.setItem(16, evo);

            inv.setItem(21, listItem("<gold>Tier I Abilities", ChainInfo.describe(plugin, bound), false));
            List<String> t2 = ChainInfo.describeTier2(plugin, bound);
            inv.setItem(23, listItem(tier >= 2 ? "<gradient:#FFD24A:#FF8A00><bold>Tier II Abilities</bold></gradient>"
                    : "<dark_gray>Tier II Abilities <red>(locked)", t2, tier >= 2));
        } else {
            inv.setItem(CENTER, named(Material.BARRIER, "<gray>No Bound Chain",
                    "<gray>Your soul is not bound to any chain.",
                    "",
                    "<yellow>Use <white>/chains</white><yellow> to bind one",
                    "<yellow>or open a <light_purple>Book of Chain</light_purple><yellow>."));
            plugin.send(p, "soul-none");
        }
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_AMBIENT, 0.6f, 1.6f);
    }

    private ItemStack listItem(String title, List<String> lines, boolean glow) {
        ItemStack it = named(Material.WRITABLE_BOOK, title);
        ItemMeta meta = it.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = new java.util.ArrayList<>();
        for (String l : lines) {
            lore.add(plugin.mm(l).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        it.setItemMeta(meta);
        return it;
    }

    // --------------------------------------------------------- Chain Remove

    /** Right-clicking a Chain Remove item: validates, then opens the confirmation menu. */
    public void startRemove(Player p, UUID removerId) {
        if (plugin.data().isRemoverUsed(removerId)) {
            plugin.send(p, "remover-invalid");
            return;
        }
        ChainType bound = plugin.chains().getBound(p);
        if (bound == null) {
            plugin.send(p, "remover-none"); // nothing is consumed
            return;
        }
        pending.put(p.getUniqueId(), removerId);

        ConfirmHolder holder = new ConfirmHolder();
        Inventory inv = Bukkit.createInventory(holder, SIZE, plugin.mm("<red><bold>Remove your chain?</bold>"));
        holder.inventory = inv;
        ItemStack pane = named(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < SIZE; i++) {
            inv.setItem(i, pane);
        }
        inv.setItem(CENTER, plugin.chains().createIcon(p, bound));
        inv.setItem(CONFIRM_SLOT, named(Material.LIME_CONCRETE, "\u00a7aConfirm",
                "<gray>Permanently remove your bound",
                "<gray>chain: " + bound.coloredName(),
                "",
                "<red>This uses up one Chain Remove."));
        inv.setItem(CANCEL_SLOT, named(Material.RED_CONCRETE, "\u00a7cCancel",
                "<gray>Keep your chain. Nothing is consumed."));
        inv.setItem(22, named(Material.KNOWLEDGE_BOOK, "<red>Are you sure?",
                "<gray>Your soul will be freed from the chain."));
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.0f, 0.8f);
    }

    private void confirm(Player p) {
        UUID removerId = pending.remove(p.getUniqueId()); // consumed first: cannot be confirmed twice
        p.closeInventory();
        if (removerId == null) {
            return;
        }
        ChainType bound = plugin.chains().getBound(p);
        if (bound == null) {
            plugin.send(p, "remover-none");
            return;
        }
        if (plugin.data().isRemoverUsed(removerId)) {
            plugin.send(p, "remover-invalid");
            return;
        }
        // Find the exact item (by its plugin id) - the item the player used must still exist.
        ItemStack[] contents = p.getInventory().getContents();
        int slot = -1;
        for (int i = 0; i < contents.length; i++) {
            if (removerId.equals(plugin.chains().getRemoverId(contents[i]))) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            plugin.send(p, "remover-missing");
            return;
        }
        ItemStack stack = contents[slot];
        if (stack.getAmount() > 1) {
            stack.setAmount(stack.getAmount() - 1); // exactly one item is consumed
            p.getInventory().setItem(slot, stack);
        } else {
            p.getInventory().setItem(slot, null);
        }
        plugin.data().markRemoverUsed(removerId); // the id can never be used again (anti-dupe)
        boolean revoke = plugin.getConfig().getBoolean("soul.remove-also-revokes-ownership", true);
        plugin.chains().unbind(p, revoke);
        plugin.send(p, "remove-confirmed", "chain", bound.coloredName());
        plugin.getLogger().info(p.getName() + " removed their bound " + bound.displayName() + " with a Chain Remove.");
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 1.0f, 0.6f);
        plugin.fx().particle(Particle.SOUL, p.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.05);
    }

    // ---------------------------------------------------------------- events

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (!(h instanceof SoulHolder) && !(h instanceof ConfirmHolder)) {
            return;
        }
        e.setCancelled(true); // nothing can be taken out of, or put into, these menus
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        if (h instanceof ConfirmHolder && e.getClickedInventory() == e.getInventory()) {
            if (e.getSlot() == CONFIRM_SLOT) {
                confirm(p);
            } else if (e.getSlot() == CANCEL_SLOT) {
                pending.remove(p.getUniqueId());
                p.closeInventory();
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 0.8f);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (h instanceof SoulHolder || h instanceof ConfirmHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof ConfirmHolder) {
            pending.remove(e.getPlayer().getUniqueId()); // closing = cancel
        }
    }

    public void forget(UUID id) {
        pending.remove(id);
    }
}
