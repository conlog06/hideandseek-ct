package de.crafterteam.hideandseek.stats;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Coins & XP. Coins laufen über die CoinAPI des LobbySystems (oder direkt ls_players), XP sind Lobby-XP.
 * Alles Kaufbare ist Kosmetik – Belohnungen geben nie einen Spielvorteil.
 */
public final class Rewards {

    public enum Kind {
        SURVIVE("survive", "Überlebt"), FIND("find", "Hider gefunden"), TAUNT("taunt", "Taunt"),
        SEEKER_WIN("seeker-win", "Seeker-Sieg"), PARTICIPATE("participate", "Teilnahme");

        final String key;
        final String label;

        Kind(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    private final HideAndSeek plugin;

    public Rewards(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public void give(UUID id, String name, Kind kind) {
        int coins = plugin.getConfig().getInt("rewards." + kind.key + ".coins", 0);
        int xp = plugin.getConfig().getInt("rewards." + kind.key + ".xp", 0);
        giveRaw(id, name, coins, xp, kind == Kind.TAUNT ? null : kind.label);
    }

    /** label null = keine Chat-Meldung */
    public void giveRaw(UUID id, String name, int coins, int xp, String label) {
        xp = (int) Math.round(xp * plugin.season().xpMultiplier());
        if (coins > 0) plugin.coins().add(id, coins, "hideandseek");
        if (xp > 0) plugin.lobby().addXp(id, xp);
        Map<StatsRepository.Stat, Long> d = new EnumMap<>(StatsRepository.Stat.class);
        if (coins > 0) d.put(StatsRepository.Stat.COINS, (long) coins);
        if (xp > 0) d.put(StatsRepository.Stat.XP, (long) xp);
        plugin.stats().add(id, name == null ? "?" : name, d);
        Player p = Bukkit.getPlayer(id);
        if (p != null && (coins > 0 || xp > 0) && label != null)
            Msg.send(p, "<acc>+" + coins + " Coins <dim>· <info>+" + xp + " XP <dim>(" + label + ")");
    }
}
