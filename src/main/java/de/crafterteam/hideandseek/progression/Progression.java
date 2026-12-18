package de.crafterteam.hideandseek.progression;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.stats.StatsRepository.Stat;
import de.crafterteam.hideandseek.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Level (aus XP), Erfolge und Tagesquests. Wird bei jeder Statistik-Änderung aufgerufen. */
public final class Progression {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final HideAndSeek plugin;

    public Progression(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    // ── Level ────────────────────────────────────────────────────

    /** XP von Level n auf n+1 */
    public static long need(int level) {
        return 100 + 50L * (level - 1);
    }

    public static int level(long xp) {
        int lvl = 1;
        while (xp >= need(lvl) && lvl < 500) {
            xp -= need(lvl);
            lvl++;
        }
        return lvl;
    }

    /** XP im aktuellen Level */
    public static long into(long xp) {
        int lvl = 1;
        while (xp >= need(lvl) && lvl < 500) {
            xp -= need(lvl);
            lvl++;
        }
        return xp;
    }

    public int level(UUID id) {
        PlayerData d = plugin.data().get(id);
        return d == null ? 1 : level(d.stat(Stat.XP));
    }

    // ── Hooks ────────────────────────────────────────────────────

    public void onLoaded(PlayerData d) {
        rollQuests(d);
        // Erfolge nachtragen (z. B. Statistiken aus der Zeit vor 1.3)
        for (Achievement a : Achievement.values())
            if (a.stat != null && !d.achievements.contains(a.id()) && d.stat(a.stat) >= a.target) unlock(d, a);
    }

    /** Statistik-Differenzen (aus StatsRepository.add). */
    public void onStats(UUID id, Map<Stat, Long> delta) {
        PlayerData d = plugin.data().get(id);
        if (d == null) return;
        int before = level(d.stat(Stat.XP));
        for (Map.Entry<Stat, Long> e : delta.entrySet()) {
            if (e.getKey() == Stat.LONGEST_HIDE) d.stats.merge(e.getKey(), e.getValue(), Math::max);
            else d.stats.merge(e.getKey(), e.getValue(), Long::sum);
        }
        int after = level(d.stat(Stat.XP));
        if (after > before) levelUp(d, after);
        quests(d, delta);
        for (Achievement a : Achievement.values())
            if (a.stat != null && delta.containsKey(a.stat) && !d.achievements.contains(a.id()) && d.stat(a.stat) >= a.target) unlock(d, a);
    }

    private void levelUp(PlayerData d, int level) {
        plugin.lobby().setLevel(d.id, d.name, level);
        Player p = Bukkit.getPlayer(d.id);
        if (p == null) return;
        p.showTitle(Title.title(Msg.mm("<pri><b>Level " + level), Msg.mm("<mut>HideAndSeek-Level aufgestiegen!"),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1800), Duration.ofMillis(400))));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
    }

    // ── Erfolge ──────────────────────────────────────────────────

    public void award(UUID id, Achievement a) {
        PlayerData d = plugin.data().get(id);
        if (d != null && !d.achievements.contains(a.id())) unlock(d, a);
    }

    private void unlock(PlayerData d, Achievement a) {
        d.achievements.add(a.id());
        d.markDirty();
        int coins = plugin.getConfig().getInt("rewards.achievement.coins", 100), xp = plugin.getConfig().getInt("rewards.achievement.xp", 50);
        Player p = Bukkit.getPlayer(d.id);
        if (p != null) {
            Msg.send(p, "<acc><b>Erfolg freigeschaltet:</b> <txt>" + a.title + " <dim>– " + a.description);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.3f);
        }
        Bukkit.getScheduler().runTask(plugin, () -> plugin.rewards().giveRaw(d.id, d.name, coins, xp, "Erfolg"));
    }

    // ── Tagesquests ──────────────────────────────────────────────

    public static String today() {
        return LocalDate.now(ZONE).toString();
    }

    /** Jeden Tag 3 Quests – fest pro Spieler und Tag (gleiche Auswahl auf allen Servern). */
    public void rollQuests(PlayerData d) {
        String day = today();
        if (day.equals(d.questDay) && !d.quests.isEmpty()) return;
        List<Quest> pool = new ArrayList<>(List.of(Quest.values()));
        Collections.shuffle(pool, new Random(d.id.getMostSignificantBits() ^ day.hashCode()));
        // nicht zweimal dieselbe Statistik
        List<Quest> pick = new ArrayList<>();
        for (Quest q : pool) {
            if (pick.size() >= 3) break;
            if (pick.stream().noneMatch(x -> x.stat == q.stat)) pick.add(q);
        }
        d.questDay = day;
        d.quests.clear();
        d.questsDone.clear();
        for (Quest q : pick) d.quests.put(q.name(), 0);
        d.markDirty();
    }

    private void quests(PlayerData d, Map<Stat, Long> delta) {
        rollQuests(d);
        for (Map.Entry<String, Integer> e : d.quests.entrySet()) {
            Quest q;
            try {
                q = Quest.valueOf(e.getKey());
            } catch (IllegalArgumentException ex) {
                continue;
            }
            Long add = delta.get(q.stat);
            if (add == null || add <= 0 || d.questsDone.contains(q.name())) continue;
            int prog = (int) Math.min(q.target, e.getValue() + add);
            e.setValue(prog);
            d.markDirty();
            if (prog >= q.target) {
                d.questsDone.add(q.name());
                int coins = plugin.getConfig().getInt("rewards.quest.coins", 75), xp = plugin.getConfig().getInt("rewards.quest.xp", 40);
                Player p = Bukkit.getPlayer(d.id);
                if (p != null) {
                    Msg.send(p, "<ok><b>Tagesquest geschafft:</b> <txt>" + q.title);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
                }
                Bukkit.getScheduler().runTask(plugin, () -> plugin.rewards().giveRaw(d.id, d.name, coins, xp, "Tagesquest"));
            }
        }
    }
}
