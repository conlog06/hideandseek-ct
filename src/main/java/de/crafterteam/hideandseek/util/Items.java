package de.crafterteam.hideandseek.util;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/** Item-Builder mit Tag (PersistentDataContainer), damit Hotbar-Items erkannt werden. */
public final class Items {

    private static NamespacedKey key, modelKey;

    private Items() {
    }

    public static void init(Plugin plugin) {
        key = new NamespacedKey(plugin, "item");
        modelKey = new NamespacedKey(plugin, "model");
    }

    public static ItemStack make(Material mat, String tag, String name, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        meta.displayName(Msg.item(name));
        if (lore.length > 0) {
            List<net.kyori.adventure.text.Component> l = new ArrayList<>();
            for (String s : lore) l.add(Msg.item(s));
            meta.lore(l);
        }
        meta.addItemFlags(ItemFlag.values());
        if (tag != null) meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, tag);
        it.setItemMeta(meta);
        return it;
    }

    public static ItemStack glow(ItemStack it, boolean glow) {
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setEnchantmentGlintOverride(glow ? Boolean.TRUE : null);
            it.setItemMeta(meta);
        }
        return it;
    }

    /** Modell aus dem HideAndSeek-Pack merken (wird nur gesetzt, wenn der Spieler das Pack geladen hat). */
    public static ItemStack model(ItemStack it, String model) {
        ItemMeta meta = it.getItemMeta();
        if (meta != null && model != null) {
            meta.getPersistentDataContainer().set(modelKey, PersistentDataType.STRING, model);
            it.setItemMeta(meta);
        }
        return it;
    }

    public static String model(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(modelKey, PersistentDataType.STRING);
    }

    public static String tag(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }
}
