package de.crafterteam.hideandseek.bridge;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Gemeinsame MySQL-Datenbank mit LobbySystem und BungeeSystem (alle Zugriffe in einem eigenen Thread):
 * <ul>
 *   <li>ls_game_lobbies – Arenen mit Map, Spielern & Status für die Lobby-Auswahl im Navigator</li>
 *   <li>ls_game_joins – Beitrittswunsch aus der Lobby (welche Arena)</li>
 *   <li>ls_party_members – Party zieht gemeinsam in dieselbe Arena</li>
 *   <li>ls_servers / ls_players.online_server – nur ohne LobbySystem auf diesem Server (sonst macht das LobbySystem den Heartbeat)</li>
 *   <li>ls_players.coins – Coins, falls keine CoinAPI da ist</li>
 * </ul>
 */
public final class NetworkDb {

    @FunctionalInterface
    public interface Task {
        void run(Connection con) throws SQLException;
    }

    private final HideAndSeek plugin;
    private final ExecutorService db = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "HideAndSeek-DB");
        t.setDaemon(true);
        return t;
    });
    private final Map<UUID, String> parties = new ConcurrentHashMap<>();
    private volatile boolean enabled, partyTable, playersTable;
    private volatile String serverName;
    private String url, user, password, lastLobbies = "";
    private long lastLobbiesFull, lastLobbiesTouch;
    private Connection connection;

    public NetworkDb(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return enabled;
    }

    public String serverName() {
        return serverName;
    }

    /** Echten Servernamen vom Proxy (BungeeSystem) übernehmen. */
    public void serverName(String name) {
        if (name == null || name.isBlank() || name.equals(serverName)) return;
        String old = serverName;
        plugin.getLogger().info("Servername vom Proxy übernommen: " + name);
        serverName = name;
        if (enabled && old != null) run(con -> exec(con, "delete from ls_game_lobbies where server = ? and game = ?", old, game()));
        lastLobbies = "";
    }

    private String game() {
        return plugin.lobby().gameId();
    }

    public void start() {
        serverName = plugin.getConfig().getString("network.server-name", "HideAndSeek-1");
        ConfigurationSection m = plugin.getConfig().getConfigurationSection("mysql");
        enabled = m != null && m.getBoolean("enabled", false);
        if (!enabled) return;
        String props = m.getString("properties", "useSSL=false&allowPublicKeyRetrieval=true&characterEncoding=utf8");
        url = "jdbc:mysql://" + m.getString("host", "localhost") + ":" + m.getInt("port", 3306) + "/" + m.getString("database", "lobby")
                + (props == null || props.isBlank() ? "?connectTimeout=5000" : "?" + props + (props.contains("connectTimeout") ? "" : "&connectTimeout=5000"));
        user = m.getString("user", "root");
        password = m.getString("password", "");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ignored) {
        }
        run(con -> {
            try (Statement st = con.createStatement()) {
                st.executeUpdate("create table if not exists ls_game_lobbies (server varchar(64) not null, game varchar(32) not null, "
                        + "lobby_id int not null, map varchar(64) not null, state varchar(16) not null, players int not null default 0, "
                        + "max_players int not null default 0, updated bigint not null default 0, primary key (server, game, lobby_id))");
                st.executeUpdate("create table if not exists ls_game_joins (uuid varchar(36) not null primary key, server varchar(64) not null, "
                        + "game varchar(32) not null, lobby_id int not null, created bigint not null)");
            }
            partyTable = exists(con, "ls_party_members");
            playersTable = exists(con, "ls_players");
            plugin.getLogger().info("Datenbank verbunden (Party-Join: " + partyTable + ", gemeinsame Coins: " + playersTable + ").");
        });
        Bukkit.getScheduler().runTaskTimer(plugin, this::publishLobbies, 60L, 40L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::heartbeat, 40L, 200L);
    }

    public void stop() {
        if (enabled) {
            String srv = serverName;
            boolean own = !plugin.lobby().active();
            run(con -> {
                exec(con, "delete from ls_game_lobbies where server = ? and game = ?", srv, game());
                if (own) {
                    exec(con, "update ls_servers set online = 0, updated = 0 where name = ?", srv);
                    if (playersTable) exec(con, "update ls_players set online_server = '' where online_server = ?", srv);
                }
            });
        }
        db.shutdown();
        try {
            db.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            if (connection != null) connection.close();
        } catch (SQLException ignored) {
        }
    }

    // ── Lobby-Auswahl ────────────────────────────────────────────

    private void publishLobbies() {
        List<Object[]> rows = new ArrayList<>();
        for (Arena a : plugin.arenas().all())
            rows.add(new Object[]{a.id(), a.map() == null ? "?" : a.map().name(), a.state().network(), a.playerCount(), a.maxPlayers()});
        String srv = serverName, game = game();
        long now = System.currentTimeMillis();
        StringBuilder sig = new StringBuilder(srv);
        for (Object[] r : rows) sig.append(java.util.Arrays.toString(r)).append(';');
        String signature = sig.toString();
        if (signature.equals(lastLobbies) && now - lastLobbiesFull < 60_000L) {
            // nichts geändert → nur "lebt noch" (die Lobby zeigt Einträge bis 15 s alt)
            if (now - lastLobbiesTouch >= 6000L) {
                lastLobbiesTouch = now;
                run(con -> exec(con, "update ls_game_lobbies set updated = ? where server = ? and game = ?", now, srv, game));
            }
            return;
        }
        lastLobbies = signature;
        lastLobbiesFull = lastLobbiesTouch = now;
        run(con -> {
            // in einer Transaktion: die Lobby sieht nie eine kurz leere Arena-Liste
            con.setAutoCommit(false);
            try {
                exec(con, "delete from ls_game_lobbies where server = ? and game = ?", srv, game);
                try (PreparedStatement ps = con.prepareStatement("insert into ls_game_lobbies (server, game, lobby_id, map, state, players, max_players, updated) values (?, ?, ?, ?, ?, ?, ?, ?)")) {
                    for (Object[] r : rows) {
                        ps.setString(1, srv);
                        ps.setString(2, game);
                        for (int i = 0; i < 5; i++) ps.setObject(i + 3, r[i]);
                        ps.setLong(8, now);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                con.commit();
            } catch (SQLException e) {
                try {
                    con.rollback();
                } catch (SQLException ignored) {
                }
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        });
    }

    /**
     * Beitrittswunsch aus der Lobby (max. 60 s alt) + Party laden. Callback im Hauptthread:
     * null = kein Wunsch, 0 = neue/leere Arena, sonst Arena-Nummer.
     */
    public void pendingJoin(Player p, Consumer<Integer> then) {
        if (!enabled) {
            then.accept(null);
            return;
        }
        String id = p.getUniqueId().toString(), game = game();
        boolean[] done = {false};
        run(con -> {
            Integer lobby = null;
            try (PreparedStatement ps = con.prepareStatement("select lobby_id from ls_game_joins where uuid = ? and game = ? and created > ?")) {
                ps.setString(1, id);
                ps.setString(2, game);
                ps.setLong(3, System.currentTimeMillis() - 60_000L);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) lobby = rs.getInt(1);
                }
            }
            exec(con, "delete from ls_game_joins where uuid = ? and game = ?", id, game);
            if (partyTable) {
                try (PreparedStatement ps = con.prepareStatement("select m2.uuid, m2.party_id from ls_party_members m1 "
                        + "join ls_party_members m2 on m1.party_id = m2.party_id where m1.uuid = ?")) {
                    ps.setString(1, id);
                    boolean any = false;
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            parties.put(UUID.fromString(rs.getString(1)), rs.getString(2));
                            any = true;
                        }
                    }
                    if (!any) parties.remove(p.getUniqueId());
                }
            }
            Integer result = lobby;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (done[0]) return;
                done[0] = true;
                then.accept(result);
            });
        });
        // Falls die Datenbank hängt
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (done[0]) return;
            done[0] = true;
            then.accept(null);
        }, 40L);
    }

    /** Party-ID (BungeeSystem) oder null. */
    public String party(UUID id) {
        return parties.get(id);
    }

    public void refreshParties(Collection<UUID> ids) {
        if (!enabled || !partyTable || ids.isEmpty()) return;
        List<UUID> list = new ArrayList<>(ids);
        run(con -> {
            Map<UUID, String> found = new HashMap<>();
            String in = String.join(",", Collections.nCopies(list.size(), "?"));
            try (PreparedStatement ps = con.prepareStatement("select uuid, party_id from ls_party_members where uuid in (" + in + ")")) {
                for (int i = 0; i < list.size(); i++) ps.setString(i + 1, list.get(i).toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) found.put(UUID.fromString(rs.getString(1)), rs.getString(2));
                }
            }
            for (UUID u : list) {
                String party = found.get(u);
                if (party == null) parties.remove(u);
                else parties.put(u, party);
            }
        });
    }

    // ── Heartbeat & Online-Status (nur ohne LobbySystem) ─────────

    private void heartbeat() {
        List<UUID> waiting = new ArrayList<>();
        for (Arena a : plugin.arenas().all()) if (a.state().joinable()) for (Player p : a.online()) waiting.add(p.getUniqueId());
        refreshParties(waiting);
        if (plugin.lobby().active()) return;
        boolean open = false;
        for (Arena a : plugin.arenas().all()) if (a.state().joinable() && a.hasRoom()) open = true;
        String state = open ? "WAITING" : "INGAME", name = serverName, game = game();
        int online = Bukkit.getOnlinePlayers().size(), max = Bukkit.getMaxPlayers();
        run(con -> {
            try (Statement st = con.createStatement()) {
                st.executeUpdate("create table if not exists ls_servers (name varchar(64) not null primary key, online int not null default 0, "
                        + "max_players int not null default 0, updated bigint not null default 0, state varchar(32) not null default '', "
                        + "game varchar(32) not null default '')");
            }
            try (PreparedStatement ps = con.prepareStatement("insert into ls_servers (name, online, max_players, updated, state, game) values (?, ?, ?, ?, ?, ?) "
                    + "on duplicate key update online = values(online), max_players = values(max_players), updated = values(updated), "
                    + "state = values(state), game = values(game)")) {
                ps.setString(1, name);
                ps.setInt(2, online);
                ps.setInt(3, max);
                ps.setLong(4, System.currentTimeMillis());
                ps.setString(5, state);
                ps.setString(6, game);
                ps.executeUpdate();
            }
        });
    }

    public void onJoin(Player p) {
        if (!enabled || plugin.lobby().active()) return;
        String id = p.getUniqueId().toString(), srv = serverName;
        run(con -> {
            if (playersTable) exec(con, "update ls_players set online_server = ?, last_seen = ? where uuid = ?", srv, System.currentTimeMillis(), id);
        });
    }

    public void onQuit(Player p) {
        parties.remove(p.getUniqueId());
        if (!enabled || plugin.lobby().active()) return;
        String id = p.getUniqueId().toString(), srv = serverName;
        run(con -> {
            if (playersTable) exec(con, "update ls_players set online_server = '', last_seen = ? where uuid = ? and online_server = ?",
                    System.currentTimeMillis(), id, srv);
        });
    }

    public boolean coinsAvailable() {
        return enabled && playersTable;
    }

    /** Guthaben aus ls_players; Callback im Hauptthread (-1 = Fehler). */
    public void balance(UUID id, Consumer<Long> done) {
        run(con -> {
            long v = -1;
            try (PreparedStatement ps = con.prepareStatement("select coins from ls_players where uuid = ?")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) v = rs.getLong(1);
                }
            }
            long r = v;
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(r));
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> done.accept(-1L)));
    }

    /** Atomar abziehen, nur wenn genug da ist. */
    public void spend(UUID id, long amount, Consumer<Boolean> done) {
        run(con -> {
            int n;
            try (PreparedStatement ps = con.prepareStatement("update ls_players set coins = coins - ? where uuid = ? and coins >= ?")) {
                ps.setLong(1, amount);
                ps.setString(2, id.toString());
                ps.setLong(3, amount);
                n = ps.executeUpdate();
            }
            boolean ok = n > 0;
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(ok));
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> done.accept(false)));
    }

    /** Bestenliste aus hs_stats (Callback im Hauptthread). */
    public void top(String column, int limit, Consumer<List<Map.Entry<String, Long>>> done) {
        run(con -> {
            List<Map.Entry<String, Long>> l = new ArrayList<>();
            try (PreparedStatement ps = con.prepareStatement("select name, " + column + " from hs_stats order by " + column + " desc limit ?")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) l.add(Map.entry(rs.getString(1), rs.getLong(2)));
                }
            }
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(l));
        }, () -> Bukkit.getScheduler().runTask(plugin, () -> done.accept(List.of())));
    }

    /** Coins direkt ins gemeinsame Lobby-Guthaben (wenn keine CoinAPI auf diesem Server). */
    public void addCoins(UUID id, long amount) {
        if (!enabled || amount <= 0) return;
        run(con -> {
            if (playersTable) exec(con, "update ls_players set coins = coins + ? where uuid = ?", amount, id.toString());
        });
    }

    // ── intern ───────────────────────────────────────────────────

    public void run(Task task) {
        run(task, null);
    }

    public void run(Task task, Runnable onError) {
        if (!enabled || db.isShutdown()) {
            if (onError != null) onError.run();
            return;
        }
        db.execute(() -> {
            try {
                task.run(conn());
            } catch (SQLException e) {
                lastCheck = 0;   // beim nächsten Mal Verbindung prüfen
                plugin.getLogger().log(Level.WARNING, "Datenbank: " + e.getMessage());
                if (onError != null && plugin.isEnabled()) onError.run();
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Datenbank-Aufgabe", e);
                if (onError != null && plugin.isEnabled()) onError.run();
            }
        });
    }

    private long lastCheck;

    /** Verbindung wiederverwenden; isValid() (= Roundtrip zum Server) nur, wenn sie länger als 30 s unbenutzt war. */
    private Connection conn() throws SQLException {
        long now = System.currentTimeMillis();
        if (connection == null || connection.isClosed() || now - lastCheck > 30_000 && !connection.isValid(2)) {
            if (connection != null) try {
                connection.close();
            } catch (SQLException ignored) {
            }
            connection = DriverManager.getConnection(url, user, password);
        }
        lastCheck = now;
        return connection;
    }

    private static void exec(Connection con, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            ps.executeUpdate();
        }
    }

    private static boolean exists(Connection con, String table) throws SQLException {
        try (ResultSet rs = con.getMetaData().getTables(con.getCatalog(), null, table, null)) {
            return rs.next();
        }
    }
}
