package de.crafterteam.hideandseek.rank;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.arena.ArenaState;
import de.crafterteam.hideandseek.game.GamePlayer;
import de.crafterteam.hideandseek.game.Role;
import de.crafterteam.hideandseek.game.WinCheck;
import de.crafterteam.hideandseek.progression.Progression;
import de.crafterteam.hideandseek.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Tab-Liste & Nametags im Netzwerk-Look:
 * <ul>
 *   <li>Header/Footer je Situation (Lobby, Wartebereich, Runde) mit Platzhaltern</li>
 *   <li>Tab-Name: Rang-Prefix + Name in Rangfarbe + Clantag; in der Runde mit Rollen-Markierung</li>
 *   <li>Sortierung: in der Runde Seeker → Hider → Zuschauer, sonst nach Rang (wie in der Lobby)</li>
 *   <li>Nametags über dem Kopf mit Rang-Prefix; während der Runde ausgeblendet</li>
 * </ul>
 * Teams werden pro Scoreboard nur bei Änderungen gesetzt (eigene Seitenleiste pro Spieler oder Haupt-Scoreboard).
 */
public final class TabList implements Listener {

    private final HideAndSeek plugin;
    /** Scoreboard → (Spielername → Teamname) */
    private final Map<Scoreboard, Map<String, String>> assigned = new WeakHashMap<>();
    private final Map<UUID, String> lastHeader = new HashMap<>();
    private final Map<UUID, Integer> lastOrder = new HashMap<>();

