package de.crafterteam.hideandseek.game;

import de.crafterteam.hideandseek.util.Msg;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Seitenleiste pro Spieler + Team für ausgeblendete Nametags während der Runde. */
public final class Board {

    private static final Map<UUID, Scoreboard> boards = new HashMap<>();
    private static final int MAX = 15;

    private Board() {
    }

    private static Scoreboard of(Player p) {
        Scoreboard sb = boards.get(p.getUniqueId());
        if (sb == null) {
            sb = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = sb.registerNewObjective("hs", Criteria.DUMMY, Msg.mm(Msg.LOGO));
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            o.numberFormat(NumberFormat.blank());
            Team t = sb.registerNewTeam("hs_all");
            t.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            boards.put(p.getUniqueId(), sb);
        }
        if (p.getScoreboard() != sb) p.setScoreboard(sb);
        return sb;
    }

    public static void show(Player p, List<String> lines, Collection<String> teamEntries, boolean hideNametags) {
        Scoreboard sb = of(p);
        Objective o = sb.getObjective("hs");
        if (o == null) return;
        int n = Math.min(MAX, lines.size());
        for (int i = 0; i < MAX; i++) {
            String key = "§" + Integer.toHexString(i % 16) + "§r" + (i >= 16 ? i : "");
            if (i < n) {
                Score s = o.getScore(key);
                s.setScore(n - i);
                s.customName(Msg.mm(lines.get(i)));
            } else if (sb.getEntries().contains(key)) sb.resetScores(key);
        }
        Team t = sb.getTeam("hs_all");
        if (t != null) {
            t.setOption(Team.Option.NAME_TAG_VISIBILITY, hideNametags ? Team.OptionStatus.NEVER : Team.OptionStatus.ALWAYS);
            for (String e : teamEntries) if (!t.hasEntry(e)) t.addEntry(e);
            for (String e : t.getEntries()) if (!teamEntries.contains(e)) t.removeEntry(e);
        }
    }

    public static void remove(Player p) {
        boards.remove(p.getUniqueId());
        p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }
}
