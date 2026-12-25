#!/usr/bin/env python3
"""Erzeugt die Map „Winterdorf“ als Sponge-Schematic (v2): verschneites Fichtendorf mit Häusern, Marktständen,
Laternen, Fässern, Heuballen und Tannen. Ausgabe: src/main/resources/maps/winterdorf.schem"""
import gzip, io, os, random, struct

W, H, L = 72, 26, 72
rnd = random.Random(2026)
grid = {}


def put(x, y, z, b):
    if 0 <= x < W and 0 <= y < H and 0 <= z < L:
        grid[(x, y, z)] = b


def get(x, y, z):
    return grid.get((x, y, z), "minecraft:air")


def box(x0, y0, z0, x1, y1, z1, b):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            for z in range(z0, z1 + 1):
                put(x, y, z, b)


G = 2  # Bodenhöhe (oberster Bodenblock)
# Boden: Erde + Schnee, Wege aus Kies/Fichtenbrettern
box(0, 0, 0, W - 1, 0, L - 1, "minecraft:stone")
box(0, 1, 0, W - 1, 1, L - 1, "minecraft:dirt")
box(0, G, 0, W - 1, G, L - 1, "minecraft:snow_block")
for x in range(W):
    for z in range(L):
        if 33 <= x <= 38 or 33 <= z <= 38:
            put(x, G, z, "minecraft:packed_ice" if (x + z) % 9 == 0 else "minecraft:spruce_planks")
# Teich
for x in range(50, 62):
    for z in range(8, 18):
        if (x - 56) ** 2 / 36 + (z - 13) ** 2 / 25 <= 1:
            put(x, G, z, "minecraft:ice" if rnd.random() < .3 else "minecraft:packed_ice")