    public TabList(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::updateAll, 40L, 20L);
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("tablist.enabled", true) && !de.crafterteam.hideandseek.bridge.TurnierHook.shared();
    }

    public void updateAll() {
        if (!enabled()) return;
        var online = new ArrayList<Player>(Bukkit.getOnlinePlayers());
        if (online.isEmpty()) return;
        // Team-Daten pro Ziel nur einmal berechnen (statt pro Betrachter × Ziel)
        boolean hideCfg = plugin.getConfig().getBoolean("tablist.hide-nametags-ingame", true);
        Map<Player, Spec> specs = new HashMap<>();
        for (Player p : online) {
            tabName(p);
            specs.put(p, spec(p));
        }
        String season = plugin.season().label();
        for (Player viewer : online) {
            teams(viewer, online, specs, hideCfg);
            header(viewer, online.size(), season);
        }
    }

    private record Spec(Rank rank, Component prefix, Component suffix, String base) {
        String team(boolean hide) {
            return base + (hide ? "h" : "s");
        }
    }

    private Spec spec(Player target) {
        Rank rank = plugin.ranks().rank(target);
        Component prefix = rank.prefixComponent(), suffix = plugin.ranks().suffix(target);
        int h = Objects.hash(rank.prefix(), rank.color(), suffix);
        String base = "hs" + String.format("%03d", Math.max(0, Math.min(999, rank.priority()))) + Integer.toHexString(h);
        return new Spec(rank, prefix, suffix, base);
    }

    /** Einzelnen Spieler sofort neu (Join, Clantag, Rollenwechsel). */
    public void update(Player p) {
        if (!enabled()) return;
        plugin.ranks().refresh(p);
        updateAll();
    }

    // ── Tab-Name & Sortierung ────────────────────────────────────

    private void tabName(Player p) {
        Rank rank = plugin.ranks().rank(p);
        Arena a = plugin.arenas().arena(p);
        GamePlayer gp = a == null ? null : a.gp(p.getUniqueId());
        boolean round = a != null && (a.state().running() || a.state() == ArenaState.ENDING);
        Component marker = Component.empty();
        int group = 0;
        if (round && gp != null) {
            switch (gp.role) {
                case SEEKER -> {
                    marker = Msg.mm("<see>● ");
                    group = 3000;
                }
                case HIDER -> {
                    marker = Msg.mm("<hid>● ");
                    group = 2000;
                }
                default -> {
                    marker = Msg.mm("<dim>👁 ");
                    group = 1000;
                }
            }
        }
        NamedTextColor nameColor = round && gp != null && gp.role == Role.SPECTATOR ? NamedTextColor.DARK_GRAY : rank.color();
        Component level = plugin.getConfig().getBoolean("tablist.show-level", true)
                ? Msg.mm(" <dim>[<info>" + plugin.progression().level(p.getUniqueId()) + "<dim>]") : Component.empty();
        Component name = marker.append(rank.prefixComponent()).append(Component.text(p.getName(), nameColor))
                .append(Msg.mm(plugin.cosmetics().title(p.getUniqueId()))).append(plugin.ranks().suffix(p)).append(level);
        if (!name.equals(p.playerListName())) p.playerListName(name);
        int order = group + (999 - Math.max(0, Math.min(999, rank.priority())));
        Integer before = lastOrder.put(p.getUniqueId(), order);
        if (before == null || before != order) p.setPlayerListOrder(order);
    }

    // ── Nametags (Teams) ─────────────────────────────────────────

    private void teams(Player viewer, java.util.List<Player> online, Map<Player, Spec> specs, boolean hideCfg) {
        Scoreboard sb = viewer.getScoreboard();
        Map<String, String> done = assigned.computeIfAbsent(sb, k -> new HashMap<>());
        Arena va = plugin.arenas().arena(viewer);
        boolean hide = hideCfg && va != null && (va.state().running() || va.state() == ArenaState.ENDING);
        for (Player target : online) {
            Spec spec = specs.get(target);
            String teamName = spec.team(hide);
            if (teamName.equals(done.get(target.getName())) && sb.getTeam(teamName) != null) continue;
            Team team = sb.getTeam(teamName);
            if (team == null) {
                team = sb.registerNewTeam(teamName);
                team.prefix(spec.prefix());
                team.suffix(spec.suffix());
                team.color(spec.rank().color());
                team.setOption(Team.Option.NAME_TAG_VISIBILITY, hide ? Team.OptionStatus.NEVER : Team.OptionStatus.ALWAYS);
                team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            }
            Team current = sb.getEntryTeam(target.getName());
            if (current != null && !current.equals(team)) {
                // fremde Teams (andere Plugins) auf dem Haupt-Scoreboard nicht anfassen
                if (!current.getName().startsWith("hs")) continue;
                current.removeEntry(target.getName());
                if (current.getEntries().isEmpty()) current.unregister();
            }
            team.addEntry(target.getName());
            done.put(target.getName(), teamName);
        }
    }

    // ── Header / Footer ──────────────────────────────────────────

    private void header(Player p, int online, String season) {
        Arena a = plugin.arenas().arena(p);
        String situation = a == null ? "lobby" : a.state().running() || a.state() == ArenaState.ENDING ? "ingame" : "waiting";
        String header = plugin.getConfig().getString("tablist.header", "\n<logo>\n<dim>CrafterTeam-Netzwerk\n");
        String footer = plugin.getConfig().getString("tablist.footer-" + situation, "");
        Map<String, String> ph = placeholders(p, a, online, season);
        header = apply(header, ph);
        footer = apply(footer, ph);
        String both = header + "\u0000" + footer;
        if (both.equals(lastHeader.get(p.getUniqueId()))) return;
        lastHeader.put(p.getUniqueId(), both);
        p.sendPlayerListHeaderAndFooter(Msg.mm(header), Msg.mm(footer));
    }

    private Map<String, String> placeholders(Player p, Arena a, int online, String ev) {
        Map<String, String> m = new HashMap<>();
        m.put("online", String.valueOf(online));
        m.put("max", String.valueOf(Bukkit.getMaxPlayers()));
        m.put("server", Msg.esc(plugin.db().serverName()));
        m.put("rank", Msg.esc(plugin.ranks().rank(p).name()));
        m.put("level", String.valueOf(plugin.progression().level(p.getUniqueId())));
        var d = plugin.data().get(p);
        m.put("xp", d == null ? "0" : String.valueOf(Progression.into(d.stat(de.crafterteam.hideandseek.stats.StatsRepository.Stat.XP))));
        m.put("wins", d == null ? "0" : String.valueOf(d.stat(de.crafterteam.hideandseek.stats.StatsRepository.Stat.WINS)));
        m.put("ping", String.valueOf(p.getPing()));
        m.put("event", ev.isEmpty() ? "" : "\n" + ev);
        if (a != null) {
            m.put("arena", String.valueOf(a.id()));
            m.put("map", a.map() == null ? (a.candidates().size() > 1 ? "Abstimmung" : "–") : Msg.esc(a.map().name()));
            m.put("state", a.state().label());
            m.put("players", String.valueOf(a.playerCount()));
            m.put("max_arena", String.valueOf(a.maxPlayers()));
            m.put("hiders", String.valueOf(WinCheck.hiders(a.players())));
            m.put("seekers", String.valueOf(WinCheck.seekers(a.players())));
            GamePlayer gp = a.gp(p.getUniqueId());
            m.put("role", gp == null ? "–" : gp.role.label());
        }
        return m;
    }

    private static String apply(String s, Map<String, String> ph) {
        if (s == null) return "";
        for (var e : ph.entrySet()) s = s.replace("{" + e.getKey() + "}", e.getValue());
        return s.replace("\\n", "\n");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        lastHeader.remove(p.getUniqueId());
        lastOrder.remove(p.getUniqueId());
        plugin.ranks().forget(p.getUniqueId());
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        Team t = main.getEntryTeam(p.getName());
        if (t != null && t.getName().startsWith("hs")) {
            t.removeEntry(p.getName());
            if (t.getEntries().isEmpty()) t.unregister();
        }
        for (Map<String, String> m : assigned.values()) m.remove(p.getName());
    }
}
