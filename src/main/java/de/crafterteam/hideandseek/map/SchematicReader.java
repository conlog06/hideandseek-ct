package de.crafterteam.hideandseek.map;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Liest WorldEdit/Sponge-Schematics (.schem, Version 1–3) ohne WorldEdit.
 * Ergebnis: Maße, Palette (Block-Strings) und Palette-Index pro Position (x + z*W + y*W*L).
 */
public final class SchematicReader {

    public record Schematic(int width, int height, int length, String[] palette, int[] blocks) {
        public int index(int x, int y, int z) {
            return x + z * width + y * width * length;
        }

        public String at(int x, int y, int z) {
            return palette[blocks[index(x, y, z)]];
        }
    }

    private SchematicReader() {
    }

    @SuppressWarnings("unchecked")
    public static Schematic read(InputStream raw) throws IOException {
        Map<String, Object> root;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))) {
            int type = in.readUnsignedByte();
            if (type != 10) throw new IOException("Keine gültige Schematic (Wurzel ist kein Compound)");
            in.readUTF();
            root = (Map<String, Object>) tag(in, 10);
        }
        // Version 3: { Schematic: { Version: 3, Blocks: { Palette, Data } } }
        Map<String, Object> s = root.get("Schematic") instanceof Map<?, ?> m ? (Map<String, Object>) m : root;
        int w = num(s.get("Width")), h = num(s.get("Height")), l = num(s.get("Length"));
        Map<String, Object> palette;
        byte[] data;
        if (s.get("Blocks") instanceof Map<?, ?> blocks) {
            palette = (Map<String, Object>) blocks.get("Palette");
            data = (byte[]) blocks.get("Data");
        } else {
            palette = (Map<String, Object>) s.get("Palette");
            data = (byte[]) s.get("BlockData");
        }
        if (palette == null || data == null || w <= 0 || h <= 0 || l <= 0) throw new IOException("Schematic ohne Blöcke");
        int max = 0;
        for (Object v : palette.values()) max = Math.max(max, num(v));
        String[] pal = new String[max + 1];
        java.util.Arrays.fill(pal, "minecraft:air");
        for (Map.Entry<String, Object> e : palette.entrySet()) pal[num(e.getValue())] = e.getKey();
        int[] out = new int[w * h * l];
        int i = 0, pos = 0;
        while (pos < data.length && i < out.length) {
            int value = 0, shift = 0, b;
            do {
                b = data[pos++] & 0xFF;
                value |= (b & 0x7F) << shift;
                shift += 7;
            } while ((b & 0x80) != 0 && pos < data.length);
            out[i++] = value < pal.length ? value : 0;
        }
        return new Schematic(w, h, l, pal, out);
    }

    private static int num(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private static Object tag(DataInputStream in, int type) throws IOException {
        switch (type) {
            case 1:
                return in.readByte();
            case 2:
                return in.readShort();
            case 3:
                return in.readInt();
            case 4:
                return in.readLong();
            case 5:
                return in.readFloat();
            case 6:
                return in.readDouble();
            case 7: {
                byte[] b = new byte[in.readInt()];
                in.readFully(b);
                return b;
            }
            case 8: {
                byte[] b = new byte[in.readUnsignedShort()];
                in.readFully(b);
                return new String(b, StandardCharsets.UTF_8);
            }
            case 9: {
                int et = in.readUnsignedByte();
                int n = in.readInt();
                List<Object> l = new ArrayList<>(Math.max(0, Math.min(n, 4096)));
                for (int i = 0; i < n; i++) l.add(tag(in, et));
                return l;
            }
            case 10: {
                Map<String, Object> m = new HashMap<>();
                while (true) {
                    int t = in.readUnsignedByte();
                    if (t == 0) return m;
                    String k = in.readUTF();
                    m.put(k, tag(in, t));
                }
            }
            case 11: {
                int[] a = new int[in.readInt()];
                for (int i = 0; i < a.length; i++) a[i] = in.readInt();
                return a;
            }
            case 12: {
                long[] a = new long[in.readInt()];
                for (int i = 0; i < a.length; i++) a[i] = in.readLong();
                return a;
            }
            default:
                throw new IOException("Unbekannter NBT-Typ " + type);
        }
    }
}
