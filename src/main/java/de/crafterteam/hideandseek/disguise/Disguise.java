package de.crafterteam.hideandseek.disguise;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.util.BoundingBox;

import java.util.UUID;

/** Verwandlung eines Hiders: BlockDisplay folgt ihm, Interaction ist die Trefferfläche, im Stillstand ein Fake-Block. */
public final class Disguise {

    final UUID owner;
    Material material;
    /** Gecachte BlockData des Materials (wird bei jedem Fake-Block-Paket gebraucht) */
    private org.bukkit.block.data.BlockData data;
    BlockDisplay display;
    Interaction hitbox;
    /** Eingerasteter Block (nur für die anderen sichtbar) oder null */
    Block solid;
    int stillTicks;
    Location last;
    long solidSince;
    long immuneUntil;
    long longestSolidMs;
    /** Köder: kein Spieler dahinter, verschwindet nach expires */
    boolean decoy;
    UUID decoyOwner;
    long expires;

    Disguise(UUID owner, Material material) {
        this.owner = owner;
        this.material = material;
    }

    public UUID owner() {
        return owner;
    }

    public Material material() {
        return material;
    }

    void material(Material m) {
        if (m != material) data = null;
        material = m;
    }

    org.bukkit.block.data.BlockData data() {
        if (data == null) data = material.createBlockData();
        return data;
    }

    public boolean decoy() {
        return decoy;
    }

    public UUID decoyOwner() {
        return decoyOwner;
    }

    public boolean solid() {
        return solid != null;
    }

    public Block solidBlock() {
        return solid;
    }

    public long longestSolidMs() {
        return longestSolidMs;
    }

    /** Trefferfläche für den Raytrace der Seeker. */
    BoundingBox box() {
        if (solid != null) return BoundingBox.of(solid);
        if (last == null) return null;
        return new BoundingBox(last.getX() - 0.5, last.getY(), last.getZ() - 0.5, last.getX() + 0.5, last.getY() + 1, last.getZ() + 0.5);
    }

    /** Position für Taunts/Effekte (Mitte des Blocks). */
    public Location center() {
        if (solid != null) return solid.getLocation().add(0.5, 0.5, 0.5);
        return last == null ? null : last.clone().add(0, 0.5, 0);
    }
}
