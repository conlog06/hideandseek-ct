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

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Seitenleiste pro Spieler + Team für ausgeblendete Nametags während der Runde. */
public final class Board {

    private static final Map<UUID, Scoreboard> boards = new HashMap<>();
    /** Zuletzt gesendete Zeilen – nur geänderte Zeilen werden neu gesetzt (spart Pakete & MiniMessage-Parsing) */
    private static final Map<UUID, String[]> last = new HashMap<>();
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
            boards.put(p.getUniqueId(), sb);
            last.remove(p.getUniqueId());
        }
        if (p.getScoreboard() != sb) p.setScoreboard(sb);
        return sb;
    }

    public static void show(Player p, List<String> lines, Collection<String> teamEntries, boolean hideNametags) {
        Scoreboard sb = of(p);
        Objective o = sb.getObjective("hs");
        if (o == null) return;
        int n = Math.min(MAX, lines.size());
        String[] prev = last.get(p.getUniqueId());
        boolean sameCount = prev != null && prev.length == n;
        String[] now = new String[n];
        for (int i = 0; i < MAX; i++) {
            String key = KEYS[i];
            if (i < n) {
                now[i] = lines.get(i);
                if (sameCount && now[i].equals(prev[i])) continue;
                Score s = o.getScore(key);
                s.setScore(n - i);
                s.customName(Msg.mm(now[i]));
            } else if (prev == null || i < prev.length) sb.resetScores(key);
        }
        last.put(p.getUniqueId(), now);
    }

    private static final String[] KEYS = new String[MAX];

    static {
        for (int i = 0; i < MAX; i++) KEYS[i] = "§" + Integer.toHexString(i) + "§r";
    }

    public static void remove(Player p) {
        last.remove(p.getUniqueId());
        Scoreboard sb = boards.remove(p.getUniqueId());
        // Nur zurücksetzen, wenn der Spieler noch unsere Seitenleiste hat (fremde Scoreboards nicht überschreiben)
        if (sb != null && p.getScoreboard() == sb) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }
}
