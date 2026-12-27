package de.crafterteam.hideandseek.game;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Wer sieht wen: nur Spieler derselben Arena (mehrere Arenen teilen sich den Wartebereich),
 * Hider sind während der Runde für alle anderen versteckt – man sieht nur ihren Block.
 */
public final class Visibility {

    private Visibility() {
    }

    public static boolean shouldSee(HideAndSeek plugin, Player viewer, Player target) {
        if (viewer.equals(target)) return true;
        Arena a = plugin.arenas().arena(viewer), b = plugin.arenas().arena(target);
        if (a != b) return false;
        if (a == null) return true;
        if (a.state().running() || a.state() == de.crafterteam.hideandseek.arena.ArenaState.ENDING) {
            GamePlayer t = a.gp(target.getUniqueId());
            if (t != null && t.hider() && a.disguises().get(target.getUniqueId()) != null) return false;
        }
        return true;
    }

    private static boolean pending;

    /**
     * Sichtbarkeit neu berechnen – gebündelt auf den nächsten Tick, damit mehrere Änderungen
     * im selben Tick (Join + Board + Rollenwechsel …) nur einen O(n²)-Durchlauf kosten.
     */
    public static void refresh(HideAndSeek plugin) {
        if (pending || !plugin.isEnabled()) return;
        pending = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            pending = false;
            refreshNow(plugin);
        });
    }

    public static void refreshNow(HideAndSeek plugin) {
        var online = new java.util.ArrayList<Player>(Bukkit.getOnlinePlayers());
        for (Player v : online)
            for (Player t : online) {
                if (v == t) continue;
                boolean see = shouldSee(plugin, v, t);
                boolean can = v.canSee(t);
                if (see && !can) v.showPlayer(plugin, t);
                else if (!see && can) v.hidePlayer(plugin, t);
            }
    }
}
