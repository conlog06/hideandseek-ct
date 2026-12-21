package de.crafterteam.hideandseek.bridge;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.game.GamePlayer;
import de.crafterteam.hideandseek.progression.PlayerData;
import de.crafterteam.hideandseek.progression.Progression;
import de.crafterteam.hideandseek.stats.StatsRepository.Stat;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * PlaceholderAPI: %hs_wins%, %hs_finds%, %hs_level%, %hs_arena_state% und mehr
 * (games, hider_wins, seeker_wins, found, taunts, survived, longest_hide, xp, coins_earned, achievements, arena, role, players, map).
 */
public final class Placeholders extends PlaceholderExpansion {

    private final HideAndSeek plugin;

    public Placeholders(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    /** Nur aufrufen, wenn PlaceholderAPI aktiv ist. */
    public static void hook(HideAndSeek plugin) {
        if (new Placeholders(plugin).register()) plugin.getLogger().info("PlaceholderAPI: %hs_…% registriert.");
    }

    @Override
    public @NotNull String getIdentifier() {
        return "hs";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Constantin";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        String key = params.toLowerCase(Locale.ROOT);
        Player online = player == null ? null : player.getPlayer();
        Arena arena = online == null ? null : plugin.arenas().arena(online);
        switch (key) {
            case "arena_state" -> {
                if (arena != null) return plain(arena.state().label());
                for (Arena a : plugin.arenas().all()) if (a.state().joinable() && a.hasRoom()) return "Wartet";
                return "Läuft";
            }
            case "arena" -> {
                return arena == null ? "-" : String.valueOf(arena.id());
            }
            case "map" -> {
                return arena == null || arena.map() == null ? "-" : arena.map().name();
            }
            case "role" -> {
                GamePlayer gp = arena == null || online == null ? null : arena.gp(online.getUniqueId());
                return gp == null ? "-" : plain(gp.role.label());
            }
            case "rank" -> {
                return online == null ? "-" : plugin.ranks().rank(online).name();
            }
            case "players" -> {
                int n = 0;
                for (Arena a : plugin.arenas().all()) n += a.playerCount();
                return String.valueOf(n);
            }
            default -> {
            }
        }
        PlayerData d = player == null ? null : plugin.data().get(player.getUniqueId());
        if (key.equals("level")) return String.valueOf(d == null ? 1 : Progression.level(d.stat(Stat.XP)));
        if (key.equals("achievements")) return String.valueOf(d == null ? 0 : d.achievements.size());
        if (key.equals("coins_earned")) key = "coins";
        for (Stat s : Stat.values()) if (s.column.equals(key)) return String.valueOf(d == null ? 0 : d.stat(s));
        return null;
    }

    private static String plain(String mini) {
        return mini.replaceAll("<[^>]+>", "");
    }
}
