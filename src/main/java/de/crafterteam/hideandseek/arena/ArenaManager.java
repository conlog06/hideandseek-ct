package de.crafterteam.hideandseek.arena;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.map.GameMap;
import de.crafterteam.hideandseek.game.GamePlayer;
import de.crafterteam.hideandseek.game.Kits;
import de.crafterteam.hideandseek.game.Visibility;
import de.crafterteam.hideandseek.util.Loc;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Alle Arenen dieses Servers, Auto-Join in die vollste wartende Arena, Warteschlange, Party-Join, Rejoin. */
public final class ArenaManager {

    private final HideAndSeek plugin;
    private final List<Arena> arenas = new ArrayList<>();
    private final Map<UUID, Arena> byPlayer = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<UUID> queue = new LinkedHashSet<>();
    /** Private Runden (nicht in der Lobby-Auswahl, kein Auto-Join) */
    private final List<Arena> privates = new ArrayList<>();
    private int nextPrivateId = 101;

    /** Map-Bewertung: Spieler → (Map-ID, gültig bis). Bleibt nach Rundenende 3 Minuten klickbar. */
    private final Map<UUID, Map.Entry<String, Long>> ratable = new java.util.HashMap<>();

    public void allowRating(UUID player, String mapId) {
        ratable.put(player, Map.entry(mapId, System.currentTimeMillis() + 180_000L));
    }

    /** @return true = gezählt, false = schon bewertet / abgelaufen */
    public boolean rate(Player p, String mapId, boolean up) {
        var e = ratable.get(p.getUniqueId());
        if (e == null || !e.getKey().equals(mapId) || System.currentTimeMillis() > e.getValue()) return false;
        GameMap m = plugin.maps().get(mapId);
        if (m == null) return false;
        ratable.remove(p.getUniqueId());
        plugin.maps().rate(m, up);
        return true;
    }

