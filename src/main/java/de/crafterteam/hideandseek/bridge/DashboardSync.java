package de.crafterteam.hideandseek.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.game.WinCheck;
import de.crafterteam.hideandseek.map.GameMap;
import de.crafterteam.hideandseek.stats.StatsRepository.Stat;
import org.bukkit.Bukkit;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live-Daten fürs Netzwerk-Dashboard (Render) und den Discord-Bot: Arenen, Bestenlisten, Map-Bewertungen.
 * POST {dashboard.url}/api/hideandseek/sync mit X-Proxy-Key (gleicher Schlüssel wie BungeeSystem/Turnier).
 */
public final class DashboardSync {

    private final HideAndSeek plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Map<String, JsonArray> top = new ConcurrentHashMap<>();
    private boolean warned;

    public DashboardSync(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    private String url() {
        String u = plugin.getConfig().getString("dashboard.url", "");
        return u == null ? "" : u.replaceAll("/+$", "");
    }

    public void start() {
        if (url().isBlank() || plugin.getConfig().getString("dashboard.key", "").isBlank()) return;
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshTop, 100L, 20L * 300);
        Bukkit.getScheduler().runTaskTimer(plugin, this::push, 200L, 20L * 30);
        plugin.getLogger().info("Dashboard-Sync aktiv: " + url());
    }

    private void refreshTop() {
        for (Stat s : new Stat[]{Stat.WINS, Stat.FINDS, Stat.XP, Stat.LONGEST_HIDE}) {
            plugin.stats().top(s, 10, list -> {
                JsonArray a = new JsonArray();
                for (var e : list) {
                    JsonObject o = new JsonObject();
                    o.addProperty("name", e.getKey());
                    o.addProperty("value", e.getValue());
                    a.add(o);
                }
                top.put(s.column, a);
            });
        }
    }

    private void push() {
        JsonObject body = new JsonObject();
        body.addProperty("server", plugin.db().serverName());
        body.addProperty("version", plugin.getPluginMeta().getVersion());
        body.addProperty("season", plugin.season().current() == null ? "" : plugin.season().current().name().toLowerCase());
        JsonArray arenas = new JsonArray();
        for (Arena a : plugin.arenas().all()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", a.id());
            o.addProperty("map", a.map() == null ? (a.candidates().size() > 1 ? "Abstimmung" : "-") : a.map().name());
            o.addProperty("state", a.state().network());
            o.addProperty("players", a.playerCount());
            o.addProperty("max", a.maxPlayers());
            o.addProperty("hiders", WinCheck.hiders(a.players()));
            o.addProperty("seekers", WinCheck.seekers(a.players()));
            arenas.add(o);
        }
        body.add("arenas", arenas);
        JsonObject t = new JsonObject();
        top.forEach(t::add);
        body.add("top", t);
        JsonArray maps = new JsonArray();
        List<GameMap> all = List.copyOf(plugin.maps().all());
        for (GameMap m : all) {
            if (!plugin.maps().playable(m)) continue;
            int[] r = plugin.maps().rating(m);
            JsonObject o = new JsonObject();
            o.addProperty("name", m.name());
            o.addProperty("up", r[0]);
            o.addProperty("down", r[1]);
            maps.add(o);
        }
        body.add("maps", maps);
        String json = body.toString(), target = url() + "/api/hideandseek/sync", key = plugin.getConfig().getString("dashboard.key", "");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(target)).timeout(Duration.ofSeconds(15))
                        .header("Content-Type", "application/json").header("X-Proxy-Key", key)
                        .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() != 200 && !warned) {
                    warned = true;
                    plugin.getLogger().warning("Dashboard antwortet mit " + res.statusCode() + " – dashboard.url und dashboard.key prüfen.");
                } else if (res.statusCode() == 200) warned = false;
            } catch (Exception e) {
                if (!warned) plugin.getLogger().warning("Dashboard nicht erreichbar: " + e.getMessage());
                warned = true;
            }
        });
    }
}
