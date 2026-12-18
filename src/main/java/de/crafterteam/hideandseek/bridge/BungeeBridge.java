package de.crafterteam.hideandseek.bridge;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BungeeCord/Velocity und BungeeSystem:
 * <ul>
 *   <li>„Zur Lobby“ per BungeeCord-Connect auf network.lobby-server</li>
 *   <li>Kanal crafterteam:bungee: HELLO (Servername vom Proxy) → SERVER_INFO, CLANTAG für die Tab-Liste</li>
 * </ul>
 * Ban/Mute, Freunde und Party (folgt dem Leader) laufen komplett über den Proxy.
 */
public final class BungeeBridge implements PluginMessageListener {

    public static final String BUNGEE = "BungeeCord";
    public static final String CHANNEL = "crafterteam:bungee";

    private final HideAndSeek plugin;
    private final Map<UUID, String> clanTags = new ConcurrentHashMap<>();
    private volatile boolean proxy;

    public BungeeBridge(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public void start() {
        var m = plugin.getServer().getMessenger();
        m.registerOutgoingPluginChannel(plugin, BUNGEE);
        m.registerOutgoingPluginChannel(plugin, CHANNEL);
        m.registerIncomingPluginChannel(plugin, CHANNEL, this);
    }

    public boolean proxyDetected() {
        return proxy;
    }

    public String clanTag(UUID id) {
        return clanTags.get(id);
    }

    public void forget(UUID id) {
        clanTags.remove(id);
    }

    public boolean lobbyConfigured() {
        String s = plugin.getConfig().getString("network.lobby-server", "");
        return s != null && !s.isBlank();
    }

    /** Spieler auf den Lobby-Server schicken. @return false, wenn kein Lobby-Server eingetragen ist */
    public boolean toLobby(Player p) {
        if (!lobbyConfigured()) return false;
        String server = plugin.getConfig().getString("network.lobby-server");
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF("Connect");
            out.writeUTF(server);
            p.sendPluginMessage(plugin, BUNGEE, bytes.toByteArray());
            Msg.send(p, "<mut>Verbinde zur Lobby …");
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void send(Player via, String type, Writer w) {
        if (via == null || !via.isOnline()) return;
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF(type);
            w.write(out);
            via.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
        } catch (IOException e) {
            plugin.getLogger().warning("BungeeSystem-Nachricht fehlgeschlagen: " + e.getMessage());
        }
    }

    @FunctionalInterface
    private interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player carrier, byte @NotNull [] message) {
        if (!CHANNEL.equals(channel)) return;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String type = in.readUTF();
            switch (type) {
                case "HELLO" -> {
                    in.readInt();
                    in.readUTF();
                    if (in.available() > 0) in.readUTF();
                    String serverName = in.available() > 0 ? in.readUTF() : "";
                    if (!proxy) plugin.getLogger().info("BungeeSystem erkannt.");
                    proxy = true;
                    plugin.db().serverName(serverName);
                    boolean mysql = plugin.db().enabled();
                    var m = plugin.getConfig().getConfigurationSection("mysql");
                    String dbId = m == null ? "" : m.getString("host", "localhost") + ":" + m.getInt("port", 3306) + "/" + m.getString("database", "lobby");
                    send(carrier, "SERVER_INFO", out -> {
                        out.writeUTF("HideAndSeek");
                        out.writeUTF(plugin.getPluginMeta().getVersion());
                        out.writeBoolean(true);
                        out.writeUTF(mysql ? "mysql" : "aus (mysql.enabled: false)");
                        out.writeUTF(mysql ? dbId : "");
                        out.writeUTF(carrier.getUniqueId().toString());
                    });
                }
                case "CLANTAG" -> {
                    UUID uuid = UUID.fromString(in.readUTF());
                    String tag = in.readUTF();
                    if (tag.isEmpty()) clanTags.remove(uuid);
                    else clanTags.put(uuid, tag);
                    Player p = plugin.getServer().getPlayer(uuid);
                    if (p != null) plugin.ranks().applyTab(p);
                }
                default -> {
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            plugin.getLogger().fine("Ungültige BungeeSystem-Nachricht: " + e.getMessage());
        }
    }
}
