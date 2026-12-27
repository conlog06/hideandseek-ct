package de.crafterteam.hideandseek.stats;

import de.crafterteam.hideandseek.HideAndSeek;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Statistiken: MySQL-Tabelle hs_stats (gleiche Datenbank wie das LobbySystem), sonst lokal in stats.yml.
 * Geschrieben werden nur Differenzen (atomar, auch bei mehreren HideAndSeek-Servern).
 */
public final class StatsRepository {

    public enum Stat {
        GAMES("games", "Runden"), WINS("wins", "Siege"), HIDER_WINS("hider_wins", "Siege als Hider"),
        SEEKER_WINS("seeker_wins", "Siege als Seeker"), FINDS("finds", "Funde"), FOUND("found", "Gefunden worden"),
        TAUNTS("taunts", "Taunts"), SURVIVED("survived", "Überlebenszeit (s)"), LONGEST_HIDE("longest_hide", "Längstes Versteck (s)"),
        COINS("coins", "Verdiente Coins"), XP("xp", "XP");

        public final String column;
        public final String label;

        Stat(String column, String label) {
            this.column = column;
            this.label = label;
        }
    }

    public record Entry(UUID id, String name, Map<Stat, Long> values) {
        public long get(Stat s) {
            return values.getOrDefault(s, 0L);
        }
    }

    private final HideAndSeek plugin;
    private final File file;
    private YamlConfiguration local;
    private boolean dirty;

    public StatsRepository(HideAndSeek plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
    }

    public void start() {
        local = YamlConfiguration.loadConfiguration(file);
        Bukkit.getScheduler().runTaskTimer(plugin, this::flush, 200L, 200L);
        plugin.db().run(con -> {
            StringBuilder sql = new StringBuilder("create table if not exists hs_stats (uuid varchar(36) not null primary key, name varchar(16) not null");
            for (Stat s : Stat.values()) sql.append(", ").append(s.column).append(" bigint not null default 0");
            sql.append(", updated bigint not null default 0)");
            try (var st = con.createStatement()) {
                st.executeUpdate(sql.toString());
            }
        });
    }

    private boolean mysql() {
        return plugin.db().enabled();
    }

    /** Werte addieren (LONGEST_HIDE: Maximum). */
    public void add(UUID id, String name, Map<Stat, Long> delta) {
        if (delta.isEmpty()) return;
        plugin.progression().onStats(id, new EnumMap<>(delta));
        if (!mysql()) {
            String base = "players." + id;
            local.set(base + ".name", name);
            for (Map.Entry<Stat, Long> e : delta.entrySet()) {
                String k = base + "." + e.getKey().column;
                long cur = local.getLong(k);
                local.set(k, e.getKey() == Stat.LONGEST_HIDE ? Math.max(cur, e.getValue()) : cur + e.getValue());
            }
            dirty = true;
            return;
        }
        Map<Stat, Long> d = new EnumMap<>(delta);
        plugin.db().run(con -> {
            StringBuilder cols = new StringBuilder("uuid, name, updated"), vals = new StringBuilder("?, ?, ?"), upd = new StringBuilder("name = values(name), updated = values(updated)");
            for (Stat s : d.keySet()) {
                cols.append(", ").append(s.column);
                vals.append(", ?");
                upd.append(", ").append(s.column).append(" = ")
                        .append(s == Stat.LONGEST_HIDE ? "greatest(" + s.column + ", values(" + s.column + "))" : s.column + " + values(" + s.column + ")");
            }
            try (PreparedStatement ps = con.prepareStatement("insert into hs_stats (" + cols + ") values (" + vals + ") on duplicate key update " + upd)) {
                ps.setString(1, id.toString());
                ps.setString(2, name.length() > 16 ? name.substring(0, 16) : name);
                ps.setLong(3, System.currentTimeMillis());
                int i = 4;
                for (Long v : d.values()) ps.setLong(i++, v);
                ps.executeUpdate();
            }
        });
    }

    public void add(UUID id, String name, Stat stat, long value) {
        Map<Stat, Long> m = new EnumMap<>(Stat.class);
        m.put(stat, value);
        add(id, name, m);
    }

    /** Statistik per UUID oder Name laden. done (Hauptthread) bekommt null, wenn unbekannt. */
    public void load(UUID id, String name, Consumer<Entry> done) {
        if (!mysql()) {
            ConfigurationSection players = local.getConfigurationSection("players");
            ConfigurationSection sec = null;
            if (players != null) {
                if (id != null) sec = players.getConfigurationSection(id.toString());
                if (sec == null && name != null) for (String k : players.getKeys(false)) {
                    ConfigurationSection s = players.getConfigurationSection(k);
                    if (s != null && name.equalsIgnoreCase(s.getString("name"))) sec = s;
                }
            }
            if (sec == null) {
                done.accept(null);
                return;
            }
            Map<Stat, Long> v = new EnumMap<>(Stat.class);
            for (Stat s : Stat.values()) v.put(s, sec.getLong(s.column));
            done.accept(new Entry(UUID.fromString(sec.getName()), sec.getString("name", "?"), v));
            return;
        }
        plugin.db().run(con -> {
            Entry e = null;
            try (PreparedStatement ps = con.prepareStatement(id != null ? "select * from hs_stats where uuid = ?" : "select * from hs_stats where lower(name) = ? order by updated desc limit 1")) {
                ps.setString(1, id != null ? id.toString() : name.toLowerCase(Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        Map<Stat, Long> v = new EnumMap<>(Stat.class);
                        for (Stat s : Stat.values()) v.put(s, rs.getLong(s.column));
                        e = new Entry(UUID.fromString(rs.getString("uuid")), rs.getString("name"), v);
                    }
                }
            }
            Entry result = e;
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(result));
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> done.accept(null)));
    }

    /** Bestenliste (Name → Wert), Callback im Hauptthread. */
    public void top(Stat stat, int limit, Consumer<java.util.List<Map.Entry<String, Long>>> done) {
        if (mysql()) {
            plugin.db().top(stat.column, limit, done);
            return;
        }
        java.util.List<Map.Entry<String, Long>> l = new java.util.ArrayList<>();
        ConfigurationSection players = local.getConfigurationSection("players");
        if (players != null) for (String k : players.getKeys(false)) {
            ConfigurationSection s = players.getConfigurationSection(k);
            if (s != null) l.add(Map.entry(s.getString("name", "?"), s.getLong(stat.column)));
        }
        l.sort(Map.Entry.<String, Long>comparingByValue().reversed());
        done.accept(l.subList(0, Math.min(limit, l.size())));
    }

    public void flush() {
        if (local == null || !dirty && (plugin.isEnabled() || mysql())) return;   // beim Herunterfahren immer schreiben
        dirty = false;
        String data = local.saveToString();
        long ticket = de.crafterteam.hideandseek.util.SafeFile.ticket();
        Runnable write = () -> {
            try {
                de.crafterteam.hideandseek.util.SafeFile.write(file.toPath(), data, ticket);
            } catch (IOException e) {
                plugin.getLogger().warning("stats.yml: " + e.getMessage());
            }
        };
        if (plugin.isEnabled()) Bukkit.getScheduler().runTaskAsynchronously(plugin, write);
        else write.run();
    }
}
