package de.crafterteam.hideandseek.map;

import de.crafterteam.hideandseek.HideAndSeek;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

/** Alle Maps (plugins/HideAndSeek/maps/*.yml) und ihre Vorlage-Welten. */
public final class MapRegistry {

    /** Im Jar mitgelieferte Maps (maps/&lt;id&gt;.yml + Quelle). */
    public static final List<String> BUNDLED = List.of("hello-neighbor", "has-remake", "big-sawmill", "greenhouse", "winterdorf");

    private final HideAndSeek plugin;
    private final File dir;
    private final Map<String, GameMap> maps = new TreeMap<>();

    public MapRegistry(HideAndSeek plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "maps");
    }

    public void load() {
        maps.clear();
        dir.mkdirs();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (files != null) for (File f : files) {
            String id = f.getName().substring(0, f.getName().length() - 4).toLowerCase(Locale.ROOT);
            if (!GameMap.validId(id)) continue;
            maps.put(id, GameMap.load(id, f));
        }
    }

    /** Mitgelieferte Maps einmalig anlegen und importieren (gelöschte Maps kommen nicht zurück). */
    public void installBundled() {
        if (!plugin.getConfig().getBoolean("bundled-maps", true)) return;
        File markerFile = new File(plugin.getDataFolder(), "data.yml");
        YamlConfiguration marker = YamlConfiguration.loadConfiguration(markerFile);
        List<String> done = new ArrayList<>(marker.getStringList("bundled-installed"));
        boolean changed = false;
        for (String id : BUNDLED) {
            if (done.contains(id)) {
                patchBundled(id);
                continue;
            }
            File f = new File(dir, id + ".yml");
            if (!f.exists()) plugin.saveResource("maps/" + id + ".yml", false);
            GameMap m = GameMap.load(id, f);
            maps.put(id, m);
            if (!templateExists(m)) plugin.importer().queue(m, m.source(), null);
            done.add(id);
            changed = true;
        }
        if (changed) {
            marker.set("bundled-installed", done);
            try {
                marker.save(markerFile);
            } catch (IOException e) {
                plugin.getLogger().warning("data.yml: " + e.getMessage());
            }
        }
    }

    /** Neue Felder aus der mitgelieferten Map-Datei in bestehende Installationen übernehmen (z. B. seeker-release). */
    private void patchBundled(String id) {
        File f = new File(dir, id + ".yml");
        if (!f.exists()) return;
        try (var in = plugin.getResource("maps/" + id + ".yml")) {
            if (in == null) return;
            YamlConfiguration def = YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            YamlConfiguration cur = YamlConfiguration.loadConfiguration(f);
            boolean changed = false;
            for (String k : def.getKeys(false)) {
                if (cur.contains(k)) continue;
                cur.set(k, def.get(k));
                changed = true;
            }
            // HAS Haus: alte Tür-Öffnung war falsch (Sucher-Raum ist geschlossen, Seeker werden teleportiert)
            if (id.equals("has-remake") && cur.getStringList("open-on-seek").contains("-11 17 -6")) {
                cur.set("open-on-seek", null);
                changed = true;
            }
            if (changed) {
                cur.save(f);
                maps.put(id, GameMap.load(id, f));
                plugin.getLogger().info("Map " + id + " aktualisiert (neue Standardwerte).");
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Map " + id + ": " + e.getMessage());
        }
    }

    // ── Bewertungen ──────────────────────────────────────────────

    private YamlConfiguration ratings;

    private YamlConfiguration ratings() {
        if (ratings == null) ratings = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "ratings.yml"));
        return ratings;
    }

    public void rate(GameMap m, boolean up) {
        String k = m.id() + (up ? ".up" : ".down");
        ratings().set(k, ratings().getInt(k) + 1);
        try {
            ratings().save(new File(plugin.getDataFolder(), "ratings.yml"));
        } catch (IOException e) {
            plugin.getLogger().warning("ratings.yml: " + e.getMessage());
        }
    }

    public int[] rating(GameMap m) {
        return new int[]{ratings().getInt(m.id() + ".up"), ratings().getInt(m.id() + ".down")};
    }

    /** Anteil positiver Bewertungen (geglättet, neue Maps = 50 %). */
    public double score(GameMap m) {
        int[] r = rating(m);
        return (r[0] + 2.0) / (r[0] + r[1] + 4.0);
    }

    /** n Maps zufällig, gewichtet nach Bewertung (gute Maps öfter in der Abstimmung). */
    public List<GameMap> weightedPick(List<GameMap> from, int n) {
        List<GameMap> pool = new ArrayList<>(from), out = new ArrayList<>();
        while (!pool.isEmpty() && out.size() < n) {
            double total = 0;
            for (GameMap m : pool) total += score(m);
            double r = ThreadLocalRandom.current().nextDouble(total);
            GameMap pick = pool.getLast();
            for (GameMap m : pool) {
                r -= score(m);
                if (r <= 0) {
                    pick = m;
                    break;
                }
            }
            out.add(pick);
            pool.remove(pick);
        }
        return out;
    }

    public GameMap get(String id) {
        return id == null ? null : maps.get(id.toLowerCase(Locale.ROOT));
    }

    public Collection<GameMap> all() {
        return Collections.unmodifiableCollection(maps.values());
    }

    public GameMap create(String id) {
        GameMap m = new GameMap(id, new File(dir, id + ".yml"));
        maps.put(id, m);
        return m;
    }

    public void remove(GameMap m) {
        maps.remove(m.id());
    }

    /** Spielbar: aktiv, vollständig, Vorlage vorhanden und nicht gerade im Setup/Import geladen. */
    public boolean playable(GameMap m) {
        return m.enabled() && m.complete() && templateExists(m) && Bukkit.getWorld(m.templateWorld()) == null
                && !plugin.importer().busy(m.id());
    }

    public List<GameMap> playable() {
        List<GameMap> l = new ArrayList<>();
        for (GameMap m : maps.values()) if (playable(m)) l.add(m);
        return l;
    }

    /** Zufällige spielbare Map, möglichst nicht avoid (z. B. die Map der letzten Runde). */
    public GameMap random(GameMap avoid) {
        List<GameMap> l = playable();
        if (l.size() > 1 && avoid != null) l.removeIf(m -> m.id().equals(avoid.id()));
        if (l.isEmpty()) return null;
        return l.get(ThreadLocalRandom.current().nextInt(l.size()));
    }

    // ── Ordner ───────────────────────────────────────────────────

    /** Paper 26: &lt;hauptwelt&gt;/dimensions/minecraft/&lt;name&gt; */
    public static Path dimensionFolder(String worldName) {
        return Bukkit.getServer().getLevelDirectory().resolve("dimensions").resolve("minecraft")
                .resolve(worldName.toLowerCase(Locale.ROOT).replace(' ', '_'));
    }

    /** Vorhandener Ordner einer Welt: neues Format, sonst altes (Serverordner). null = keiner. */
    public static Path existingFolder(String worldName) {
        Path dim = dimensionFolder(worldName);
        if (Files.isDirectory(dim)) return dim;
        File legacy = new File(Bukkit.getWorldContainer(), worldName);
        return legacy.isDirectory() ? legacy.toPath() : null;
    }

    public static boolean templateExists(GameMap m) {
        Path p = existingFolder(m.templateWorld());
        return p != null && (Files.isDirectory(p.resolve("region")) || Files.exists(p.resolve("level.dat")));
    }

    public File importDir() {
        File f = new File(plugin.getDataFolder(), "import");
        f.mkdirs();
        return f;
    }
}
