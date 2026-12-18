package de.crafterteam.hideandseek.game;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.ability.Ability;
import de.crafterteam.hideandseek.cosmetic.Cosmetic;
import de.crafterteam.hideandseek.util.Items;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;

import java.util.ArrayList;
import java.util.List;

/**
 * Hotbar-Items je Phase/Rolle. Tags: vote, mapvote, role, blockpick, quick, profile, shop, leave, blocks, again, lobby, ab:&lt;fähigkeit&gt;.
 * Item-Modelle aus dem HideAndSeek-Pack nur für Spieler, die es geladen haben.
 */
public final class Kits {

    private static HideAndSeek plugin;

    private Kits() {
    }

    public static void init(HideAndSeek p) {
        plugin = p;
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

    private static ItemStack item(Material m, String tag, String model, String name, String... lore) {
        ItemStack it = Items.make(m, tag, name, lore);
        if (model != null) Items.model(it, model);
        return it;
    }

    private static void done(Player p) {
        if (plugin != null) plugin.pack().apply(p);
    }

    /** Wartebereich. mapVote = es gibt mehrere Maps zur Auswahl, blockPick = Map steht fest (Block-Pass). */
    public static void waiting(Player p, boolean modeVote, boolean mapVote, boolean blockPick) {
        reset(p, GameMode.ADVENTURE);
        var inv = p.getInventory();
        if (mapVote) inv.setItem(0, item(Material.FILLED_MAP, "mapvote", "mapvote", "<pri><b>Map-Abstimmung", "<mut>3 Maps zur Wahl", "", "<acc>Rechtsklick"));
        if (modeVote) inv.setItem(1, item(Material.COMPASS, "vote", "mode", "<pri><b>Modus wählen", "<mut>Infektion oder Klassisch", "", "<acc>Rechtsklick"));
        if (p.hasPermission("hideandseek.pass.role"))
            inv.setItem(2, item(Material.PLAYER_HEAD, "role", "role", "<acc><b>Rollen-Pass", "<mut>Seeker oder Hider bevorzugen", "", "<acc>Rechtsklick"));
        if (blockPick && p.hasPermission("hideandseek.pass.block"))
            inv.setItem(3, item(Material.GRASS_BLOCK, "blockpick", "blockpick", "<acc><b>Block-Pass", "<mut>Wunschblock vorab wählen", "", "<acc>Rechtsklick"));
        inv.setItem(4, item(Material.BOOK, "profile", "profile", "<acc><b>Profil", "<mut>Level, Statistiken, Erfolge, Tagesquests", "", "<acc>Rechtsklick"));
        inv.setItem(5, item(Material.EMERALD, "shop", "shop", "<ok><b>Kosmetik-Shop", "<mut>Waffenskins, Taunt-Sounds, Effekte", "", "<acc>Rechtsklick"));
        if (p.hasPermission("hideandseek.vipstart"))
            inv.setItem(6, item(Material.CLOCK, "quick", "quick", "<acc><b>Schnellstart", "<mut>Countdown auf 10 Sekunden", "", "<acc>Rechtsklick"));
        inv.setItem(8, Items.make(Material.RED_BED, "leave", "<bad><b>Verlassen", "<mut>Zurück in die Lobby"));
        inv.setHeldItemSlot(4);
        done(p);
    }

    private static ItemStack ability(Ability a, String name) {
        List<String> lore = new ArrayList<>();
        for (String l : a.lore) lore.add("<mut>" + l);
        lore.add(a.cooldown > 0 ? "<dim>Abklingzeit: " + a.cooldown + " s" : "<dim>Einmal pro Runde");
        lore.add("");
        lore.add("<acc>Rechtsklick");
        return item(a.icon, a.tag(), a.model, name == null ? a.title : name, lore.toArray(String[]::new));
    }

    public static void hider(Player p, boolean hiding) {
        reset(p, GameMode.ADVENTURE);
        var inv = p.getInventory();
        inv.setItem(Ability.TAUNT.slot, ability(Ability.TAUNT, null));
        inv.setItem(Ability.DECOY.slot, ability(Ability.DECOY, null));
        inv.setItem(Ability.SPRINT.slot, ability(Ability.SPRINT, null));
        if (hiding) inv.setItem(4, item(Material.CHEST, "blocks", "blocks", "<hid><b>Block wählen", "<mut>Frei wählbar bis zur Suchphase", "", "<acc>Rechtsklick"));
        else inv.setItem(Ability.BLOCKSWAP.slot, ability(Ability.BLOCKSWAP, null));
        inv.setItem(8, Items.make(Material.RED_BED, "leave", "<bad><b>Verlassen"));
        inv.setHeldItemSlot(hiding ? 4 : 0);
        done(p);
    }

    public static void seeker(Player p, boolean armed) {
        reset(p, GameMode.ADVENTURE);
        var inv = p.getInventory();
        if (armed) {
            Cosmetic skin = plugin == null ? Cosmetic.WEAPON_DEFAULT : plugin.cosmetics().selected(p.getUniqueId(), Cosmetic.Category.WEAPON);
            ItemStack sword = item(skin.icon, "sword", skin.model, "<see><b>" + skin.title,
                    "<mut>Schlag auf einen Hider-Block = Treffer", "<mut>Bewegter Block: 1 Treffer · Solider Block: 2 Treffer",
                    "<bad>Schlag auf echte Blöcke kostet 1 Herz");
            ItemMeta meta = sword.getItemMeta();
            if (meta != null) {
                meta.setUnbreakable(true);
                sword.setItemMeta(meta);
            }
            inv.setItem(0, sword);
            inv.setItem(Ability.SONAR.slot, ability(Ability.SONAR, null));
            inv.setItem(Ability.SCANNER.slot, ability(Ability.SCANNER, null));
            inv.setItem(Ability.FLARE.slot, ability(Ability.FLARE, null));
        }
        inv.setItem(8, Items.make(Material.RED_BED, "leave", "<bad><b>Verlassen"));
        inv.setHeldItemSlot(0);
        done(p);
    }

    public static void spectator(Player p) {
        reset(p, GameMode.SPECTATOR);
    }

    public static void afterGame(Player p) {
        reset(p, GameMode.ADVENTURE);
        var inv = p.getInventory();
        inv.setItem(0, item(Material.EMERALD, "again", "again", "<ok><b>Nochmal", "<mut>Direkt in die nächste Runde"));
        inv.setItem(3, item(Material.BOOK, "profile", "profile", "<acc><b>Profil"));
        inv.setItem(5, item(Material.EMERALD, "shop", "shop", "<ok><b>Kosmetik-Shop"));
        inv.setItem(8, Items.make(Material.RED_BED, "lobby", "<bad><b>Zur Lobby"));
        inv.setHeldItemSlot(0);
        done(p);
    }
}