    public ArenaManager(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public void start() {
        int n = Math.max(1, Math.min(16, plugin.getConfig().getInt("arenas", 2)));
        for (int i = 1; i <= n; i++) arenas.add(new Arena(plugin, i));
    }

    public void shutdown() {
        for (Arena a : arenas) a.shutdown();
        for (Arena a : privates) a.shutdown();
        arenas.clear();
        privates.clear();
        byPlayer.clear();
    }

    public List<Arena> all() {
        return Collections.unmodifiableList(arenas);
    }

    public Arena get(int id) {
        for (Arena a : arenas) if (a.id() == id) return a;
        for (Arena a : privates) if (a.id() == id) return a;
        return null;
    }

    public Arena arena(Player p) {
        return byPlayer.get(p.getUniqueId());
    }

    void index(Player p, Arena a) {
        byPlayer.put(p.getUniqueId(), a);
        queue.remove(p.getUniqueId());
    }

    void unindex(UUID id) {
        byPlayer.remove(id);
    }

    // ── Private Runden ───────────────────────────────────────────

    public List<Arena> privates() {
        return Collections.unmodifiableList(privates);
    }

    public Arena privateOf(UUID owner) {
        for (Arena a : privates) if (a.privateRound().owner.equals(owner)) return a;
        return null;
    }

    public Arena createPrivate(Player owner) {
        Arena existing = privateOf(owner.getUniqueId());
        if (existing != null) return existing;
        int max = plugin.getConfig().getInt("private.max-rounds", 4);
        if (privates.size() >= max) return null;
        Arena a = new Arena(plugin, nextPrivateId++);
        a.makePrivate(new PrivateRound(owner));
        privates.add(a);
        Arena cur = arena(owner);
        if (cur != null) cur.leave(owner);
        queue.remove(owner.getUniqueId());
        a.join(owner);
        return a;
    }

    public void closePrivate(Arena a) {
        if (!privates.remove(a)) return;
        for (Player p : a.online()) {
            a.leave(p);
            home(p);
        }
        a.shutdown();
    }

    /** Arena mit gehaltenem Platz nach Verbindungsabbruch. */
    public Arena rejoinArena(UUID id) {
        for (Arena a : arenas) if (a.hasOffline(id)) return a;
        for (Arena a : privates) if (a.hasOffline(id)) return a;
        return null;
    }

    public Location waitingLobby() {
        String s = plugin.getConfig().getString("waiting-lobby", "");
        if (s != null && !s.isBlank()) {
            String[] parts = s.split(";", 2);
            World w = parts.length == 2 ? Bukkit.getWorld(parts[0]) : null;
            Loc.Point p = Loc.parse(parts.length == 2 ? parts[1] : s);
            if (w != null && p != null) return p.in(w);
        }
        return Bukkit.getWorlds().getFirst().getSpawnLocation();
    }

    public void setWaitingLobby(Location l) {
        plugin.getConfig().set("waiting-lobby", l.getWorld().getName() + ";" + Loc.of(l));
        plugin.saveConfig();
    }

    /**
     * Beste Arena: Party-Mitglieder zuerst, dann gewünschte Arena (Lobby-Auswahl), sonst die vollste wartende Arena.
     * @param wanted null = egal, 0 = möglichst leere Arena („Neue Lobby starten“), sonst Arena-Nummer
     */
    public Arena best(Player p, Integer wanted) {
        String party = plugin.db().party(p.getUniqueId());
        if (party != null) {
            for (Arena a : arenas) {
                if (!a.state().joinable() || !a.hasRoom()) continue;
                for (GamePlayer gp : a.players()) if (party.equals(plugin.db().party(gp.id))) return a;
            }
        }
        if (wanted != null && wanted > 0) {
            Arena a = get(wanted);
            if (a != null && (a.state().joinable() && a.hasRoom() || a.state().running())) return a;
        }
        Arena best = null;
        for (Arena a : arenas) {
            if (!a.state().joinable() || !a.hasRoom()) continue;
            if (best == null) best = a;
            else if (wanted != null && wanted == 0 ? a.playerCount() < best.playerCount() : a.playerCount() > best.playerCount()) best = a;
        }
        return best;
    }

    /** Beitreten (Befehl, „Nochmal“-Item, Auto-Join). Läuft überall eine Runde: Warteschlange. */
    public boolean quickJoin(Player p, Integer wanted) {
        Arena cur = arena(p);
        if (cur != null) {
            Msg.send(p, "<mut>Du bist schon in Arena <txt>#" + cur.id() + "<mut>.");
            return false;
        }
        Arena a = best(p, wanted);
        if (a != null && a.state().running()) {
            if (a.spectate(p)) return true;
            a = best(p, null);
        }
        if (a != null && a.join(p)) {
            if (de.crafterteam.hideandseek.bridge.TurnierHook.shared() && !plugin.pack().loaded(p)) plugin.pack().send(p);
            return true;
        }
        queue.add(p.getUniqueId());
        if (!de.crafterteam.hideandseek.bridge.TurnierHook.shared()) {
            p.teleport(waitingLobby());
            Kits.afterGame(p);
        }
        Msg.send(p, "<acc>Alle Arenen spielen gerade. <mut>Du kommst automatisch in die nächste Runde.");
        return false;
    }

    /** Eine Arena ist wieder frei: Warteschlange abarbeiten. */
    void pullQueue(Arena a) {
        for (UUID id : new ArrayList<>(queue)) {
            if (!a.hasRoom()) break;
            Player p = Bukkit.getPlayer(id);
            queue.remove(id);
            if (p != null && arena(p) == null) a.join(p);
        }
    }

    public void dequeue(UUID id) {
        queue.remove(id);
    }

    /** Arena verlassen und in den Wartebereich (Items „Nochmal“/„Lobby“). */
    public void leaveToHub(Player p) {
        Arena a = arena(p);
        if (a != null) a.leave(p);
        queue.remove(p.getUniqueId());
        home(p);
        Visibility.refresh(plugin);
    }

    /**
     * Raus aus dem Spiel: Wartebereich mit den Items „Nochmal“/„Lobby“ –
     * auf dem gemeinsamen Server stattdessen leer zurück in die Turnier-Lobby.
     */
    public void home(Player p) {
        if (de.crafterteam.hideandseek.bridge.TurnierHook.shared()) {
            Kits.reset(p, Bukkit.getDefaultGameMode());
            if (de.crafterteam.hideandseek.bridge.TurnierHook.toLobby(p)) return;
        }
        p.teleport(waitingLobby());
        Kits.afterGame(p);
    }

    /** Ganz raus: Lobby-Server (BungeeCord), sonst Wartebereich. */
    public void toLobby(Player p) {
        Arena a = arena(p);
        if (a != null) a.leave(p);
        queue.remove(p.getUniqueId());
        if (de.crafterteam.hideandseek.bridge.TurnierHook.shared() || !plugin.bungee().toLobby(p)) {
            home(p);
            Msg.send(p, "<mut>Du hast die Runde verlassen.");
        }
        Visibility.refresh(plugin);
    }

    /** Server betreten: Rejoin → Wunsch aus der Lobby/Party → Auto-Join (server-mode). */
    public void onJoin(Player p) {
        Arena re = rejoinArena(p.getUniqueId());
        if (re != null) {
            re.rejoin(p);
            return;
        }
        if (de.crafterteam.hideandseek.bridge.TurnierHook.shared()) return;   // gemeinsamer Server: niemanden beim Betreten übernehmen
        p.teleport(waitingLobby());
        Kits.afterGame(p);
        Visibility.refresh(plugin);
        plugin.db().pendingJoin(p, wanted -> {
            if (!p.isOnline() || arena(p) != null) return;
            if (wanted != null || plugin.getConfig().getBoolean("server-mode", true)) quickJoin(p, wanted);
        });
    }

    public void onQuit(Player p) {
        queue.remove(p.getUniqueId());
        ratable.remove(p.getUniqueId());
        Arena a = arena(p);
        if (a != null) a.quit(p);
        byPlayer.remove(p.getUniqueId());
    }
}
