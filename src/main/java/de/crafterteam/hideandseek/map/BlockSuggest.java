package de.crafterteam.hideandseek.map;

import org.bukkit.Bukkit;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Blockliste vorschlagen: nur Blöcke, die mehrfach auf der Map vorkommen (wichtigstes Balancing-Werkzeug).
 * Bis zu 3 Deko-Blöcke (Fass, Laterne, Amboss …), dann volle Blöcke nach Häufigkeit; Untergrund (Stein, Erde …) nur als Lückenfüller.
 */
public final class BlockSuggest {

    public static final int MIN_COUNT = 6;
    private static final Set<Material> DECOR = set("BARREL", "LANTERN", "SOUL_LANTERN", "FLOWER_POT", "CAULDRON", "ANVIL", "CHIPPED_ANVIL",
            "DAMAGED_ANVIL", "COMPOSTER", "BREWING_STAND", "GRINDSTONE", "LECTERN", "STONECUTTER", "HOPPER", "BEEHIVE", "BEE_NEST",
            "CAMPFIRE", "SOUL_CAMPFIRE", "PUMPKIN", "CARVED_PUMPKIN", "JACK_O_LANTERN", "MELON", "HAY_BLOCK", "SCAFFOLDING", "TARGET",
            "ENCHANTING_TABLE", "CRAFTING_TABLE", "SMITHING_TABLE", "CARTOGRAPHY_TABLE", "FLETCHING_TABLE", "LOOM", "BOOKSHELF",
            "CHISELED_BOOKSHELF", "SMOKER", "FURNACE", "BLAST_FURNACE", "DRIED_KELP_BLOCK", "SEA_LANTERN", "GLOWSTONE", "SPONGE",
            "MOSS_BLOCK", "AZALEA", "FLOWERING_AZALEA", "IRON_BLOCK", "GOLD_BLOCK", "COAL_BLOCK", "NOTE_BLOCK", "JUKEBOX", "TNT",
            "CRAFTER");
    private static final Set<Material> BORING = set("STONE", "DIRT", "GRASS_BLOCK", "DEEPSLATE", "COARSE_DIRT", "ROOTED_DIRT", "PODZOL",
            "GRAVEL", "SAND", "RED_SAND", "NETHERRACK", "END_STONE", "MUD", "CLAY", "TUFF", "ANDESITE", "DIORITE", "GRANITE", "COBBLED_DEEPSLATE",
            "FARMLAND", "DIRT_PATH", "SANDSTONE");
    private static final Set<Material> NEVER = set("BEDROCK", "BARRIER", "LIGHT", "STRUCTURE_VOID", "STRUCTURE_BLOCK", "JIGSAW", "SPAWNER",
            "TRIAL_SPAWNER", "VAULT", "REINFORCED_DEEPSLATE", "BELL", "CONDUIT", "DECORATED_POT", "END_PORTAL_FRAME", "BUDDING_AMETHYST",
            "MOVING_PISTON", "PISTON_HEAD", "TRIPWIRE", "FIRE", "SOUL_FIRE", "SCULK_SHRIEKER", "SCULK_SENSOR", "CALIBRATED_SCULK_SENSOR",
            "CREAKING_HEART");

    private BlockSuggest() {
    }

    private static Set<Material> set(String... names) {
        Set<Material> s = EnumSet.noneOf(Material.class);
        for (String n : names) {
            Material m = Material.matchMaterial(n);
            if (m != null) s.add(m);
        }
        return s;
    }

    /** Darf ein Hider dieser Block sein? (Block-Entities wie Truhen/Schilder rendern als BlockDisplay nicht.) */
    @SuppressWarnings("deprecation")
    public static boolean allowed(Material m) {
        if (m == null || !m.isBlock() || m.isAir() || NEVER.contains(m)) return false;
        String n = m.name();
        if (n.endsWith("_SIGN") || n.endsWith("_BED") || n.endsWith("_BANNER") || n.endsWith("_HEAD") || n.endsWith("_SKULL")
                || n.contains("SHULKER_BOX") || n.endsWith("CHEST") || n.endsWith("_DOOR") || n.startsWith("TALL_")
                || n.contains("COMMAND_BLOCK") || n.endsWith("PORTAL") || n.equals("WATER") || n.equals("LAVA")
                || n.endsWith("_COPPER_GOLEM_STATUE") || n.contains("INFESTED")) return false;
        return m.isOccluding() || DECOR.contains(m) || n.endsWith("_LEAVES");
    }

    /** Aus Häufigkeiten die Blockliste bauen. */
    @SuppressWarnings("deprecation")
    public static List<Material> pick(Map<Material, Integer> counts) {
        List<Map.Entry<Material, Integer>> l = new ArrayList<>();
        for (Map.Entry<Material, Integer> e : counts.entrySet())
            if (e.getValue() >= MIN_COUNT && allowed(e.getKey())) l.add(e);
        l.sort(Map.Entry.<Material, Integer>comparingByValue(Comparator.reverseOrder()));
        List<Material> out = new ArrayList<>();
        for (Map.Entry<Material, Integer> e : l) {
            if (out.size() >= 3) break;
            if (DECOR.contains(e.getKey()) && !e.getKey().isOccluding()) out.add(e.getKey());
        }
        for (Map.Entry<Material, Integer> e : l) {
            if (out.size() >= 8) break;
            if (!out.contains(e.getKey()) && !BORING.contains(e.getKey())) out.add(e.getKey());
        }
        for (Map.Entry<Material, Integer> e : l) {
            if (out.size() >= 6) break;
            if (!out.contains(e.getKey())) out.add(e.getKey());
        }
        return out;
    }

    /** Welt im Bereich zählen (Chunk-Snapshots, Auswertung asynchron). done läuft auf dem Hauptthread. */
    public static void scan(Plugin plugin, World w, BoundingBox box, Consumer<List<Material>> done) {
        int minX = (int) Math.floor(box.getMinX()), maxX = (int) Math.ceil(box.getMaxX()) - 1;
        int minY = Math.max(w.getMinHeight(), (int) Math.floor(box.getMinY())), maxY = Math.min(w.getMaxHeight() - 1, (int) Math.ceil(box.getMaxY()) - 1);
        int minZ = (int) Math.floor(box.getMinZ()), maxZ = (int) Math.ceil(box.getMaxZ()) - 1;
        List<ChunkSnapshot> snaps = new ArrayList<>();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++)
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++)
                snaps.add(w.getChunkAt(cx, cz).getChunkSnapshot(false, false, false));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Map<Material, Integer> counts = new EnumMap<>(Material.class);
            for (ChunkSnapshot s : snaps) {
                int bx = s.getX() << 4, bz = s.getZ() << 4;
                for (int x = 0; x < 16; x++) {
                    int wx = bx + x;
                    if (wx < minX || wx > maxX) continue;
                    for (int z = 0; z < 16; z++) {
                        int wz = bz + z;
                        if (wz < minZ || wz > maxZ) continue;
                        for (int y = minY; y <= maxY; y++) {
                            Material m = s.getBlockType(x, y, z);
                            if (!m.isAir()) counts.merge(m, 1, Integer::sum);
                        }
                    }
                }
            }
            List<Material> out = pick(counts);
            Bukkit.getScheduler().runTask(plugin, () -> done.accept(out));
        });
    }
}
