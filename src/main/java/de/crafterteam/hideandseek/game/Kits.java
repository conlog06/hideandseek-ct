package de.crafterteam.hideandseek.game;

import de.crafterteam.hideandseek.util.Items;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;

/** Hotbar-Items je Phase/Rolle. Tags: vote, stats, leave, taunt, blocks, sword, again, lobby. */
public final class Kits {

    private Kits() {
    }

    public static void reset(Player p, GameMode mode) {
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setLevel(0);
        p.setExp(0);
        p.setWalkSpeed(0.2f);
        p.setGameMode(mode);
        p.setAllowFlight(false);
        p.setFlying(false);
        p.setGlowing(false);
    }

    public static void waiting(Player p, boolean vote) {
        reset(p, GameMode.ADVENTURE);
        if (vote) p.getInventory().setItem(0, Items.make(Material.COMPASS, "vote", "<pri><b>Modus wählen",
                "<mut>Infektion oder Klassisch", "", "<acc>Rechtsklick"));
        p.getInventory().setItem(4, Items.make(Material.BOOK, "stats", "<acc><b>Statistiken", "<acc>Rechtsklick"));
        p.getInventory().setItem(8, Items.make(Material.RED_BED, "leave", "<bad><b>Verlassen", "<mut>Zurück in die Lobby"));
        p.getInventory().setHeldItemSlot(4);
    }

    public static void hider(Player p) {
        reset(p, GameMode.ADVENTURE);
        p.getInventory().setItem(0, Items.make(Material.FIREWORK_STAR, "taunt", "<acc><b>Taunt",
                "<mut>Macht ein Geräusch an deinem Block", "<mut>+5 Coins", "", "<acc>Rechtsklick"));
        p.getInventory().setItem(4, Items.make(Material.CHEST, "blocks", "<hid><b>Block wählen",
                "<mut>Nur in der Versteckphase", "", "<acc>Rechtsklick"));
        p.getInventory().setItem(8, Items.make(Material.RED_BED, "leave", "<bad><b>Verlassen"));
        p.getInventory().setHeldItemSlot(4);
    }

    public static void seeker(Player p, boolean armed) {
        reset(p, GameMode.ADVENTURE);
        if (armed) {
            ItemStack sword = Items.make(Material.IRON_SWORD, "sword", "<see><b>Seeker-Schwert",
                    "<mut>Schlag auf einen Hider-Block = Treffer", "<mut>Bewegter Block: 1 Treffer · Solider Block: 2 Treffer",
                    "<bad>Schlag auf echte Blöcke kostet 1 Herz");
            ItemMeta meta = sword.getItemMeta();
            if (meta != null) {
                meta.setUnbreakable(true);
                sword.setItemMeta(meta);
            }
            p.getInventory().setItem(0, sword);
        }
        p.getInventory().setItem(8, Items.make(Material.RED_BED, "leave", "<bad><b>Verlassen"));
        p.getInventory().setHeldItemSlot(0);
    }

    public static void spectator(Player p) {
        reset(p, GameMode.SPECTATOR);
    }

    public static void afterGame(Player p) {
        reset(p, GameMode.ADVENTURE);
        p.getInventory().setItem(0, Items.make(Material.EMERALD, "again", "<ok><b>Nochmal", "<mut>Direkt in die nächste Runde"));
        p.getInventory().setItem(4, Items.make(Material.BOOK, "stats", "<acc><b>Statistiken"));
        p.getInventory().setItem(8, Items.make(Material.RED_BED, "lobby", "<bad><b>Zur Lobby"));
        p.getInventory().setHeldItemSlot(0);
    }
}
