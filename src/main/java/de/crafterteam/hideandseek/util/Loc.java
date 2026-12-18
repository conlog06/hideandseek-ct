package de.crafterteam.hideandseek.util;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.Locale;

/** Weltunabhängige Positionen als Text ("x y z [yaw pitch]"), damit sie in jeder Map-Kopie gelten. */
public final class Loc {

    private Loc() {
    }

    public record Point(double x, double y, double z, float yaw, float pitch) {
        public Location in(World w) {
            return new Location(w, x, y, z, yaw, pitch);
        }

        public Vector vector() {
            return new Vector(x, y, z);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch);
        }
    }

    public static Point parse(String s) {
        if (s == null || s.isBlank()) return null;
        String[] p = s.trim().split("[ ,;]+");
        if (p.length < 3) return null;
        try {
            return new Point(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                    p.length > 3 ? Float.parseFloat(p[3]) : 0f, p.length > 4 ? Float.parseFloat(p[4]) : 0f);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Point of(Location l) {
        return new Point(l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
    }

    /** Blockkoordinate "x y z" → int[3] */
    public static int[] block(String s) {
        Point p = parse(s);
        if (p == null) return null;
        return new int[]{(int) Math.floor(p.x()), (int) Math.floor(p.y()), (int) Math.floor(p.z())};
    }

    public static String block(int x, int y, int z) {
        return x + " " + y + " " + z;
    }

    /** Achsenparallele Grenze aus zwei Ecken (inklusive Blöcke). */
    public static BoundingBox box(int[] a, int[] b) {
        return new BoundingBox(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                Math.max(a[0], b[0]) + 1, Math.max(a[1], b[1]) + 1, Math.max(a[2], b[2]) + 1);
    }
}
