package de.crafterteam.hideandseek.disguise;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.Collection;

/** Fake-Blöcke: sendBlockChange nur an die Mitspieler – auf dem Server bleibt der Platz leer. */
public final class SolidBlockHandler {

    private SolidBlockHandler() {
    }

    /** Hier darf ein Hider einrasten? (Luft oder durchlässig wie Gras, keine Flüssigkeit) */
    public static boolean canSolidify(Block b) {
        if (b.isLiquid()) return false;
        return b.isEmpty() || b.isPassable() && !b.getType().name().endsWith("_DOOR");
    }

    public static void show(Collection<Player> to, Block b, BlockData fake) {
        Location loc = b.getLocation();
        for (Player p : to) if (p.getWorld().equals(b.getWorld())) p.sendBlockChange(loc, fake);
    }

    public static void restore(Collection<Player> to, Block b) {
        Location loc = b.getLocation();
        BlockData real = b.getBlockData();
        for (Player p : to) if (p.getWorld().equals(b.getWorld())) p.sendBlockChange(loc, real);
    }
}
