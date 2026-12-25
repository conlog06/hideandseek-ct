package de.crafterteam.hideandseek.command;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.arena.PrivateRound;
import de.crafterteam.hideandseek.map.GameMap;
import de.crafterteam.hideandseek.util.Gui;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Msg;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Private Runden (Party, YouTuber, Events): /hs private [invite|join|kick|start|open|close].
 * Eigene Zeiten, fester Modus, feste Map; nicht in der Lobby-Auswahl, standardmäßig ohne Coins/Statistik.
 */
final class PrivateCommand {

    private static final int[] HIDE = {0, 15, 30, 45, 60, 90};
    private static final int[] SEEK = {0, 120, 180, 300, 420, 600};

    private final HideAndSeek plugin;

    PrivateCommand(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    void handle(Player p, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(java.util.Locale.ROOT) : "";
        if (sub.equals("join")) {
            if (args.length < 3) {
                Msg.send(p, "<bad>/hs private join <Besitzer>");
                return;
            }
            Player owner = Bukkit.getPlayerExact(args[2]);
            Arena a = owner == null ? null : plugin.arenas().privateOf(owner.getUniqueId());
            if (a == null) {
                Msg.send(p, "<bad>Keine private Runde von " + Msg.esc(args[2]) + ".");
                return;
            }
            if (plugin.arenas().arena(p) == a) return;
            if (!a.privateRound().mayJoin(p)) {
                Msg.send(p, "<bad>Du bist nicht eingeladen.");
                return;
            }
            Arena cur = plugin.arenas().arena(p);
            if (cur != null) cur.leave(p);
            if (!a.join(p) && !a.spectate(p)) Msg.send(p, "<bad>Beitritt gerade nicht möglich.");
            return;
        }
        if (!p.hasPermission("hideandseek.private")) {
            Msg.send(p, "<bad>Private Runden brauchen das Recht <txt>hideandseek.private<bad>.");
            return;
        }
        Arena a = plugin.arenas().privateOf(p.getUniqueId());
        switch (sub) {
            case "", "create", "menu", "settings" -> {
                if (a == null) {
                    a = plugin.arenas().createPrivate(p);
                    if (a == null) {
                        Msg.send(p, "<bad>Gerade sind zu viele private Runden offen.");
                        return;
                    }
                    Msg.send(p, "<ok>Private Runde erstellt. <mut>Einladen: <txt>/hs private invite <Name><mut>, starten: <txt>/hs private start");
                }
                menu(p, a);
            }
            case "invite" -> {
                if (a == null || args.length < 3) {
                    Msg.send(p, a == null ? "<bad>Erst <txt>/hs private<bad> erstellen." : "<bad>/hs private invite <Name>");
                    return;
                }
                Player t = Bukkit.getPlayerExact(args[2]);
                if (t == null) {
                    Msg.send(p, "<bad>" + Msg.esc(args[2]) + " ist nicht auf diesem Server.");
                    return;
                }
                a.privateRound().invited.add(t.getUniqueId());
                Msg.send(p, "<ok>" + Msg.esc(t.getName()) + " eingeladen.");
                t.sendMessage(Msg.mm(Msg.PREFIX + "<txt>" + Msg.esc(p.getName()) + " <mut>lädt dich zu einer privaten Runde ein. ")
                        .append(Msg.mm("<ok><b>[Beitreten]").clickEvent(ClickEvent.runCommand("/hs private join " + p.getName()))));
            }
            case "kick" -> {
                if (a == null || args.length < 3) return;
                Player t = Bukkit.getPlayerExact(args[2]);
                if (t == null || plugin.arenas().arena(t) != a || t.equals(p)) return;
                a.privateRound().invited.remove(t.getUniqueId());
                plugin.arenas().leaveToHub(t);
                Msg.send(t, "<bad>Du wurdest aus der privaten Runde entfernt.");
                Msg.send(p, "<ok>" + Msg.esc(t.getName()) + " entfernt.");
            }
            case "open" -> {
                if (a == null) return;
                a.privateRound().open = !a.privateRound().open;
                Msg.send(p, a.privateRound().open ? "<ok>Offen – jeder kann mit <txt>/hs private join " + p.getName() + "<ok> beitreten."
                        : "<mut>Nur noch mit Einladung.");
            }
            case "start" -> {
                if (a != null) a.privateStart(p);
                else Msg.send(p, "<bad>Du hast keine private Runde.");
            }
            case "close" -> {
                if (a == null) return;
                plugin.arenas().closePrivate(a);
                Msg.send(p, "<mut>Private Runde geschlossen.");
            }
            default -> Msg.send(p, "<bad>/hs private [invite|join|kick|start|open|close]");
        }
    }

    private void menu(Player p, Arena a) {
        PrivateRound r = a.privateRound();
        Gui gui = new Gui(3, "<dark_gray>Private Runde");
        gui.set(10, Items.make(Material.CLOCK, null, "<hid><b>Versteckzeit", "<txt>" + (r.hideTime == 0 ? "Standard" : r.hideTime + " s"), "", "<acc>Klicke zum Ändern"),
                pl -> {
                    r.hideTime = next(HIDE, r.hideTime);
                    menu(pl, a);
                });
        gui.set(11, Items.make(Material.COMPASS, null, "<see><b>Suchzeit", "<txt>" + (r.seekTime == 0 ? "Standard" : Msg.time(r.seekTime)), "", "<acc>Klicke zum Ändern"),
                pl -> {
                    r.seekTime = next(SEEK, r.seekTime);
                    menu(pl, a);
                });
        String mode = r.infection == null ? "Abstimmung" : r.infection ? "Infektion" : "Klassisch";
        gui.set(12, Items.make(Material.ZOMBIE_HEAD, null, "<pri><b>Modus", "<txt>" + mode, "", "<acc>Klicke zum Ändern"), pl -> {
            r.infection = r.infection == null ? Boolean.TRUE : r.infection ? Boolean.FALSE : null;
            menu(pl, a);
        });
        List<GameMap> maps = new ArrayList<>(plugin.maps().playable());
        GameMap chosen = r.mapId == null ? null : plugin.maps().get(r.mapId);
        gui.set(14, Items.make(Material.FILLED_MAP, null, "<pri><b>Map", "<txt>" + (chosen == null ? "Abstimmung" : Msg.esc(chosen.name())), "", "<acc>Klicke zum Ändern"),
                pl -> {
                    if (maps.isEmpty()) return;
                    int i = chosen == null ? -1 : maps.indexOf(chosen);
                    r.mapId = i + 1 >= maps.size() ? null : maps.get(i + 1).id();
                    if (a.state().joinable() && a.map() == null || a.state() == de.crafterteam.hideandseek.arena.ArenaState.WAITING) a.pickMap();
                    menu(pl, a);
                });
        gui.set(15, Items.make(r.open ? Material.OAK_DOOR : Material.IRON_DOOR, null, r.open ? "<ok><b>Offen" : "<bad><b>Nur mit Einladung",
                "<mut>Beitritt: /hs private join " + r.ownerName, "", "<acc>Klicke zum Umschalten"), pl -> {
            r.open = !r.open;
            menu(pl, a);
        });
        gui.set(16, Items.make(Material.PLAYER_HEAD, null, "<acc><b>Spieler: " + a.playerCount(), "<mut>Einladen: /hs private invite <Name>",
                "<dim>Private Runden geben " + (a.ranked() ? "Coins & Statistik" : "keine Coins/Statistik")), null);
        gui.set(22, Items.make(Material.LIME_DYE, null, "<ok><b>Starten", "<mut>ab 2 Spielern"), pl -> {
            pl.closeInventory();
            a.privateStart(pl);
        });
        gui.fill().open(p);
    }

    private static int next(int[] values, int cur) {
        for (int i = 0; i < values.length; i++) if (values[i] == cur) return values[(i + 1) % values.length];
        return values[0];
    }
}
