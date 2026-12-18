package de.crafterteam.hideandseek.command;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.map.GameMap;
import de.crafterteam.hideandseek.map.MapRegistry;
import de.crafterteam.hideandseek.util.FileUtil;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Maps verwalten: /hs maps · /hs setup &lt;map&gt; · /hs import &lt;quelle&gt; &lt;id&gt; · /hs map &lt;id&gt; name|time|enable|disable|delete|reimport */
final class SetupCommand {

    private final HideAndSeek plugin;

    SetupCommand(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    void handle(CommandSender s, String sub, String[] args) {
        switch (sub) {
            case "maps" -> list(s);
            case "setup" -> setup(s, args);
            case "import" -> importMap(s, args);
            case "map" -> map(s, args);
            default -> {
            }
        }
    }

    private void list(CommandSender s) {
        if (plugin.maps().all().isEmpty()) {
            Msg.send(s, "<mut>Keine Maps. <txt>/hs import <datei|ordner> <id> <mut>(Dateien in plugins/HideAndSeek/import/)");
            return;
        }
        for (GameMap m : plugin.maps().all()) {
            String state;
            if (plugin.importer().busy(m.id())) state = "<acc>importiert …";
            else if (!MapRegistry.templateExists(m)) state = "<bad>Vorlage fehlt";
            else if (!m.complete()) state = "<acc>fehlt: " + String.join(", ", m.missing());
            else if (!m.enabled()) state = "<mut>deaktiviert";
            else if (Bukkit.getWorld(m.templateWorld()) != null) state = "<acc>im Setup";
            else state = "<ok>spielbar";
            Msg.send(s, "<txt>" + m.id() + " <dim>(" + Msg.esc(m.name()) + ") <dim>· " + state + " <dim>· <mut>" + m.blocks().size() + " Blöcke");
        }
    }

    private void setup(CommandSender s, String[] args) {
        if (!(s instanceof Player p)) {
            Msg.send(s, "<bad>Nur ingame.");
            return;
        }
        if (args.length < 2) {
            Msg.send(s, "<bad>/hs setup <map> <dim>(neue ID = leere Welt zum Bauen)");
            return;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        GameMap m = plugin.maps().get(id);
        if (m == null) {
            if (!GameMap.validId(id)) {
                Msg.send(s, "<bad>Ungültige ID (a-z, 0-9, _ und -, max. 24 Zeichen).");
                return;
            }
            m = plugin.maps().create(id);
            Msg.send(s, "<mut>Neue Map <txt>" + id + "<mut> – leere Welt zum Bauen. Fertige Welten/Schematics lieber mit <txt>/hs import<mut>.");
        }
        plugin.setup().start(p, m);
    }

    private void importMap(CommandSender s, String[] args) {
        if (args.length < 3) {
            Msg.send(s, "<bad>/hs import <datei|ordner> <id> <dim>– aus plugins/HideAndSeek/import/ (.schem, Welt-Ordner oder .zip)");
            String[] files = plugin.maps().importDir().list();
            if (files != null && files.length > 0) Msg.send(s, "<mut>Gefunden: <txt>" + String.join(", ", files));
            return;
        }
        String source = args[1];
        String id = args[2].toLowerCase(Locale.ROOT);
        if (!GameMap.validId(id)) {
            Msg.send(s, "<bad>Ungültige ID (a-z, 0-9, _ und -, max. 24 Zeichen).");
            return;
        }
        if (!new File(plugin.maps().importDir(), source).exists()) {
            Msg.send(s, "<bad>Nicht gefunden: plugins/HideAndSeek/import/" + Msg.esc(source));
            return;
        }
        GameMap m = plugin.maps().get(id);
        if (m == null) {
            m = plugin.maps().create(id);
            String name = args.length > 3 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : id;
            m.name(name);
        }
        if (Bukkit.getWorld(m.templateWorld()) != null || plugin.setup().editing(m)) {
            Msg.send(s, "<bad>Die Map ist gerade im Setup geöffnet.");
            return;
        }
        plugin.importer().queue(m, source, s);
    }

    private void map(CommandSender s, String[] args) {
        if (args.length < 3) {
            Msg.send(s, "<bad>/hs map <id> name <Name> | time <Ticks> | enable | disable | delete | reimport");
            return;
        }
        GameMap m = plugin.maps().get(args[1]);
        if (m == null) {
            Msg.send(s, "<bad>Map nicht gefunden.");
            return;
        }
        switch (args[2].toLowerCase(Locale.ROOT)) {
            case "name" -> {
                if (args.length < 4) return;
                m.name(String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
                save(s, m, "Name gesetzt.");
            }
            case "time" -> {
                try {
                    m.time(Long.parseLong(args[3]));
                    save(s, m, "Tageszeit gesetzt.");
                } catch (RuntimeException e) {
                    Msg.send(s, "<bad>/hs map " + m.id() + " time <0-24000>");
                }
            }
            case "enable", "disable" -> {
                m.enabled(args[2].equalsIgnoreCase("enable"));
                save(s, m, m.enabled() ? "Map aktiviert." : "Map deaktiviert.");
            }
            case "reimport" -> {
                if (m.source() == null || m.source().isBlank()) {
                    Msg.send(s, "<bad>Keine Quelle gespeichert.");
                    return;
                }
                if (Bukkit.getWorld(m.templateWorld()) != null) {
                    Msg.send(s, "<bad>Die Map ist gerade im Setup geöffnet.");
                    return;
                }
                plugin.importer().queue(m, m.source(), s);
            }
            case "delete" -> {
                if (Bukkit.getWorld(m.templateWorld()) != null) {
                    Msg.send(s, "<bad>Erst das Setup beenden.");
                    return;
                }
                plugin.maps().remove(m);
                File f = new File(plugin.getDataFolder(), "maps/" + m.id() + ".yml");
                if (!f.delete()) f.deleteOnExit();
                var folder = MapRegistry.existingFolder(m.templateWorld());
                if (folder != null) FileUtil.delete(folder.toFile());
                Msg.send(s, "<ok>Map " + m.id() + " gelöscht.");
            }
            default -> Msg.send(s, "<bad>Unbekannt. " + String.join(", ", List.of("name", "time", "enable", "disable", "delete", "reimport")));
        }
    }

    private void save(CommandSender s, GameMap m, String ok) {
        try {
            m.save();
            Msg.send(s, "<ok>" + ok);
        } catch (IOException e) {
            Msg.send(s, "<bad>Speichern fehlgeschlagen: " + Msg.esc(e.getMessage()));
        }
    }
}
