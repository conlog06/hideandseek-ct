package de.crafterteam.hideandseek.pack;

import com.sun.net.httpserver.HttpServer;
import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Msg;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Eigenes HideAndSeek-Resourcepack (Icons für Fähigkeiten & Menüs, Waffenskins, Taunt-Sounds, Spiel-Sounds).
 * Steckt im Plugin, ausgeliefert über einen eingebauten Mini-Webserver oder eine eigene URL.
 * Wer das Pack nicht hat, bekommt Vanilla-Items und Vanilla-Sounds – nie fehlende Texturen.
 */
public final class ResourcePack implements Listener {

    public static final String NS = "hideandseek";
    private static final UUID PACK_ID = UUID.fromString("4a1d5eec-0b10-4c4b-9a1d-5eec0b104c4b");

    private final HideAndSeek plugin;
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
    private byte[] data;
    private String sha1, url;
    private HttpServer server;

    public ResourcePack(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public boolean active() {
        return url != null;
    }

    public String url() {
        return url;
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("resource-pack.enabled", true)) return;
        try (InputStream in = plugin.getResource("hideandseek-pack.zip")) {
            if (in == null) {
                plugin.getLogger().warning("Resourcepack fehlt im Plugin.");
                return;
            }
            data = in.readAllBytes();
            sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
        } catch (Exception e) {
            plugin.getLogger().warning("Resourcepack konnte nicht gelesen werden: " + e.getMessage());
            return;
        }
        String external = plugin.getConfig().getString("resource-pack.url", "");
        if (external != null && !external.isBlank()) {
            url = external;
            String h = plugin.getConfig().getString("resource-pack.sha1", "");
            if (h != null && !h.isBlank()) sha1 = h;
            plugin.getLogger().info("Resourcepack über externe URL: " + url);
            return;
        }
        String host = plugin.getConfig().getString("resource-pack.host.public-address", "");
        if (host == null || host.isBlank()) host = Bukkit.getIp();
        if (host == null || host.isBlank()) {
            plugin.getLogger().warning("Resourcepack: resource-pack.host.public-address setzen (IP oder Domain des Servers) – sonst kein Pack.");
            return;
        }
        int port = plugin.getConfig().getInt("resource-pack.host.port", 8167);
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            String path = "/hideandseek-" + sha1.substring(0, 12) + ".zip";
            server.createContext(path, ex -> {
                ex.getResponseHeaders().add("Content-Type", "application/zip");
                ex.sendResponseHeaders(200, data.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(data);
                }
            });
            server.setExecutor(Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "HideAndSeek-Pack");
                t.setDaemon(true);
                return t;
            }));
            server.start();
            url = "http://" + host + ":" + port + path;
            plugin.getLogger().info("Resourcepack wird ausgeliefert: " + url);
        } catch (IOException e) {
            plugin.getLogger().warning("Resourcepack-Webserver auf Port " + port + " nicht möglich: " + e.getMessage());
        }
    }

    public void stop() {
        if (server != null) server.stop(0);
    }

    public void send(Player p) {
        // gemeinsamer Server: das Turnier-Plugin liefert ein Paket für alle Spielmodi aus
        if (url == null || de.crafterteam.hideandseek.bridge.TurnierHook.sharedPack()) return;
        try {
            ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), sha1);
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                    .packs(info)
                    .required(plugin.getConfig().getBoolean("resource-pack.required", false))
                    .prompt(Msg.mm(plugin.getConfig().getString("resource-pack.prompt",
                            "<aqua>HideAndSeek-Pack <gray>– eigene Icons, Waffenskins und Taunt-Sounds")))
                    .build());
        } catch (RuntimeException e) {
            plugin.getLogger().warning("Resourcepack konnte nicht gesendet werden: " + e.getMessage());
        }
    }

    public boolean loaded(Player p) {
        return loaded.contains(p.getUniqueId()) || de.crafterteam.hideandseek.bridge.TurnierHook.sharedPack(p);
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        if (!PACK_ID.equals(e.getID())) return;
        Player p = e.getPlayer();
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> {
                loaded.add(p.getUniqueId());
                apply(p);
            }
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> {
                loaded.remove(p.getUniqueId());
                apply(p);
            }
            default -> {
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        loaded.remove(e.getPlayer().getUniqueId());
    }

    // ── Items ────────────────────────────────────────────────────

    /** Item-Modelle im Inventar je nach Pack-Status setzen/entfernen. */
    public void apply(Player p) {
        apply(p, p.getInventory());
    }

    public void apply(Player p, Inventory inv) {
        boolean on = loaded(p);
        for (ItemStack it : inv.getContents()) {
            String model = Items.model(it);
            if (model == null) continue;
            it.editMeta(m -> m.setItemModel(on ? new NamespacedKey(NS, model) : null));
        }
    }

    // ── Sounds ───────────────────────────────────────────────────

    /** Eigener Sound für Spieler mit Pack, Vanilla-Ersatz für alle anderen (Umkreis 40 Blöcke). */
    public void play(Location at, String key, Sound fallback, float volume, float pitch) {
        for (Player p : at.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(at) > 1600) continue;
            playTo(p, at, key, fallback, volume, pitch);
        }
    }

    public void playTo(Player p, Location at, String key, Sound fallback, float volume, float pitch) {
        if (loaded(p)) p.playSound(at, NS + ":" + key, volume, pitch);
        else if (fallback != null) p.playSound(at, fallback, volume, pitch);
    }
}
