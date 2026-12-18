package de.crafterteam.hideandseek.command;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.map.GameMap;
import de.crafterteam.hideandseek.map.MapRegistry;
import de.crafterteam.hideandseek.stats.StatsRepository;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /hs join [arena] · leave · stats [spieler] · shop
 * Admin (hideandseek.admin): setup · import · maps · setlobby · start · stop · reload
 */
public final class HsCommand implements TabExecutor {

    private final HideAndSeek plugin;
    private final SetupCommand setup;

    public HsCommand(HideAndSeek plugin) {
        this.plugin = plugin;
        this.setup = new SetupCommand(plugin);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender s, @NotNull Command cmd, @NotNull String label, String @NotNull [] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        Player p = s instanceof Player pl ? pl : null;
        switch (sub) {
            case "join" -> {
                if (p == null) return true;
                Integer wanted = null;
                if (args.length > 1) {
                    try {
                        wanted = Integer.parseInt(args[1].replace("#", ""));
                    } catch (NumberFormatException e) {
                        Msg.send(s, "<bad>Arena-Nummer erwartet.");
                        return true;
                    }
                }
                plugin.arenas().quickJoin(p, wanted);
            }
            case "leave" -> {
                if (p != null) plugin.arenas().toLobby(p);
            }
            case "stats" -> stats(s, args.length > 1 ? args[1] : null);
            case "shop" -> Msg.send(s, "<mut>Der Kosmetik-Shop (Waffenskins, Taunt-Sounds, Fund-Effekte) kommt mit <txt>Version 1.4<mut>.");
            case "setup", "import", "maps", "map" -> {
                if (admin(s)) setup.handle(s, sub, args);
            }
            case "setlobby" -> {
                if (!admin(s) || p == null) return true;
                plugin.arenas().setWaitingLobby(p.getLocation());
                Msg.send(s, "<ok>Wartebereich gesetzt.");
            }
            case "start" -> {
                if (!admin(s)) return true;
                Arena a = target(s, args);
                if (a == null) return true;
                Msg.send(s, a.forceStart() ? "<ok>Arena #" + a.id() + " startet gleich." : "<bad>Start nicht möglich (mind. 2 Spieler, spielbare Map, Arena wartet).");
            }
            case "stop" -> {
                if (!admin(s)) return true;
                Arena a = target(s, args);
                if (a == null) return true;
                a.stop();
                Msg.send(s, "<ok>Arena #" + a.id() + " gestoppt.");
            }
            case "reload" -> {
                if (!admin(s)) return true;
                plugin.reloadConfig();
                plugin.maps().load();
                Msg.send(s, "<ok>Config und Maps neu geladen. <mut>(Anzahl Arenen & MySQL erst nach Neustart)");
            }
            case "arenas" -> {
                for (Arena a : plugin.arenas().all())
                    Msg.send(s, "<txt>#" + a.id() + " " + a.state().label() + " <dim>· <mut>" + (a.map() == null ? "–" : Msg.esc(a.map().name()))
                            + " <dim>· <txt>" + a.playerCount() + "/" + a.maxPlayers());
            }
            default -> help(s);
        }
        return true;
    }

    private Arena target(CommandSender s, String[] args) {
        Arena a = null;
        if (args.length > 1) {
            try {
                a = plugin.arenas().get(Integer.parseInt(args[1].replace("#", "")));
            } catch (NumberFormatException ignored) {
            }
        } else if (s instanceof Player p) a = plugin.arenas().arena(p);
        if (a == null) Msg.send(s, "<bad>Arena nicht gefunden. <mut>/hs " + args[0] + " <Nummer>");
        return a;
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("hideandseek.admin")) return true;
        Msg.send(s, "<bad>Dafür fehlt dir das Recht.");
        return false;
    }

    private void help(CommandSender s) {
        Msg.send(s, Msg.LOGO + " <dim>v" + plugin.getPluginMeta().getVersion());
        Msg.send(s, "<txt>/hs join [arena] <dim>· <txt>/hs leave <dim>· <txt>/hs stats [spieler]");
        if (s.hasPermission("hideandseek.admin")) {
            Msg.send(s, "<txt>/hs maps <dim>· <txt>/hs setup <map> <dim>· <txt>/hs import <datei|ordner> <id>");
            Msg.send(s, "<txt>/hs setlobby <dim>· <txt>/hs start|stop [arena] <dim>· <txt>/hs arenas <dim>· <txt>/hs reload");
        }
    }

    private void stats(CommandSender s, String name) {
        java.util.UUID id = null;
        if (name == null) {
            if (!(s instanceof Player p)) {
                Msg.send(s, "<bad>/hs stats <spieler>");
                return;
            }
            id = p.getUniqueId();
            name = p.getName();
        } else {
            Player online = Bukkit.getPlayerExact(name);
            if (online != null) id = online.getUniqueId();
        }
        String shown = name;
        plugin.stats().load(id, name, e -> {
            if (e == null) {
                Msg.send(s, "<mut>Keine Statistiken für <txt>" + Msg.esc(shown) + "<mut>.");
                return;
            }
            Msg.send(s, "<pri><b>Statistiken</b> <txt>" + Msg.esc(e.name()));
            for (StatsRepository.Stat st : StatsRepository.Stat.values())
                Msg.send(s, "<mut>" + st.label + " <dim>» <txt>" + e.get(st));
        });
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender s, @NotNull Command cmd, @NotNull String label, String @NotNull [] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("join", "leave", "stats", "shop"));
            if (s.hasPermission("hideandseek.admin")) subs.addAll(List.of("maps", "setup", "import", "setlobby", "start", "stop", "arenas", "reload"));
            for (String x : subs) if (x.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(x);
        } else if (args.length == 2 && s.hasPermission("hideandseek.admin")) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "setup", "map" -> {
                    for (GameMap m : plugin.maps().all()) if (m.id().startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(m.id());
                }
                case "import" -> {
                    String[] files = plugin.maps().importDir().list();
                    if (files != null) for (String f : files) if (f.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(f);
                }
                case "start", "stop", "join" -> {
                    for (Arena a : plugin.arenas().all()) out.add(String.valueOf(a.id()));
                }
                default -> {
                }
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("map") && s.hasPermission("hideandseek.admin")) {
            for (String x : List.of("name", "time", "enable", "disable", "delete", "reimport")) if (x.startsWith(args[2].toLowerCase(Locale.ROOT))) out.add(x);
        }
        return out;
    }

    /** Für SetupCommand: Map-Ordner prüfen. */
    static boolean hasTemplate(GameMap m) {
        return MapRegistry.templateExists(m);
    }
}