def house(x0, z0, w, d, facing):
    h = 5
    box(x0, G + 1, z0, x0 + w - 1, G + h, z0 + d - 1, "minecraft:spruce_planks")
    box(x0 + 1, G + 1, z0 + 1, x0 + w - 2, G + h, z0 + d - 2, "minecraft:air")
    for cx, cz in ((x0, z0), (x0 + w - 1, z0), (x0, z0 + d - 1), (x0 + w - 1, z0 + d - 1)):
        box(cx, G + 1, cz, cx, G + h, cz, "minecraft:spruce_log[axis=y]")
    box(x0 + 1, G, z0 + 1, x0 + w - 2, G, z0 + d - 2, "minecraft:spruce_planks")
    # Fenster
    for y in (G + 2, G + 3):
        put(x0 + w // 2, y, z0, "minecraft:glass_pane")
        put(x0 + w // 2, y, z0 + d - 1, "minecraft:glass_pane")
        put(x0, y, z0 + d // 2, "minecraft:glass_pane")
        put(x0 + w - 1, y, z0 + d // 2, "minecraft:glass_pane")
    # Tür (Öffnung)
    if facing == "s":
        dx, dz = x0 + w // 2, z0 + d - 1
    elif facing == "n":
        dx, dz = x0 + w // 2, z0
    elif facing == "e":
        dx, dz = x0 + w - 1, z0 + d // 2
    else:
        dx, dz = x0, z0 + d // 2
    put(dx, G + 1, dz, "minecraft:air")
    put(dx, G + 2, dz, "minecraft:air")
    put(dx, G + 3, dz, "minecraft:air")
    # Dach (gestuft) mit Schnee
    for i in range((min(w, d) + 1) // 2 + 1):
        y = G + h + 1 + i
        x_a, x_b, z_a, z_b = x0 - 1 + i, x0 + w - i, z0 - 1 + i, z0 + d - i
        if x_a > x_b or z_a > z_b:
            break
        for x in range(x_a, x_b + 1):
            for z in range(z_a, z_b + 1):
                edge = x in (x_a, x_b) or z in (z_a, z_b)
                if edge or i == (min(w, d) + 1) // 2:
                    put(x, y, z, "minecraft:spruce_planks")
                    if get(x, y + 1, z) == "minecraft:air":
                        put(x, y + 1, z, "minecraft:snow[layers=2]")
    # Einrichtung
    inside = [(x, z) for x in range(x0 + 1, x0 + w - 1) for z in range(z0 + 1, z0 + d - 1)
              if abs(x - dx) + abs(z - dz) > 1]
    rnd.shuffle(inside)
    furniture = ["minecraft:barrel[facing=up]", "minecraft:barrel[facing=up]", "minecraft:bookshelf", "minecraft:crafting_table",
                 "minecraft:hay_block[axis=y]", "minecraft:barrel[facing=up]", "minecraft:spruce_planks", "minecraft:lantern[hanging=false]",
                 "minecraft:furnace[facing=north]", "minecraft:bookshelf"]
    for (x, z), f in zip(inside, furniture):
        put(x, G + 1, z, f)
    put(x0 + w // 2, G + h, z0 + d // 2, "minecraft:lantern[hanging=true]")


houses = [(6, 6, 9, 8, "s"), (20, 5, 8, 9, "s"), (6, 22, 8, 8, "e"), (44, 22, 9, 8, "w"), (6, 46, 9, 9, "e"),
          (20, 50, 9, 8, "n"), (46, 46, 8, 9, "w"), (56, 30, 9, 8, "w"), (22, 22, 7, 7, "e"), (46, 54, 9, 8, "n"),
          (58, 56, 8, 9, "n"), (40, 6, 8, 8, "s")]
for hx, hz, w, d, f in houses:
    house(hx, hz, w, d, f)


def lantern_post(x, z):
    box(x, G + 1, z, x, G + 2, z, "minecraft:spruce_fence")
    put(x, G + 3, z, "minecraft:lantern[hanging=false]")


for i in range(4, W - 4, 8):
    for x, z in ((i, 32), (i, 39), (32, i), (39, i)):
        if get(x, G + 1, z) == "minecraft:air":
            lantern_post(x, z)


def stall(x, z):
    for cx, cz in ((x, z), (x + 3, z), (x, z + 2), (x + 3, z + 2)):
        box(cx, G + 1, cz, cx, G + 3, cz, "minecraft:spruce_fence")
    box(x, G + 4, z, x + 3, G + 4, z + 2, "minecraft:red_wool" if rnd.random() < .5 else "minecraft:white_wool")
    for dx in range(4):
        put(x + dx, G + 1, z + 1, rnd.choice(["minecraft:barrel[facing=up]", "minecraft:hay_block[axis=y]", "minecraft:pumpkin",
                                               "minecraft:barrel[facing=up]", "minecraft:melon"]))


for sx, sz in ((26, 27), (42, 27), (26, 42), (42, 42), (28, 34)):
    if get(sx, G + 1, sz) == "minecraft:air":
        stall(sx, sz)
# Marktplatz: Lagerfeuer (nicht in der Mitte), Fässer, Heuballen
put(31, G + 1, 31, "minecraft:campfire[lit=true]")
for x, z in ((30, 36), (30, 37), (41, 30), (41, 31), (35, 41), (36, 41), (37, 30)):
    put(x, G + 1, z, rnd.choice(["minecraft:barrel[facing=up]", "minecraft:hay_block[axis=y]"]))


def tree(x, z, h):
    box(x, G + 1, z, x, G + h, z, "minecraft:spruce_log[axis=y]")
    for i, r in enumerate((3, 3, 2, 2, 1, 1, 0)):
        y = G + h - 5 + i
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if abs(dx) + abs(dz) <= r + 1 and get(x + dx, y, z + dz) == "minecraft:air":
                    put(x + dx, y, z + dz, "minecraft:spruce_leaves[persistent=true]")
                    if rnd.random() < .5 and get(x + dx, y + 1, z + dz) == "minecraft:air":
                        put(x + dx, y + 1, z + dz, "minecraft:snow[layers=1]")
    put(x, G + h + 2, z, "minecraft:snow_block")


for _ in range(60):
    x, z = rnd.randrange(2, W - 2), rnd.randrange(2, L - 2)
    if 30 <= x <= 41 or 30 <= z <= 41:
        continue
    if all(get(x + dx, G + 1, z + dz) == "minecraft:air" for dx in range(-3, 4) for dz in range(-3, 4)):
        tree(x, z, rnd.randint(6, 9))
# Schneehaufen, Holzstapel, Fässer verstreut
for _ in range(90):
    x, z = rnd.randrange(1, W - 1), rnd.randrange(1, L - 1)
    if get(x, G + 1, z) != "minecraft:air":
        continue
    r = rnd.random()
    put(x, G + 1, z, "minecraft:snow_block" if r < .35 else "minecraft:spruce_log[axis=x]" if r < .55 else
        "minecraft:barrel[facing=up]" if r < .75 else "minecraft:hay_block[axis=y]" if r < .85 else "minecraft:snow[layers=3]")
# Zaun rundherum
for i in range(W):
    for x, z in ((i, 0), (i, L - 1), (0, i), (W - 1, i)):
        if get(x, G + 1, z) == "minecraft:air":
            put(x, G + 1, z, "minecraft:spruce_fence")

# ── Schreiben (Sponge v2) ─────────────────────────────────────
palette = {"minecraft:air": 0}
data = bytearray()
for y in range(H):
    for z in range(L):
        for x in range(W):
            b = get(x, y, z)
            if b not in palette:
                palette[b] = len(palette)
            v = palette[b]
            while True:
                byte = v & 0x7F
                v >>= 7
                if v:
                    data.append(byte | 0x80)
                else:
                    data.append(byte)
                    break


def s8(s):
    b = s.encode()
    return struct.pack(">H", len(b)) + b


def tag(t, name, payload):
    return bytes([t]) + s8(name) + payload


body = b""
body += tag(3, "Version", struct.pack(">i", 2))
body += tag(3, "DataVersion", struct.pack(">i", 4671))
body += tag(2, "Width", struct.pack(">h", W))
body += tag(2, "Height", struct.pack(">h", H))
body += tag(2, "Length", struct.pack(">h", L))
body += tag(11, "Offset", struct.pack(">i", 3) + struct.pack(">iii", 0, 0, 0))
body += tag(3, "PaletteMax", struct.pack(">i", len(palette)))
pal = b"".join(tag(3, k, struct.pack(">i", v)) for k, v in palette.items()) + b"\x00"
body += tag(10, "Palette", pal)
body += tag(7, "BlockData", struct.pack(">i", len(data)) + bytes(data))
body += tag(9, "BlockEntities", bytes([10]) + struct.pack(">i", 0))
root = tag(10, "Schematic", body + b"\x00")
out = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "src", "main", "resources", "maps", "winterdorf.schem")
with gzip.open(out, "wb") as f:
    f.write(root)
from collections import Counter
c = Counter(v.split("[")[0] for v in grid.values())
print(out, os.path.getsize(out), "Bytes,", len(palette), "Blocktypen")
print(c.most_common(16))
