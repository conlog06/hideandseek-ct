package de.crafterteam.hideandseek.bridge;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Anbindung an das LobbySystem (läuft auf diesem Server im Modus "game"), per Reflection – HideAndSeek baut und läuft auch ohne.
 * <ul>
 *   <li>Server-Status WAITING/INGAME → Navigator, Spielmodus-NPC mit Live-Spielerzahl</li>
 *   <li>Siege/Funde/Gefunden/Runden in ls_game_stats (game "hideandseek") → Lobby-Profil & Bestenlisten</li>
 *   <li>Lobby-XP und Coins über GameAPI/CoinAPI</li>
 * </ul>
 */
public final class LobbyBridge {

    private final HideAndSeek plugin;
    private Object game, coins;
    private Method setState, addStats, addXp, addCoins, setLevel, getCoins, removeCoins;
    private String lastState;

    public LobbyBridge(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public boolean active() {
        return game != null;
    }

    public boolean coinsActive() {
        return coins != null && addCoins != null;
    }

    /** Verzögert nach dem Start aufrufen, damit das LobbySystem geladen ist. */
    public void init() {
        if (!plugin.getConfig().getBoolean("lobbysystem.enabled", true)) return;
        if (Bukkit.getPluginManager().getPlugin("LobbySystem") == null) return;
        try {
            Class<?> api = Class.forName("de.crafterteam.lobbysystem.api.LobbySystemAPI");
            Object g = api.getMethod("game").invoke(null);
            if (g == null) return;
            Class<?> ga = Class.forName("de.crafterteam.lobbysystem.api.GameAPI");
            ga.getMethod("setGame", String.class).invoke(g, gameId());
            setState = ga.getMethod("setState", String.class);
            addStats = ga.getMethod("addStats", UUID.class, String.class, int.class, int.class, int.class, int.class);
            addXp = ga.getMethod("addXp", UUID.class, long.class);
            setLevel = ga.getMethod("setLevel", UUID.class, String.class, int.class);
            game = g;
            try {
                coins = api.getMethod("coins").invoke(null);
                if (coins != null) {
                    Class<?> ca = Class.forName("de.crafterteam.lobbysystem.api.CoinAPI");
                    addCoins = ca.getMethod("addCoins", UUID.class, long.class, String.class);
                    getCoins = ca.getMethod("getCoins", org.bukkit.entity.Player.class);
                    removeCoins = ca.getMethod("removeCoins", UUID.class, long.class, String.class);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                coins = null;
            }
            Bukkit.getScheduler().runTaskTimer(plugin, this::updateState, 20L, 40L);
            plugin.getLogger().info("LobbySystem gefunden – Status, Stats, XP & Coins gehen an die Lobby.");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            game = null;
            plugin.getLogger().warning("LobbySystem gefunden, aber die GameAPI passt nicht: " + e);
        }
    }

    public String gameId() {
        return plugin.getConfig().getString("lobbysystem.game-id", "hideandseek");
    }

    /** WAITING, solange eine Arena Spieler aufnimmt, sonst INGAME. */
    private void updateState() {
        boolean waiting = false;
        for (Arena a : plugin.arenas().all()) if (a.state().joinable() && a.hasRoom()) waiting = true;
        String state = waiting ? "WAITING" : "INGAME";
        if (state.equals(lastState)) return;
        lastState = state;
        call(setState, game, state);
    }

    /** Nach der Runde: Differenzen (Siege, Funde = "Kills", Gefunden = "Tode", Runden). */
    public void addStats(UUID id, String name, int wins, int finds, int found, int games) {
        call(addStats, game, id, name, wins, finds, found, games);
    }

    public void addXp(UUID id, long xp) {
        if (xp > 0) call(addXp, game, id, xp);
    }

    public void addCoins(UUID id, long amount, String reason) {
        if (amount > 0) call(addCoins, coins, id, amount, reason);
    }

    public void setLevel(UUID id, String name, int level) {
        call(setLevel, game, id, name, level);
    }

    /** Sofortiger Stand eines Online-Spielers (-1 = unbekannt). */
    public long getCoins(org.bukkit.entity.Player p) {
        if (getCoins == null || coins == null) return -1;
        try {
            Object v = getCoins.invoke(coins, p);
            return v instanceof Number n ? n.longValue() : -1;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return -1;
        }
    }

    /** Abziehen nur bei genug Guthaben; Ergebnis im Hauptthread. */
    @SuppressWarnings("unchecked")
    public void removeCoins(UUID id, long amount, String reason, java.util.function.Consumer<Boolean> done) {
        if (removeCoins == null || coins == null) {
            done.accept(false);
            return;
        }
        try {
            var f = (java.util.concurrent.CompletableFuture<Boolean>) removeCoins.invoke(coins, id, amount, reason);
            f.whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> done.accept(err == null && Boolean.TRUE.equals(ok))));
        } catch (ReflectiveOperationException | RuntimeException e) {
            done.accept(false);
        }
    }

    private void call(Method m, Object target, Object... args) {
        if (m == null || target == null) return;
        try {
            m.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().fine("LobbySystem-Aufruf fehlgeschlagen: " + e);
        }
    }
}
