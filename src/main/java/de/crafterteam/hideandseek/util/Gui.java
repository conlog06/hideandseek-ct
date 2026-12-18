package de.crafterteam.hideandseek.util;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Einfaches Klick-Menü. Klicks werden im GameListener abgefangen und an die Aktion weitergereicht. */
public final class Gui implements InventoryHolder {

    private final Inventory inv;
    private final Map<Integer, Consumer<Player>> actions = new HashMap<>();

    public Gui(int rows, String title) {
        this.inv = Bukkit.createInventory(this, rows * 9, Msg.mm(title));
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inv;
    }

    public Gui set(int slot, ItemStack item, Consumer<Player> action) {
        inv.setItem(slot, item);
        if (action != null) actions.put(slot, action);
        else actions.remove(slot);
        return this;
    }

    public Gui fill() {
        ItemStack pane = Items.make(Material.GRAY_STAINED_GLASS_PANE, null, " ");
        for (int i = 0; i < inv.getSize(); i++) if (inv.getItem(i) == null) inv.setItem(i, pane);
        return this;
    }

    public void open(Player p) {
        p.openInventory(inv);
    }

    public void click(Player p, int slot) {
        Consumer<Player> a = actions.get(slot);
        if (a != null) a.accept(p);
    }
}
