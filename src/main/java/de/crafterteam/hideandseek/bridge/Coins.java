package de.crafterteam.hideandseek.bridge;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.progression.PlayerData;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Coins – immer das gemeinsame Lobby-Guthaben, wenn möglich:
 * 1. CoinAPI des LobbySystems (auf diesem Server), 2. direkt ls_players (MySQL), 3. lokal (ohne Netzwerk).
 */
public final class Coins {

    private final HideAndSeek plugin;

    public Coins(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public String mode() {
        if (plugin.lobby().coinsActive()) return "LobbySystem";
        if (plugin.db().coinsAvailable()) return "Datenbank";
        return "lokal";
    }

    public void add(UUID id, long amount, String reason) {
        if (amount <= 0) return;
        if (plugin.lobby().coinsActive()) plugin.lobby().addCoins(id, amount, reason);
        else if (plugin.db().coinsAvailable()) plugin.db().addCoins(id, amount);
        else plugin.data().edit(id, null, d -> d.wallet += amount);
    }

    /** Kontostand (Callback im Hauptthread, -1 = unbekannt). */
    public void balance(Player p, Consumer<Long> done) {
        if (plugin.lobby().coinsActive()) {
            done.accept(plugin.lobby().getCoins(p));
            return;
        }
        if (plugin.db().coinsAvailable()) {
            plugin.db().balance(p.getUniqueId(), done);
            return;
        }
        PlayerData d = plugin.data().get(p);
        done.accept(d == null ? -1 : d.wallet);
    }

    /** Abziehen, nur wenn genug da ist (Callback im Hauptthread). */
    public void spend(Player p, long amount, String reason, Consumer<Boolean> done) {
        if (amount <= 0) {
            done.accept(true);
            return;
        }
        if (plugin.lobby().coinsActive()) {
            plugin.lobby().removeCoins(p.getUniqueId(), amount, reason, done);
            return;
        }
        if (plugin.db().coinsAvailable()) {
            plugin.db().spend(p.getUniqueId(), amount, done);
            return;
        }
        PlayerData d = plugin.data().get(p);
        if (d == null || d.wallet < amount) {
            done.accept(false);
            return;
        }
        d.wallet -= amount;
        d.markDirty();
        done.accept(true);
    }
}
