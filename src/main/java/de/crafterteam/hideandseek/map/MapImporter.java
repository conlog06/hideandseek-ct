package de.crafterteam.hideandseek.map;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.util.FileUtil;
import de.crafterteam.hideandseek.util.Loc;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Importiert Maps als Vorlage-Welt (hs_tpl_&lt;id&gt;), nacheinander und ohne Lag:
 * <ul>
 *   <li>Welt-Ordner (alt: region/ im Ordner, neu: dimensions/minecraft/overworld/region) aus plugins/HideAndSeek/import/</li>
 *   <li>.schem (WorldEdit/Sponge) – wird in eine leere Welt eingefügt, Spawns/Grenze/Blockliste automatisch</li>
 *   <li>mitgelieferte Maps aus dem Jar (worlds.zip:&lt;ordner&gt;, &lt;name&gt;.schem)</li>
 * </ul>
 */
public final class MapImporter {

    private record Job(GameMap map, String source, CommandSender sender) {
    }

    private final HideAndSeek plugin;
    private final Queue<Job> queue = new ArrayDeque<>();
    private final Set<String> busy = new HashSet<>();
    private boolean running;

    public MapImporter(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public boolean busy(String id) {
        return busy.contains(id);
    }

    public void queue(GameMap map, String source, CommandSender notify) {
        busy.add(map.id());
        queue.add(new Job(map, source == null ? "" : source.trim(), notify));
        if (!running) next();
    }

    private void next() {
        Job job = queue.poll();
        if (job == null) {
            running = false;
            return;
        }
        running = true;
        info(job, "<mut>Importiere <txt>" + Msg.esc(job.map().name()) + "<mut> aus <txt>" + Msg.esc(job.source()) + "<mut> …");
        Consumer<String> finish = err -> {
            busy.remove(job.map().id());
            if (err != null) info(job, "<bad>Import von " + Msg.esc(job.map().id()) + " fehlgeschlagen: " + Msg.esc(err));
            else {
                try {
                    job.map().source(job.source());
                    job.map().save();
                } catch (IOException e) {
                    plugin.getLogger().warning("Map speichern: " + e.getMessage());
                }
                List<String> miss = job.map().missing();
                info(job, miss.isEmpty() ? "<ok>Map <txt>" + Msg.esc(job.map().name()) + "<ok> ist spielbar."
                        : "<acc>Map importiert. Noch einrichten mit <txt>/hs setup " + job.map().id() + "<acc>: " + String.join(", ", miss));
            }
            Bukkit.getScheduler().runTaskLater(plugin, this::next, 20L);
        };
        try {
            if (job.source().toLowerCase(Locale.ROOT).endsWith(".schem")) importSchematic(job, finish);
            else importWorld(job, finish);
        } catch (RuntimeException e) {
            finish.accept(e.toString());
        }
    }

    private void info(Job job, String text) {
        plugin.getLogger().info(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(Msg.mm(text)));
        if (job.sender() != null && !(job.sender() instanceof org.bukkit.command.ConsoleCommandSender)) Msg.send(job.sender(), text);
    }

    // ── Welt-Ordner ──────────────────────────────────────────────

    private void importWorld(Job job, Consumer<String> finish) {
        String tpl = job.map().templateWorld();
        if (Bukkit.getWorld(tpl) != null) {
            finish.accept("Vorlage-Welt ist geladen (Setup offen?)");
            return;
        }
        Path dst = MapRegistry.dimensionFolder(tpl);
        String src = job.source();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String err = null;
            try {
                FileUtil.delete(dst.toFile());
                Files.createDirectories(dst);
                if (src.startsWith("worlds.zip:")) {
                    String prefix = src.substring("worlds.zip:".length()) + "/";
                    try (InputStream in = plugin.getResource("maps/worlds.zip")) {
                        if (in == null) throw new IOException("maps/worlds.zip fehlt im Jar");
                        if (FileUtil.unzip(in, prefix, dst) == 0) throw new IOException("Ordner " + prefix + " nicht in worlds.zip");
                    }
                } else {
                    File base = new File(plugin.maps().importDir(), src);
                    if (src.toLowerCase(Locale.ROOT).endsWith(".zip") && base.isFile()) {
                        Path tmp = Files.createTempDirectory("hs-import");
                        try (InputStream in = new FileInputStream(base)) {
                            FileUtil.unzip(in, "", tmp);
                        }
                        copyDimension(tmp, dst);
                        FileUtil.delete(tmp.toFile());
                    } else if (base.isDirectory()) copyDimension(base.toPath(), dst);
                    else throw new IOException("Nicht gefunden: plugins/HideAndSeek/import/" + src);
                }
            } catch (IOException e) {
                err = e.getMessage();
                FileUtil.delete(dst.toFile());
            }
            String error = err;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (error != null) finish.accept(error);
                else autoBlocks(job.map(), () -> finish.accept(null));
            });
        });
    }

    /** Sucht im Ordner die Dimension mit region/ (alt: ./region, neu: dimensions/minecraft/overworld/region, auch eine Ebene tiefer). */
    private static void copyDimension(Path root, Path dst) throws IOException {
        Path dim = findDimension(root, 0);
        if (dim == null) throw new IOException("Kein region-Ordner gefunden");
        for (String sub : new String[]{"region", "entities", "poi"}) {
            Path p = dim.resolve(sub);
            if (Files.isDirectory(p)) FileUtil.copyWorld(p, dst.resolve(sub));
        }
    }

    private static Path findDimension(Path dir, int depth) throws IOException {
        if (Files.isDirectory(dir.resolve("region"))) return dir;
        Path neu = dir.resolve("dimensions").resolve("minecraft").resolve("overworld");
        if (Files.isDirectory(neu.resolve("region"))) return neu;
        if (depth >= 2) return null;
        try (var s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                if (!Files.isDirectory(p) || p.getFileName().toString().startsWith("__MACOSX")) continue;
                Path found = findDimension(p, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Fehlt die Blockliste und ist die Grenze gesetzt: Vorlage kurz laden und zählen. */
    private void autoBlocks(GameMap m, Runnable done) {
        if (m.blocks().size() >= GameMap.MIN_BLOCKS || m.border() == null) {
            done.run();
            return;
        }
        World w = loadTemplate(m);
        if (w == null) {
            done.run();
            return;
        }
        BlockSuggest.scan(plugin, w, m.border(), list -> {
            m.blocks().clear();
            m.blocks().addAll(list);
            Bukkit.unloadWorld(w, false);
            done.run();
        });
    }

    public World loadTemplate(GameMap m) {
        World w = Bukkit.getWorld(m.templateWorld());
        if (w == null) w = new WorldCreator(m.templateWorld()).generator(new VoidGenerator()).createWorld();
        if (w != null) w.setAutoSave(false);
        return w;
    }

    // ── Schematic ────────────────────────────────────────────────

    private void importSchematic(Job job, Consumer<String> finish) {
        String tpl = job.map().templateWorld();
        if (Bukkit.getWorld(tpl) != null) {
            finish.accept("Vorlage-Welt ist geladen (Setup offen?)");
            return;
        }
        String src = job.source();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SchematicReader.Schematic schem;
            try (InputStream in = open(src)) {
                schem = SchematicReader.read(in);
            } catch (IOException e) {
                String msg = e.getMessage();
                Bukkit.getScheduler().runTask(plugin, () -> finish.accept(msg));
                return;
            }
            FileUtil.delete(MapRegistry.dimensionFolder(tpl).toFile());
            SchematicReader.Schematic s = schem;
            Bukkit.getScheduler().runTask(plugin, () -> paste(job.map(), s, finish));
        });
    }

    private InputStream open(String src) throws IOException {
        File f = new File(plugin.maps().importDir(), src);
        if (f.isFile()) return new FileInputStream(f);
        InputStream in = plugin.getResource("maps/" + src);
        if (in == null) throw new IOException("Nicht gefunden: plugins/HideAndSeek/import/" + src);
        return in;
    }

    private void paste(GameMap m, SchematicReader.Schematic s, Consumer<String> finish) {
        World w = new WorldCreator(m.templateWorld()).generator(new VoidGenerator()).createWorld();
        if (w == null) {
            finish.accept("Welt konnte nicht erstellt werden");
            return;
        }
        w.setAutoSave(false);
        int ox = -s.width() / 2, oz = -s.length() / 2;
        int oy = 64;
        if (oy + s.height() >= w.getMaxHeight()) oy = Math.max(w.getMinHeight(), w.getMaxHeight() - s.height() - 2);
        int baseY = oy;
        // Palette einmal umwandeln
        BlockData[] data = new BlockData[s.palette().length];
        Map<Material, Integer> counts = new EnumMap<>(Material.class);
        for (int i = 0; i < data.length; i++) data[i] = blockData(s.palette()[i]);
        for (int idx : s.blocks()) {
            BlockData d = data[idx];
            if (d != null && !d.getMaterial().isAir()) counts.merge(d.getMaterial(), 1, Integer::sum);
        }
        int total = s.blocks().length;
        int[] pos = {0};
        int[] task = {-1};
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long until = System.nanoTime() + 25_000_000L;
            while (pos[0] < total && System.nanoTime() < until) {
                for (int n = 0; n < 2048 && pos[0] < total; n++, pos[0]++) {
                    int i = pos[0];
                    BlockData d = data[s.blocks()[i]];
                    if (d == null || d.getMaterial().isAir()) continue;
                    int x = i % s.width(), z = (i / s.width()) % s.length(), y = i / (s.width() * s.length());
                    w.getBlockAt(ox + x, baseY + y, oz + z).setBlockData(d, false);
                }
            }
            if (pos[0] < total) return;
            Bukkit.getScheduler().cancelTask(task[0]);
            // Automatisch einrichten, was fehlt
            if (m.borderMin() == null || m.borderMax() == null) {
                m.borderMin(new int[]{ox - 1, baseY - 1, oz - 1});
                m.borderMax(new int[]{ox + s.width(), baseY + s.height() + 4, oz + s.length()});
            }
            if (m.hiderSpawn() == null || m.seekerSpawn() == null) {
                Loc.Point spawn = findSpawn(s, data, ox, baseY, oz);
                if (m.hiderSpawn() == null) m.hiderSpawn(spawn);
                if (m.seekerSpawn() == null) m.seekerSpawn(spawn);
            }
            if (m.blocks().size() < GameMap.MIN_BLOCKS) {
                m.blocks().clear();
                m.blocks().addAll(BlockSuggest.pick(counts));
            }
            w.save();
            Bukkit.unloadWorld(w, true);
            finish.accept(null);
        }, 1L, 1L).getTaskId();
    }

    private static BlockData blockData(String s) {
        try {
            return Bukkit.createBlockData(s);
        } catch (IllegalArgumentException e) {
            int i = s.indexOf('[');
            if (i > 0) {
                try {
                    return Bukkit.createBlockData(s.substring(0, i));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return null;
        }
    }

    /** Begehbare Stelle nahe der Mitte: von unten der erste feste Block mit zwei Luftblöcken darüber. */
    private static Loc.Point findSpawn(SchematicReader.Schematic s, BlockData[] data, int ox, int oy, int oz) {
        int cx = s.width() / 2, cz = s.length() / 2;
        int maxR = Math.max(s.width(), s.length()) / 2;
        for (int r = 0; r <= maxR; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = cx + dx, z = cz + dz;
                    if (x < 0 || z < 0 || x >= s.width() || z >= s.length()) continue;
                    for (int y = 0; y < s.height(); y++) {
                        if (!solid(s, data, x, y, z) || !air(s, data, x, y + 1, z) || !air(s, data, x, y + 2, z)) continue;
                        return new Loc.Point(ox + x + 0.5, oy + y + 1, oz + z + 0.5, 0f, 0f);
                    }
                }
            }
        }
        return new Loc.Point(ox + cx + 0.5, oy + s.height() + 1, oz + cz + 0.5, 0f, 0f);
    }

    private static boolean solid(SchematicReader.Schematic s, BlockData[] data, int x, int y, int z) {
        BlockData d = data[s.blocks()[s.index(x, y, z)]];
        return d != null && d.getMaterial().isSolid();
    }

    private static boolean air(SchematicReader.Schematic s, BlockData[] data, int x, int y, int z) {
        if (y >= s.height()) return true;
        BlockData d = data[s.blocks()[s.index(x, y, z)]];
        return d == null || d.getMaterial().isAir();
    }
}
