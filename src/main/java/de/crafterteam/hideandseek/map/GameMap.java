package de.crafterteam.hideandseek.map;

import de.crafterteam.hideandseek.util.Loc;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.BoundingBox;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Eine Map: Vorlage-Welt + Spawns, Grenze, Blockliste und Extras (Teleport-Platten, Knöpfe). Gespeichert in maps/&lt;id&gt;.yml. */
public final class GameMap {

    public static final int MIN_BLOCKS = 3;
    public static final int MAX_BLOCKS = 10;

    private final String id;
    private final File file;
    private String name;
    private String source = "";
    private boolean enabled = true;
    private long time = 6000;
    private Loc.Point hiderSpawn, seekerSpawn, seekerRelease;
    private int[] borderMin, borderMax;
    private final List<Material> blocks = new ArrayList<>();
    private final List<int[]> openOnSeek = new ArrayList<>();
    private final Map<Material, Loc.Point> pads = new LinkedHashMap<>();
    private final Map<String, Loc.Point> buttons = new LinkedHashMap<>();

    public GameMap(String id, File file) {
        this.id = id;
        this.file = file;
        this.name = id;
    }

    public static boolean validId(String id) {
        return id != null && id.matches("[a-z0-9_-]{1,24}");
    }

    public static GameMap load(String id, File file) {
        GameMap m = new GameMap(id, file);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        m.name = y.getString("name", id);
        m.source = y.getString("source", "");
        m.enabled = y.getBoolean("enabled", true);
        m.time = y.getLong("time", 6000);
        m.hiderSpawn = Loc.parse(y.getString("hider-spawn"));
        m.seekerSpawn = Loc.parse(y.getString("seeker-spawn"));
        m.seekerRelease = Loc.parse(y.getString("seeker-release"));
        m.borderMin = Loc.block(y.getString("border.min"));
        m.borderMax = Loc.block(y.getString("border.max"));
        for (String s : y.getStringList("blocks")) {
            Material mat = Material.matchMaterial(s);
            if (mat != null && mat.isBlock() && !m.blocks.contains(mat)) m.blocks.add(mat);
        }
        for (String s : y.getStringList("open-on-seek")) {
            int[] b = Loc.block(s);
            if (b != null) m.openOnSeek.add(b);
        }
        ConfigurationSection pads = y.getConfigurationSection("pads");
        if (pads != null) for (String k : pads.getKeys(false)) {
            Material mat = Material.matchMaterial(k);
            Loc.Point to = Loc.parse(pads.getString(k));
            if (mat != null && to != null) m.pads.put(mat, to);
        }
        ConfigurationSection buttons = y.getConfigurationSection("buttons");
        if (buttons != null) for (String k : buttons.getKeys(false)) {
            int[] at = Loc.block(k);
            Loc.Point to = Loc.parse(buttons.getString(k));
            if (at != null && to != null) m.buttons.put(Loc.block(at[0], at[1], at[2]), to);
        }
        return m;
    }

    public void save() throws IOException {
        YamlConfiguration y = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        y.set("name", name);
        y.set("source", source == null || source.isBlank() ? null : source);
        y.set("enabled", enabled);
        y.set("time", time);
        y.set("hider-spawn", hiderSpawn == null ? null : hiderSpawn.toString());
        y.set("seeker-spawn", seekerSpawn == null ? null : seekerSpawn.toString());
        y.set("seeker-release", seekerRelease == null ? null : seekerRelease.toString());
        y.set("border.min", borderMin == null ? null : Loc.block(borderMin[0], borderMin[1], borderMin[2]));
        y.set("border.max", borderMax == null ? null : Loc.block(borderMax[0], borderMax[1], borderMax[2]));
        y.set("blocks", blocks.stream().map(Enum::name).toList());
        // pads/buttons/open-on-seek werden nur per Datei gepflegt und bleiben unverändert erhalten
        file.getParentFile().mkdirs();
        y.save(file);
    }

    /** Name der Vorlage-Welt (Paper 26: world/dimensions/minecraft/&lt;name&gt;). */
    public String templateWorld() {
        return "hs_tpl_" + id.replace('-', '_').toLowerCase(Locale.ROOT);
    }

    /** Was fehlt noch, damit die Map spielbar ist? Leer = fertig. */
    public List<String> missing() {
        List<String> l = new ArrayList<>();
        if (hiderSpawn == null) l.add("Hider-Spawn");
        if (seekerSpawn == null) l.add("Seeker-Käfig");
        if (borderMin == null || borderMax == null) l.add("Grenze (Ecke 1/2)");
        if (blocks.size() < MIN_BLOCKS) l.add("Blockliste (mind. " + MIN_BLOCKS + ", aktuell " + blocks.size() + ")");
        return l;
    }

    public boolean complete() {
        return missing().isEmpty();
    }

    private BoundingBox borderCache;

    /** Grenze (gecacht – wird bei jeder Bewegung gebraucht). Nicht verändern, ggf. clone(). */
    public BoundingBox border() {
        if (borderMin == null || borderMax == null) return null;
        if (borderCache == null) borderCache = Loc.box(borderMin, borderMax);
        return borderCache;
    }

    // ── Getter/Setter ─────────────────────────────────────────────

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void name(String name) {
        this.name = name;
    }

    public String source() {
        return source;
    }

    public void source(String source) {
        this.source = source;
    }

    public boolean enabled() {
        return enabled;
    }

    public void enabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long time() {
        return time;
    }

    public void time(long time) {
        this.time = time;
    }

    public Loc.Point hiderSpawn() {
        return hiderSpawn;
    }

    public void hiderSpawn(Loc.Point p) {
        this.hiderSpawn = p;
    }

    public Loc.Point seekerSpawn() {
        return seekerSpawn;
    }

    public void seekerSpawn(Loc.Point p) {
        this.seekerSpawn = p;
    }

    /** Optional: hierhin werden die Seeker zur Suchphase teleportiert (geschlossener Sucher-Raum). null = bleiben im Käfig */
    public Loc.Point seekerRelease() {
        return seekerRelease;
    }

    public void seekerRelease(Loc.Point p) {
        this.seekerRelease = p;
    }

    public void borderMin(int[] b) {
        this.borderMin = b;
        this.borderCache = null;
    }

    public void borderMax(int[] b) {
        this.borderMax = b;
        this.borderCache = null;
    }

    public int[] borderMin() {
        return borderMin;
    }

    public int[] borderMax() {
        return borderMax;
    }

    public List<Material> blocks() {
        return blocks;
    }

    public List<int[]> openOnSeek() {
        return openOnSeek;
    }

    public Map<Material, Loc.Point> pads() {
        return pads;
    }

    public Map<String, Loc.Point> buttons() {
        return buttons;
    }
}
