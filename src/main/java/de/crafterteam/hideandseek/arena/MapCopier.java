package de.crafterteam.hideandseek.arena;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.map.GameMap;
import de.crafterteam.hideandseek.map.MapRegistry;
import de.crafterteam.hideandseek.map.VoidGenerator;
import de.crafterteam.hideandseek.util.FileUtil;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Jede Runde auf einer frischen Kopie der Map: kopieren (asynchron) → laden → nach der Runde entladen und löschen. */
public final class MapCopier {

    public static final String PREFIX = "hs_arena";

    private MapCopier() {
    }

    public static void prepare(HideAndSeek plugin, GameMap map, String worldName, Consumer<World> done) {
        Path src = MapRegistry.existingFolder(map.templateWorld());
        if (src == null) {
            plugin.getLogger().warning("Vorlage fehlt für Map " + map.id() + " (" + map.templateWorld() + ")");
            done.accept(null);
            return;
        }
        Path dst = MapRegistry.dimensionFolder(worldName);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok = true;
            try {
                FileUtil.delete(dst.toFile());
                FileUtil.copyWorld(src, dst);
            } catch (IOException e) {
                plugin.getLogger().warning("Map " + map.id() + " konnte nicht kopiert werden: " + e.getMessage());
                ok = false;
            }
            boolean copied = ok;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!copied || !plugin.isEnabled()) {
                    done.accept(null);
                    return;
                }
                World w = new WorldCreator(worldName).generator(new VoidGenerator()).createWorld();
                if (w == null) {
                    done.accept(null);
                    return;
                }
                rules(w, map);
                done.accept(w);
            });
        });
    }

    private static void rules(World w, GameMap map) {
        w.setAutoSave(false);
        w.setGameRule(GameRules.ADVANCE_TIME, false);
        w.setGameRule(GameRules.ADVANCE_WEATHER, false);
        w.setGameRule(GameRules.SPAWN_MOBS, false);
        w.setGameRule(GameRules.SPAWN_MONSTERS, false);
        w.setGameRule(GameRules.SPAWN_PHANTOMS, false);
        w.setGameRule(GameRules.SPAWN_PATROLS, false);
        w.setGameRule(GameRules.SPAWN_WANDERING_TRADERS, false);
        w.setGameRule(GameRules.RAIDS, false);
        w.setGameRule(GameRules.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
        w.setGameRule(GameRules.BLOCK_DROPS, false);
        w.setGameRule(GameRules.ENTITY_DROPS, false);
        w.setGameRule(GameRules.SPREAD_VINES, false);
        w.setGameRule(GameRules.SHOW_ADVANCEMENT_MESSAGES, false);
        w.setDifficulty(Difficulty.PEACEFUL);
        w.setTime(map.time());
        w.setStorm(false);
        w.setThundering(false);
    }

    public static void discard(HideAndSeek plugin, World w) {
        if (w == null) return;
        Location fallback = plugin.arenas().waitingLobby();
        for (Player p : w.getPlayers()) p.teleport(fallback);
        File folder = w.getWorldFolder();
        if (!Bukkit.unloadWorld(w, false)) {
            plugin.getLogger().warning("Welt " + w.getName() + " konnte nicht entladen werden.");
            return;
        }
        if (!plugin.isEnabled()) FileUtil.delete(folder);
        else Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> FileUtil.delete(folder));
    }

    /** Übrig gebliebene Arena-Welten (Absturz) beim Start löschen. */
    public static void cleanup(HideAndSeek plugin) {
        File[] dims = Bukkit.getServer().getLevelDirectory().resolve("dimensions").resolve("minecraft").toFile()
                .listFiles(f -> f.isDirectory() && f.getName().startsWith(PREFIX));
        File[] legacy = Bukkit.getWorldContainer().listFiles(f -> f.isDirectory() && f.getName().startsWith(PREFIX));
        for (File[] list : new File[][]{dims, legacy}) {
            if (list == null) continue;
            for (File d : list) {
                if (Bukkit.getWorld(d.getName()) != null) continue;
                plugin.getLogger().info("Lösche alte Arena-Welt " + d.getName());
                FileUtil.delete(d);
            }
        }
    }
}
