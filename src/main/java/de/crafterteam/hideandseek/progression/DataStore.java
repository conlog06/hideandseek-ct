package de.crafterteam.hideandseek.progression;

import de.crafterteam.hideandseek.HideAndSeek;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Spielerdaten (Kosmetik, Erfolge, Quests …): MySQL-Tabelle hs_data (JSON pro Spieler), sonst plugins/HideAndSeek/players/&lt;uuid&gt;.json.
 * Geladen beim Join, gespeichert bei Änderungen (gebündelt alle 5 s) und beim Verlassen.
 */
public final class DataStore {

    private final HideAndSeek plugin;
    private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();
    private final Map<UUID, List<Consumer<PlayerData>>> waiting = new ConcurrentHashMap<>();
    private final File dir;

    public DataStore(HideAndSeek plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "players");
    }

    public void start() {
        dir.mkdirs();
        plugin.db().run(con -> {
            try (var st = con.createStatement()) {
                st.executeUpdate("create table if not exists hs_data (uuid varchar(36) not null primary key, name varchar(16) not null, "
                        + "data mediumtext not null, updated bigint not null default 0)");
            }
        });
        Bukkit.getScheduler().runTaskTimer(plugin, this::flush, 100L, 100L);
    }

    /** Geladene Daten eines Online-Spielers oder null. */
    public PlayerData get(UUID id) {
        return cache.get(id);
    }

    public PlayerData get(Player p) {
        return cache.get(p.getUniqueId());
    }

    /** Beim Join laden (Statistik-Summen + JSON). */
    public void load(Player p) {
        load(p.getUniqueId(), p.getName(), d -> {
            if (Bukkit.getPlayer(d.id) == null) return;
            cache.put(d.id, d);
            plugin.progression().onLoaded(d);
            plugin.tutorial().maybeStart(p, d);
            plugin.season().announce(p);
            List<Consumer<PlayerData>> l = waiting.remove(d.id);
            if (l != null) for (Consumer<PlayerData> c : l) c.accept(d);
        });
    }

    /** Daten bearbeiten – auch offline (z. B. Kosmetik aus einer Lobby-Kiste). Wird danach gespeichert. */
    public void edit(UUID id, String name, Consumer<PlayerData> change) {
        PlayerData d = cache.get(id);
        if (d != null) {
            change.accept(d);
            d.markDirty();
            return;
        }
        if (Bukkit.getPlayer(id) != null) {
            // lädt gerade
            waiting.computeIfAbsent(id, k -> new ArrayList<>()).add(x -> {
                change.accept(x);
                x.markDirty();
            });
            return;
        }
        load(id, name, x -> {
            change.accept(x);
            save(x);
        });
    }

    private void load(UUID id, String name, Consumer<PlayerData> done) {
        PlayerData d = new PlayerData(id, name);
        plugin.stats().load(id, null, entry -> {
            if (entry != null) d.stats.putAll(entry.values());
            if (!plugin.db().enabled()) {
                File f = new File(dir, id + ".json");
                if (f.isFile()) {
                    try {
                        d.fromJson(Files.readString(f.toPath(), StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        d.incomplete = true;
                        plugin.getLogger().warning("Spielerdaten " + id + ": " + e.getMessage());
                    }
                }
                done.accept(d);
                return;
            }
            plugin.db().run(con -> {
                try (PreparedStatement ps = con.prepareStatement("select data from hs_data where uuid = ?")) {
                    ps.setString(1, id.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) d.fromJson(rs.getString(1));
                    }
                }
                Bukkit.getScheduler().runTask(plugin, () -> done.accept(d));
            }, () -> {
                d.incomplete = true;
                Bukkit.getScheduler().runTask(plugin, () -> done.accept(d));
            });
        });
    }

    public void unload(Player p) {
        PlayerData d = cache.remove(p.getUniqueId());
        waiting.remove(p.getUniqueId());
        if (d != null && d.dirty) save(d);
    }

    public void flush() {
        for (PlayerData d : cache.values()) if (d.dirty) save(d);
    }

    public void save(PlayerData d) {
        d.dirty = false;
        if (d.incomplete) return;
        String json = d.toJson(), name = d.name == null ? "?" : d.name;
        if (plugin.db().enabled()) {
            plugin.db().run(con -> {
                try (PreparedStatement ps = con.prepareStatement("insert into hs_data (uuid, name, data, updated) values (?, ?, ?, ?) "
                        + "on duplicate key update name = values(name), data = values(data), updated = values(updated)")) {
                    ps.setString(1, d.id.toString());
                    ps.setString(2, name.length() > 16 ? name.substring(0, 16) : name);
                    ps.setString(3, json);
                    ps.setLong(4, System.currentTimeMillis());
                    ps.executeUpdate();
                }
            });
            return;
        }
        File f = new File(dir, d.id + ".json");
        long ticket = de.crafterteam.hideandseek.util.SafeFile.ticket();
        Runnable write = () -> {
            try {
                de.crafterteam.hideandseek.util.SafeFile.write(f.toPath(), json, ticket);
            } catch (IOException e) {
                plugin.getLogger().warning("Spielerdaten speichern: " + e.getMessage());
            }
        };
        if (plugin.isEnabled()) Bukkit.getScheduler().runTaskAsynchronously(plugin, write);
        else write.run();
    }

    public void saveAll() {
        for (PlayerData d : cache.values()) if (d.dirty) save(d);
    }
}
