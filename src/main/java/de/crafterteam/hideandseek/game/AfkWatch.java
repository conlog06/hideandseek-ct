package de.crafterteam.hideandseek.game;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.util.Msg;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AFK-Erkennung: Bewegung, Umschauen, Chat, Klicks zählen als aktiv.
 * Zu lange inaktiv → raus aus der Arena (Wartebereich/Seeker schneller, Hider dürfen länger stillhalten).
 */
public final class AfkWatch implements Listener {

    private final HideAndSeek plugin;
    private final Map<UUID, Long> active = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> warned = new ConcurrentHashMap<>();

    public AfkWatch(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::check, 100L, 100L);
    }

    private void touch(Player p) {
        active.put(p.getUniqueId(), System.currentTimeMillis());
        warned.remove(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMove(PlayerMoveEvent e) {
        var f = e.getFrom();
        var t = e.getTo();
        if (f.getYaw() != t.getYaw() || f.getPitch() != t.getPitch() || f.distanceSquared(t) > 0.0001) touch(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChat(AsyncChatEvent e) {
        touch(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        touch(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p) touch(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        active.remove(e.getPlayer().getUniqueId());
        warned.remove(e.getPlayer().getUniqueId());
    }

    private void check() {
        if (!plugin.getConfig().getBoolean("afk.enabled", true)) return;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("hideandseek.afk.bypass")) continue;
            Arena a = plugin.arenas().arena(p);
            if (a == null) continue;
            long since = now - active.computeIfAbsent(p.getUniqueId(), k -> now);
            GamePlayer gp = a.gp(p.getUniqueId());
            int limit;
            if (a.state().joinable()) limit = plugin.getConfig().getInt("afk.waiting-seconds", 180);
            else if (a.state().running() && gp != null && gp.seeker()) limit = plugin.getConfig().getInt("afk.seeker-seconds", 90);
            else if (a.state().running() && gp != null && gp.hider()) limit = plugin.getConfig().getInt("afk.hider-seconds", 240);
            else continue;
            if (limit <= 0) continue;
            long ms = limit * 1000L;
            if (since >= ms) {
                active.put(p.getUniqueId(), now);
                warned.remove(p.getUniqueId());
                plugin.arenas().leaveToHub(p);
                Msg.send(p, "<bad>Du warst zu lange AFK und wurdest aus der Runde genommen. <mut>Klicke auf <ok>Nochmal<mut>, wenn du wieder da bist.");
            } else if (since >= ms - 15_000 && warned.putIfAbsent(p.getUniqueId(), true) == null) {
                Msg.send(p, "<acc>Bist du noch da? <mut>Beweg dich, sonst fliegst du in 15 s aus der Runde.");
                p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.6f);
            }
        }
    }
}
