package de.crafterteam.hideandseek.map;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Loc;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * /hs setup &lt;map&gt;: Vorlage-Welt laden und mit Werkzeugen einrichten –
 * Hider-Spawn, Seeker-Käfig, Grenze (Ecke 1/2), Blockliste per Rechtsklick auf Blöcke, Vorschlag, Fertig.
 */
public final class SetupWizard implements Listener {

    private record Session(GameMap map, ItemStack[] inventory, GameMode mode, Location back) {
    }

    private final HideAndSeek plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public SetupWizard(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public boolean active(Player p) {
        return sessions.containsKey(p.getUniqueId());
    }

    public boolean editing(GameMap m) {
        for (Session s : sessions.values()) if (s.map().id().equals(m.id())) return true;
        return false;
    }

    public void start(Player p, GameMap m) {
        if (active(p)) {
            Msg.send(p, "<bad>Du richtest schon eine Map ein – erst mit dem Smaragd speichern.");
            return;
        }
        if (plugin.importer().busy(m.id())) {
            Msg.send(p, "<bad>Die Map wird gerade importiert.");
            return;
        }
        World w = Bukkit.getWorld(m.templateWorld());
        if (w == null) w = new WorldCreator(m.templateWorld()).generator(new VoidGenerator()).createWorld();
        if (w == null) {
            Msg.send(p, "<bad>Vorlage-Welt konnte nicht geladen werden.");
            return;
        }
        if (!MapRegistry.templateExists(m) && w.getBlockAt(0, 64, 0).isEmpty()) w.getBlockAt(0, 64, 0).setType(Material.GLASS);
        sessions.put(p.getUniqueId(), new Session(m, p.getInventory().getContents(), p.getGameMode(), p.getLocation()));
        if (plugin.arenas().arena(p) != null) plugin.arenas().leaveToHub(p);
        p.getInventory().clear();
        p.setGameMode(GameMode.CREATIVE);
        give(p);
        Location to = m.hiderSpawn() != null ? m.hiderSpawn().in(w) : new Location(w, 0.5, 65, 0.5);
        p.teleport(to);
        Msg.send(p, "<ok>Setup für <txt>" + Msg.esc(m.name()) + "<ok>. <mut>Werkzeuge in der Hotbar, Smaragd = speichern.");
        status(p, m);
    }

    private void give(Player p) {
        var inv = p.getInventory();
        inv.setItem(0, Items.make(Material.LIME_DYE, "setup:hider", "<hid><b>Hider-Spawn", "<mut>Rechtsklick: hier setzen"));
        inv.setItem(1, Items.make(Material.ORANGE_DYE, "setup:seeker", "<see><b>Seeker-Käfig", "<mut>Rechtsklick: hier setzen",
                "<dim>Seeker warten dort blind, bis die Suche beginnt"));
        inv.setItem(2, Items.make(Material.BLAZE_ROD, "setup:border", "<acc><b>Grenze", "<mut>Linksklick Block: Ecke 1", "<mut>Rechtsklick Block: Ecke 2"));
        inv.setItem(3, Items.make(Material.STICK, "setup:block", "<pri><b>Blockliste", "<mut>Rechtsklick auf Block: hinzufügen/entfernen",
                "<dim>Nur Blöcke, die mehrfach auf der Map vorkommen"));
        inv.setItem(4, Items.make(Material.NETHER_STAR, "setup:suggest", "<pri><b>Blockliste vorschlagen", "<mut>Zählt alle Blöcke in der Grenze"));
        inv.setItem(5, Items.make(Material.ENDER_PEARL, "setup:release", "<see><b>Seeker-Start (optional)",
                "<mut>Rechtsklick: hier setzen · Schleichen + Rechtsklick: entfernen",
                "<dim>Nur nötig, wenn der Käfig ein geschlossener Raum ist"));
        inv.setItem(6, Items.make(Material.BOOK, "setup:info", "<acc><b>Status", "<mut>Was fehlt noch?"));
        inv.setItem(8, Items.make(Material.EMERALD, "setup:done", "<ok><b>Speichern & beenden"));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Session s = sessions.get(p.getUniqueId());
        if (s == null || e.getHand() != EquipmentSlot.HAND) return;
        String tag = Items.tag(e.getItem());
        if (tag == null || !tag.startsWith("setup:")) return;
        e.setCancelled(true);
        GameMap m = s.map();
        Action a = e.getAction();
        boolean right = a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK;
        Block b = e.getClickedBlock();
        switch (tag) {
            case "setup:hider" -> {
                if (!right) return;
                m.hiderSpawn(Loc.of(p.getLocation()));
                done(p, "Hider-Spawn gesetzt");
            }
            case "setup:seeker" -> {
                if (!right) return;
                m.seekerSpawn(Loc.of(p.getLocation()));
                done(p, "Seeker-Käfig gesetzt");
            }
            case "setup:release" -> {
                if (!right) return;
                m.seekerRelease(p.isSneaking() ? null : Loc.of(p.getLocation()));
                done(p, p.isSneaking() ? "Seeker-Start entfernt (Seeker laufen aus dem Käfig)" : "Seeker-Start gesetzt");
            }
            case "setup:border" -> {
                if (b == null) return;
                int[] pos = {b.getX(), b.getY(), b.getZ()};
                if (right) m.borderMax(pos);
                else m.borderMin(pos);
                done(p, "Ecke " + (right ? 2 : 1) + " gesetzt: " + Loc.block(pos[0], pos[1], pos[2]));
                outline(p, m);
            }
            case "setup:block" -> {
                if (!right || b == null) return;
                Material mat = b.getType();
                if (m.blocks().remove(mat)) done(p, Msg.pretty(mat) + " entfernt");
                else if (!BlockSuggest.allowed(mat)) Msg.send(p, "<bad>" + Msg.pretty(mat) + " geht nicht <dim>(Block-Entity/Spezialblock)");
                else if (m.blocks().size() >= GameMap.MAX_BLOCKS) Msg.send(p, "<bad>Maximal " + GameMap.MAX_BLOCKS + " Blöcke.");
                else {
                    int count = count(p.getWorld(), m.border(), mat);
                    m.blocks().add(mat);
                    done(p, Msg.pretty(mat) + " hinzugefügt" + (count >= 0 ? " (" + count + "× in der Grenze)" : ""));
                    if (count >= 0 && count < BlockSuggest.MIN_COUNT) Msg.send(p, "<acc>Tipp: <mut>Blöcke, die nur selten vorkommen, sind leicht zu finden.");
                }
                Msg.send(p, "<mut>Blockliste: <txt>" + m.blocks().stream().map(Msg::pretty).collect(Collectors.joining(", ")));
            }
            case "setup:suggest" -> {
                if (!right) return;
                BoundingBox box = m.border();
                if (box == null) {
                    Msg.send(p, "<bad>Erst die Grenze setzen.");
                    return;
                }
                Msg.send(p, "<mut>Zähle Blöcke …");
                BlockSuggest.scan(plugin, p.getWorld(), box, list -> {
                    if (!active(p)) return;
                    m.blocks().clear();
                    m.blocks().addAll(list);
                    done(p, "Blockliste: " + list.stream().map(Msg::pretty).collect(Collectors.joining(", ")));
                });
            }
            case "setup:info" -> {
                if (right) status(p, m);
            }
            case "setup:done" -> {
                if (right) finish(p, true);
            }
            default -> {
            }
        }
    }

    private int count(World w, BoundingBox box, Material mat) {
        if (box == null || box.getVolume() > 2_000_000) return -1;
        int n = 0;
        for (int x = (int) box.getMinX(); x < box.getMaxX(); x++)
            for (int y = (int) box.getMinY(); y < box.getMaxY(); y++)
                for (int z = (int) box.getMinZ(); z < box.getMaxZ(); z++)
                    if (w.getBlockAt(x, y, z).getType() == mat) n++;
        return n;
    }

    private void outline(Player p, GameMap m) {
        BoundingBox box = m.border();
        if (box == null) return;
        double y = Math.max(box.getMinY(), Math.min(box.getMaxY(), p.getLocation().getY() + 1));
        for (double x = box.getMinX(); x <= box.getMaxX(); x += 1) {
            p.spawnParticle(Particle.HAPPY_VILLAGER, x, y, box.getMinZ(), 1, 0, 0, 0, 0);
            p.spawnParticle(Particle.HAPPY_VILLAGER, x, y, box.getMaxZ(), 1, 0, 0, 0, 0);
        }
        for (double z = box.getMinZ(); z <= box.getMaxZ(); z += 1) {
            p.spawnParticle(Particle.HAPPY_VILLAGER, box.getMinX(), y, z, 1, 0, 0, 0, 0);
            p.spawnParticle(Particle.HAPPY_VILLAGER, box.getMaxX(), y, z, 1, 0, 0, 0, 0);
        }
    }

    private void done(Player p, String text) {
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
        Msg.send(p, "<ok>✔ <mut>" + Msg.esc(text));
        Session s = sessions.get(p.getUniqueId());
        if (s != null) save(s.map());
    }

    private void save(GameMap m) {
        try {
            m.save();
        } catch (IOException e) {
            plugin.getLogger().warning("Map speichern: " + e.getMessage());
        }
    }

    public void status(Player p, GameMap m) {
        List<String> miss = m.missing();
        Msg.send(p, "<txt><b>" + Msg.esc(m.name()) + "</b> <dim>(" + m.id() + ")");
        Msg.send(p, "<mut>Hider-Spawn: " + (m.hiderSpawn() == null ? "<bad>fehlt" : "<ok>✔")
                + " <dim>· <mut>Seeker-Käfig: " + (m.seekerSpawn() == null ? "<bad>fehlt" : "<ok>✔")
                + " <dim>· <mut>Grenze: " + (m.border() == null ? "<bad>fehlt" : "<ok>✔"));
        Msg.send(p, "<mut>Blöcke (" + m.blocks().size() + "): <txt>" + m.blocks().stream().map(Msg::pretty).collect(Collectors.joining(", ")));
        Msg.send(p, miss.isEmpty() ? "<ok>Spielbar!" : "<acc>Fehlt: <txt>" + String.join(", ", miss));
    }

    /** Speichern, Vorlage-Welt sichern und entladen, Inventar zurück. */
    public void finish(Player p, boolean message) {
        Session s = sessions.remove(p.getUniqueId());
        if (s == null) return;
        save(s.map());
        p.getInventory().clear();
        p.getInventory().setContents(s.inventory());
        p.setGameMode(s.mode());
        Location back = s.back() != null && s.back().getWorld() != null && !s.back().getWorld().getName().equals(s.map().templateWorld())
                ? s.back() : plugin.arenas().waitingLobby();
        p.teleport(back);
        if (!editing(s.map())) {
            World w = Bukkit.getWorld(s.map().templateWorld());
            if (w != null) {
                for (Player o : w.getPlayers()) o.teleport(plugin.arenas().waitingLobby());
                w.save();
                Bukkit.unloadWorld(w, true);
            }
        }
        if (message) {
            List<String> miss = s.map().missing();
            Msg.send(p, miss.isEmpty() ? "<ok>Gespeichert – <txt>" + Msg.esc(s.map().name()) + "<ok> ist spielbar."
                    : "<acc>Gespeichert. Fehlt noch: <txt>" + String.join(", ", miss));
        }
    }

    public void finishAll() {
        for (UUID id : List.copyOf(sessions.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) finish(p, false);
        }
        sessions.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (active(e.getPlayer())) finish(e.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (active(e.getPlayer()) && Items.tag(e.getItemDrop().getItemStack()) != null) e.setCancelled(true);
    }
}
