package de.crafterteam.hideandseek.game;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.arena.ArenaState;
import de.crafterteam.hideandseek.arena.MapCopier;
import de.crafterteam.hideandseek.disguise.BlockMenu;
import de.crafterteam.hideandseek.disguise.Disguise;
import de.crafterteam.hideandseek.util.Gui;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Msg;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;


/** Alle Spiel-Events: Hotbar-Items, Treffer, Schutz der Maps, Chat pro Arena, Join/Quit. */
public final class GameListener implements Listener {

    private final HideAndSeek plugin;

    public GameListener(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    /**
     * Gemeinsamer Server mit dem Turnier-Plugin: Spieler, die nicht in einer HideAndSeek-Arena sind,
     * gehören anderen Spielmodi – dort greift HideAndSeek nicht ein.
     */
    private boolean foreign(Player p) {
        return de.crafterteam.hideandseek.bridge.TurnierHook.shared() && !plugin.setup().active(p) && plugin.arenas().arena(p) == null && !arenaWorld(p.getWorld());
    }

    private boolean setup(Player p) {
        return plugin.setup().active(p);
    }

    /** Darf hier gebaut werden? Nur Admins im Kreativmodus außerhalb von Arenen und Arena-Welten. */
    private boolean mayBuild(Player p) {
        if (setup(p) || foreign(p)) return true;
        if (plugin.arenas().arena(p) != null) return false;
        return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("hideandseek.admin") && !arenaWorld(p.getWorld());
    }

    private static boolean arenaWorld(World w) {
        return w.getName().startsWith(MapCopier.PREFIX);
    }

    // ── Join / Quit ──────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        boolean shared = de.crafterteam.hideandseek.bridge.TurnierHook.shared();
        if (!shared) e.joinMessage(null);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) plugin.tab().update(p);
        }, 20L);
        plugin.db().onJoin(p);
        plugin.data().load(p);
        if (!shared) plugin.pack().send(p);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) plugin.arenas().onJoin(p);
        }, 2L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!de.crafterteam.hideandseek.bridge.TurnierHook.shared()) e.quitMessage(null);
        plugin.arenas().onQuit(p);
        plugin.db().onQuit(p);
        plugin.data().unload(p);
        plugin.bungee().forget(p.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> Visibility.refresh(plugin));
    }

    // ── Items & Klicks ───────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (setup(p) || foreign(p)) return;
        Action a = e.getAction();
        Block b = e.getClickedBlock();
        if (a == Action.PHYSICAL) {
            if (b != null && b.getType() == Material.FARMLAND && !mayBuild(p)) e.setCancelled(true);
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND) {
            if (plugin.arenas().arena(p) != null) e.setCancelled(true);
            return;
        }
        Arena arena = plugin.arenas().arena(p);
        boolean left = a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK;
        if (left) {
            // Treffer laufen über onSwing (Armschwung) – funktioniert auch im Abenteuermodus
            if (arena != null && arena.state().running()) e.setCancelled(true);
            return;
        }
        String tag = Items.tag(e.getItem());
        if (tag != null) {
            e.setCancelled(true);
            item(p, arena, tag);
            return;
        }
        if (a == Action.RIGHT_CLICK_BLOCK && b != null && !mayBuild(p)) {
            if (arena != null && b.getType().name().endsWith("_BUTTON")) {
                arena.button(p, b);
                return;
            }
            if (b.getState(false) instanceof Container || b.getType().name().endsWith("_BED") || b.getType() == Material.RESPAWN_ANCHOR)
                e.setCancelled(true);
        }
    }

    private void item(Player p, Arena arena, String tag) {
        de.crafterteam.hideandseek.ability.Ability ab = de.crafterteam.hideandseek.ability.Ability.byTag(tag);
        if (ab != null) {
            if (arena != null) arena.ability(p, ab);
            return;
        }
        switch (tag) {
            case "vote" -> {
                if (arena != null) arena.openVote(p);
            }
            case "mapvote" -> {
                if (arena != null) arena.openMapVote(p);
            }
            case "role" -> {
                if (arena != null) arena.openRolePass(p);
            }
            case "blockpick" -> {
                if (arena != null && arena.map() != null && p.hasPermission("hideandseek.pass.block")) BlockMenu.open(arena, p);
            }
            case "quick" -> {
                if (arena != null) arena.quickStart(p);
            }
            case "profile", "stats" -> de.crafterteam.hideandseek.progression.ProfileMenu.open(plugin, p);
            case "shop" -> plugin.cosmetics().openShop(p);
            case "leave", "lobby" -> plugin.arenas().toLobby(p);
            case "again" -> plugin.arenas().quickJoin(p, null);
            case "blocks" -> {
                if (arena == null) return;
                if (arena.state() == ArenaState.HIDING) BlockMenu.open(arena, p);
                else Msg.send(p, "<bad>Den Block kannst du nur in der Versteckphase wählen.");
            }
            default -> {
            }
        }
    }

    /** Angriff auf eine Interaction (Trefferfläche) oder andere Entities. */
    @EventHandler(priority = EventPriority.LOW)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        Player p = e.getPlayer();
        if (setup(p) || foreign(p)) return;
        Arena arena = plugin.arenas().arena(p);
        Entity target = e.getAttacked();
        if (arena == null) {
            if (target instanceof Interaction || target instanceof BlockDisplay || !mayBuild(p) && !(target instanceof Player)) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        Disguise d = arena.disguises().byEntity(target);
        if (d != null) arena.swing(p, d, null);
        else if (arena.state() == ArenaState.SEEKING) arena.swing(p, null, null);
    }

    /** Jeder Armschwung eines Seekers: Raytrace auf Hider-Blöcke, sonst Fehlschlag auf echten Block (nur mit Schwert). */
    @EventHandler(priority = EventPriority.LOW)
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = e.getPlayer();
        Arena arena = plugin.arenas().arena(p);
        if (arena == null || arena.state() != ArenaState.SEEKING) return;
        GamePlayer gp = arena.gp(p.getUniqueId());
        if (gp == null || !gp.seeker()) return;
        boolean sword = "sword".equals(Items.tag(p.getInventory().getItemInMainHand()));
        Block target = sword ? p.getTargetBlockExact((int) Math.ceil(plugin.getConfig().getDouble("seeker.reach", 3.5))) : null;
        arena.swing(p, null, target);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (!mayBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (!mayBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingBreakByEntityEvent e) {
        if (de.crafterteam.hideandseek.bridge.TurnierHook.shared() && !arenaWorld(e.getEntity().getWorld()) && !(e.getRemover() instanceof Player)) return;
        if (!(e.getRemover() instanceof Player p) || !mayBuild(p)) e.setCancelled(true);
    }

    // ── Schutz ───────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!mayBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!mayBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDamage(EntityDamageEvent e) {
        Entity en = e.getEntity();
        if (!(en instanceof Player) && de.crafterteam.hideandseek.bridge.TurnierHook.shared() && !arenaWorld(en.getWorld())) return;
        if (en instanceof Interaction || en instanceof BlockDisplay) {
            e.setCancelled(true);
            return;
        }
        if (en instanceof Player p && !mayBuild(p)) {
            e.setCancelled(true);
            if (e.getCause() == EntityDamageEvent.DamageCause.VOID) {
                Arena a = plugin.arenas().arena(p);
                Location to = a != null && a.world() != null && p.getWorld().equals(a.world()) && a.map() != null
                        ? a.map().hiderSpawn().in(a.world()) : plugin.arenas().waitingLobby();
                p.teleport(to);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && !setup(p) && !foreign(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Arena a = plugin.arenas().arena(p);
        if (a == null || a.state() != ArenaState.SEEKING) return;
        GamePlayer gp = a.gp(p.getUniqueId());
        if (gp != null && gp.seeker() && (e.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED
                || e.getRegainReason() == EntityRegainHealthEvent.RegainReason.REGEN)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (!mayBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (!mayBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getView().getTopInventory().getHolder() instanceof Gui gui) {
            e.setCancelled(true);
            if (e.getClickedInventory() == e.getView().getTopInventory()) gui.click(p, e.getSlot());
            return;
        }
        if (!mayBuild(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui || e.getWhoClicked() instanceof Player p && !mayBuild(p)) e.setCancelled(true);
    }

    // ── Bewegung ─────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location from = e.getFrom(), to = e.getTo();
        if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()) return;
        Player p = e.getPlayer();
        Arena a = plugin.arenas().arena(p);
        if (a == null) {
            if (!setup(p) && !foreign(p) && to.getY() < to.getWorld().getMinHeight() - 5) e.setTo(plugin.arenas().waitingLobby());
            return;
        }
        Location fixed = a.move(p, from, to);
        if (fixed != null) e.setTo(fixed);
    }

    // ── Chat: nur die eigene Arena ───────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        Player source = e.getPlayer();
        Arena arena = plugin.arenas().arena(source);
        e.viewers().removeIf(v -> v instanceof Player viewer && plugin.arenas().arena(viewer) != arena);
        if (arena == null && de.crafterteam.hideandseek.bridge.TurnierHook.shared()) return;   // Chat außerhalb der Arenen gehört dem Server
        Component prefix = plugin.ranks().prefix(source), coloredName = plugin.ranks().name(source), suffix = plugin.ranks().suffix(source);
        GamePlayer gp = arena == null ? null : arena.gp(source.getUniqueId());
        String role = gp == null || gp.role == Role.NONE ? "" : gp.role.label() + " <dim>| ";
        Component title = Msg.mm(plugin.cosmetics().title(source.getUniqueId()));
        e.renderer((src, name, message, viewer) -> Msg.mm(role).append(prefix).append(coloredName).append(title).append(suffix)
                .append(Msg.mm("<dim> » <txt>")).append(message));
    }
}
