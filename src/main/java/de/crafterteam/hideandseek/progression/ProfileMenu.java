package de.crafterteam.hideandseek.progression;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.stats.StatsRepository.Stat;
import de.crafterteam.hideandseek.util.Gui;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Profil: Level, Statistiken, Tagesquests und Erfolge. */
public final class ProfileMenu {

    private ProfileMenu() {
    }

    public static void open(HideAndSeek plugin, Player p) {
        PlayerData d = plugin.data().get(p);
        if (d == null) {
            Msg.send(p, "<bad>Deine Daten werden noch geladen.");
            return;
        }
        plugin.progression().rollQuests(d);
        Gui gui = new Gui(6, "<dark_gray>Profil · " + p.getName());
        long xp = d.stat(Stat.XP);
        int level = Progression.level(xp);
        long into = Progression.into(xp), need = Progression.need(level);
        gui.set(4, Items.make(Material.EXPERIENCE_BOTTLE, null, "<pri><b>Level " + level,
                Msg.progress(into / (double) need, 20, "pri") + " <dim>" + into + "/" + need + " XP", "<mut>Gesamt: <txt>" + xp + " XP"), null);
        // Statistiken
        gui.set(19, Items.make(Material.GOLD_INGOT, null, "<acc><b>Siege", "<txt>" + d.stat(Stat.WINS) + " <dim>gesamt",
                "<hid>Hider: <txt>" + d.stat(Stat.HIDER_WINS), "<see>Seeker: <txt>" + d.stat(Stat.SEEKER_WINS), "<mut>Runden: <txt>" + d.stat(Stat.GAMES)), null);
        gui.set(20, Items.make(Material.IRON_SWORD, null, "<see><b>Funde", "<txt>" + d.stat(Stat.FINDS) + " <dim>Hider gefunden",
                "<mut>Selbst gefunden worden: <txt>" + d.stat(Stat.FOUND)), null);
        gui.set(21, Items.make(Material.BARREL, null, "<hid><b>Verstecken", "<mut>Überlebenszeit: <txt>" + Msg.time((int) d.stat(Stat.SURVIVED)),
                "<mut>Längstes Versteck: <txt>" + d.stat(Stat.LONGEST_HIDE) + " s", "<mut>Taunts: <txt>" + d.stat(Stat.TAUNTS)), null);
        // Tagesquests
        int slot = 23;
        for (var e : d.quests.entrySet()) {
            Quest q;
            try {
                q = Quest.valueOf(e.getKey());
            } catch (IllegalArgumentException ex) {
                continue;
            }
            boolean done = d.questsDone.contains(q.name());
            gui.set(slot++, Items.glow(Items.make(q.icon, null, (done ? "<ok>✔ " : "<txt>") + q.title,
                    Msg.progress(e.getValue() / (double) q.target, 15, done ? "ok" : "acc") + " <dim>" + e.getValue() + "/" + q.target,
                    "<mut>Belohnung: <acc>" + plugin.getConfig().getInt("rewards.quest.coins", 75) + " Coins <dim>· <info>"
                            + plugin.getConfig().getInt("rewards.quest.xp", 40) + " XP", "<dim>Neue Quests jeden Tag um Mitternacht"), done), null);
        }
        // Erfolge
        int[] slots = {37, 38, 39, 40, 41, 42, 43, 46, 47, 48, 49, 50, 51, 52};
        int i = 0;
        for (Achievement a : Achievement.values()) {
            if (i >= slots.length) break;
            boolean has = d.achievements.contains(a.id());
            List<String> lore = new ArrayList<>();
            lore.add("<mut>" + a.description);
            if (a.stat != null && !has) lore.add("<dim>" + Math.min(d.stat(a.stat), a.target) + "/" + a.target);
            lore.add(has ? "<ok>Freigeschaltet" : "<dim>Noch gesperrt");
            gui.set(slots[i++], Items.glow(Items.make(has ? a.icon : Material.GRAY_DYE, null, (has ? "<acc>" : "<dim>") + a.title,
                    lore.toArray(String[]::new)), has), null);
        }
        gui.fill().open(p);
    }
}
