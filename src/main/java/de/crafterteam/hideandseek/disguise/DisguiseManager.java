package de.crafterteam.hideandseek.disguise;

import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Verwandlungen einer Arena. Ein gemeinsamer Tick pro Arena; Display-Updates nur für bewegte Hider,
 * Fake-Blöcke nur an die Mitspieler (nicht an den Hider selbst).
 */
public final class DisguiseManager {

    private static final BlockData AIR = Material.AIR.createBlockData();

    private final Arena arena;
    private final Map<UUID, Disguise> byOwner = new HashMap<>();
    private final Map<UUID, Disguise> byHitbox = new HashMap<>();
    private int tick;

    public DisguiseManager(Arena arena) {
        this.arena = arena;
    }

    public Disguise get(UUID owner) {
        return byOwner.get(owner);
    }

    public Disguise byEntity(Entity e) {
        return e == null ? null : byHitbox.get(e.getUniqueId());
    }

    public Collection<Disguise> all() {
        return byOwner.values();
    }

    /** Hider verwandeln (oder Block wechseln). */
    public Disguise apply(Player p, Material mat) {
        Disguise d = byOwner.get(p.getUniqueId());
        if (d != null) {
            if (d.solid != null) unsolid(d);
            d.material(mat);
            if (d.display != null && d.display.isValid()) d.display.setBlock(d.data());
            return d;
        }
        d = new Disguise(p.getUniqueId(), mat);
        Location loc = p.getLocation();
        d.last = loc.clone();
        Disguise nd = d;
        d.display = p.getWorld().spawn(displayLoc(loc), BlockDisplay.class, e -> {
            e.setBlock(nd.data());
            e.setPersistent(false);
            e.setTeleportDuration(2);
        });
        d.hitbox = p.getWorld().spawn(hitboxLoc(loc), Interaction.class, e -> {
            e.setInteractionWidth(1.02f);
            e.setInteractionHeight(1.02f);
            e.setResponsive(true);
            e.setPersistent(false);
        });
        p.hideEntity(arena.plugin(), d.display);
        p.hideEntity(arena.plugin(), d.hitbox);
        byOwner.put(p.getUniqueId(), d);
        byHitbox.put(d.hitbox.getUniqueId(), d);
        return d;
    }

    /** Verwandlung entfernen. @return die entfernte Verwandlung (für „längstes Versteck“) oder null */
    public Disguise remove(UUID owner) {
        Disguise d = byOwner.remove(owner);
        if (d == null) return null;
        if (d.solid != null) unsolid(d);
        if (d.hitbox != null) {
            byHitbox.remove(d.hitbox.getUniqueId());
            d.hitbox.remove();
        }
        if (d.display != null) d.display.remove();
        return d;
    }

    public void clear() {
        for (UUID id : new ArrayList<>(byOwner.keySet())) remove(id);
    }

    // ── Tick ─────────────────────────────────────────────────────

    /** Köder: falscher eingerasteter Block (für alle sichtbar), verschwindet nach durationMs oder beim ersten Treffer. */
    public boolean addDecoy(Player owner, Material mat, Block b, long durationMs) {
        if (!SolidBlockHandler.canSolidify(b)) return false;
        for (Disguise o : byOwner.values()) if (b.equals(o.solid)) return false;
        Disguise d = new Disguise(UUID.randomUUID(), mat);
        d.decoy = true;
        d.decoyOwner = owner.getUniqueId();
        d.expires = System.currentTimeMillis() + durationMs;
        d.solid = b;
        d.solidSince = System.currentTimeMillis();
        d.hitbox = b.getWorld().spawn(b.getLocation().add(0.5, -0.01, 0.5), Interaction.class, e -> {
            e.setInteractionWidth(1.02f);
            e.setInteractionHeight(1.02f);
            e.setResponsive(true);
            e.setPersistent(false);
        });
        byOwner.put(d.owner, d);
        byHitbox.put(d.hitbox.getUniqueId(), d);
        SolidBlockHandler.show(arena.online(), b, d.data());
        return true;
    }

    /** Empfänger-Liste nur einmal pro Tick aufbauen (statt pro Hider und Paket). */
    private List<Player> tickOnline;
    private boolean inTick;

    public void tick() {
        tick++;
        if (byOwner.isEmpty()) return;
        tickOnline = null;
        inTick = true;
        try {
            tick0();
        } finally {
            inTick = false;
            tickOnline = null;
        }
    }

    private void tick0() {
        int solidAfter = Math.max(1, arena.plugin().getConfig().getInt("solid-after", 4)) * 20;
        long now = System.currentTimeMillis();
        List<UUID> expired = new ArrayList<>();
        for (Disguise d : new ArrayList<>(byOwner.values())) {
            if (d.decoy) {
                if (now >= d.expires) expired.add(d.owner);
                else if (tick % 40 == 0) SolidBlockHandler.show(receivers(d), d.solid, d.data());
                continue;
            }
            Player p = Bukkit.getPlayer(d.owner);
            if (p == null || !p.getWorld().equals(arena.world())) continue;
            if (d.display == null || !d.display.isValid() || d.hitbox == null || !d.hitbox.isValid()) {
                // Entitäten verloren (Chunk entladen, /kill …): neu erzeugen
                Material m = d.material;
                remove(d.owner);
                apply(p, m);
                continue;
            }
            Location loc = p.getLocation();
            if (d.solid != null) {
                if (!sameBlock(loc, d.solid) || d.last == null || d.last.distanceSquared(loc) > 0.04) {
                    unsolid(d);
                    Msg.bar(p, "<acc>Bewegt – du bist wieder ein beweglicher Block");
                } else {
                    if (tick % 40 == 0) SolidBlockHandler.show(receivers(d), d.solid, d.data());
                    if (tick % 20 == 0) Msg.bar(p, "<ok>■ Solide <dim>· <mut>" + Msg.pretty(d.material));
                    continue;
                }
            }
            boolean moved = d.last == null || d.last.distanceSquared(loc) > 0.0004;
            if (moved) {
                d.stillTicks = 0;
                d.last = loc.clone();
                d.display.teleport(displayLoc(loc));
                d.hitbox.teleport(hitboxLoc(loc));
            } else if (isOnGround(p)) {
                d.stillTicks++;
            }
            if (d.stillTicks >= solidAfter) {
                Block b = loc.getBlock();
                if (SolidBlockHandler.canSolidify(b)) solidify(p, d, b);
                else if (d.stillTicks == solidAfter) Msg.bar(p, "<bad>Hier kannst du nicht einrasten");
            } else if (tick % 5 == 0) {
                int secs = (solidAfter - d.stillTicks + 19) / 20;
                Msg.bar(p, d.stillTicks == 0 ? "<mut>Bleib stehen, um einzurasten <dim>(" + Msg.pretty(d.material) + ")"
                        : "<acc>Einrasten in " + secs + " s …");
            }
        }
        for (UUID id : expired) remove(id);
    }

    @SuppressWarnings("deprecation")
    private static boolean isOnGround(Player p) {
        return p.isOnGround();
    }

    private void solidify(Player p, Disguise d, Block b) {
        d.solid = b;
        d.solidSince = System.currentTimeMillis();
        d.display.setBlock(AIR);
        d.hitbox.teleport(b.getLocation().add(0.5, -0.01, 0.5));
        SolidBlockHandler.show(receivers(d), b, d.data());
        arena.plugin().pack().playTo(p, p.getLocation(), "game.solid", Sound.BLOCK_STONE_PLACE, 0.8f, 1.2f);
        Msg.bar(p, "<ok>■ Solide <dim>· <mut>" + Msg.pretty(d.material));
    }

    /** Fake-Block wieder entfernen (Bewegung, Treffer, Ende). */
    public void unsolid(Disguise d) {
        if (d.solid == null) return;
        long held = System.currentTimeMillis() - d.solidSince;
        if (held > d.longestSolidMs) d.longestSolidMs = held;
        Block b = d.solid;
        d.solid = null;
        d.stillTicks = 0;
        SolidBlockHandler.restore(receivers(d), b);
        Player p = Bukkit.getPlayer(d.owner);
        if (d.display != null && d.display.isValid()) {
            d.display.setBlock(d.data());
            if (p != null) d.display.teleport(displayLoc(p.getLocation()));
        }
        if (d.hitbox != null && d.hitbox.isValid() && p != null) d.hitbox.teleport(hitboxLoc(p.getLocation()));
        if (p != null) d.last = p.getLocation().clone();
    }

    /** Alle eingerasteten Blöcke an einen Spieler senden (Rejoin, neuer Seeker). */
    public void sendFakesTo(Player viewer) {
        for (Disguise d : byOwner.values()) {
            if (d.solid == null || d.owner.equals(viewer.getUniqueId())) continue;
            if (viewer.getWorld().equals(d.solid.getWorld())) viewer.sendBlockChange(d.solid.getLocation(), d.data());
        }
    }

    private List<Player> receivers(Disguise d) {
        List<Player> all = tickOnline != null ? tickOnline : arena.online();
        if (tickOnline == null && inTick) tickOnline = all;
        List<Player> l = new ArrayList<>(all.size());
        for (Player p : all) if (!p.getUniqueId().equals(d.owner)) l.add(p);
        return l;
    }

    // ── Treffer ──────────────────────────────────────────────────

    /** Raytrace vom Seeker: Hider-Block im Blick, näher als der nächste echte Block? */
    public Disguise target(Player seeker, double reach) {
        Location eye = seeker.getEyeLocation();
        Vector start = eye.toVector(), dir = eye.getDirection();
        RayTraceResult block = seeker.getWorld().rayTraceBlocks(eye, dir, reach, FluidCollisionMode.NEVER, true);
        double limit = block == null ? reach : block.getHitPosition().distance(start) + 0.05;
        Disguise best = null;
        double bestDist = Double.MAX_VALUE;
        for (Disguise d : byOwner.values()) {
            if (d.owner.equals(seeker.getUniqueId()) || seeker.getUniqueId().equals(d.decoyOwner)) continue;
            BoundingBox box = d.box();
            if (box == null) continue;
            RayTraceResult r = box.rayTrace(start, dir, reach);
            if (r == null) continue;
            double dist = r.getHitPosition().distance(start);
            // Eingerastete Blöcke sind auf dem Server Luft – der Block-Raytrace sieht sie nicht
            if (dist <= limit + (d.solid != null ? 0.01 : 0) && dist < bestDist) {
                best = d;
                bestDist = dist;
            }
        }
        return best;
    }

    private static boolean sameBlock(Location l, Block b) {
        return l.getBlockX() == b.getX() && l.getBlockY() == b.getY() && l.getBlockZ() == b.getZ();
    }

    private static Location displayLoc(Location l) {
        return new Location(l.getWorld(), l.getX() - 0.5, l.getY(), l.getZ() - 0.5, 0f, 0f);
    }

    private static Location hitboxLoc(Location l) {
        return new Location(l.getWorld(), l.getX(), l.getY() - 0.01, l.getZ(), 0f, 0f);
    }
}
