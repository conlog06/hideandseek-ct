#!/usr/bin/env python3
"""Baut das HideAndSeek-Resourcepack: Pixel-Art-Icons (tools/sprites.py) + synthetische Sounds
→ resourcepack/ und src/main/resources/hideandseek-pack.zip.  Benötigt: pillow, numpy, ffmpeg."""
import json, os, shutil, subprocess, sys, tempfile, wave, zipfile
import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sprites

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "resourcepack")
ZIP = os.path.join(ROOT, "src", "main", "resources", "hideandseek-pack.zip")
NS = "hideandseek"
SR = 44100


# ── Icons ────────────────────────────────────────────────────────
def icon(name):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(sprites.grid(name)):
        for x, ch in enumerate(row):
            if ch in sprites.PAL:
                im.putpixel((x, y), sprites.PAL[ch] + (255,))
    return im


def pack_png():
    im = Image.new("RGBA", (64, 64), (24, 24, 32, 255))
    small = icon("blockpick").resize((48, 48), Image.NEAREST)
    im.alpha_composite(small, (8, 8))
    return im


# ── Sounds ───────────────────────────────────────────────────────
def t(sec):
    return np.linspace(0, sec, int(SR * sec), endpoint=False)


def env(n, a=0.01, r=0.1):
    e = np.ones(n)
    ai, ri = int(SR * a), int(SR * r)
    if ai: e[:ai] = np.linspace(0, 1, ai)
    if ri: e[-ri:] *= np.linspace(1, 0, ri)
    return e


def sweep(f0, f1, sec, shape="sine"):
    x = t(sec)
    f = np.linspace(f0, f1, len(x))
    ph = 2 * np.pi * np.cumsum(f) / SR
    if shape == "square":
        return np.sign(np.sin(ph)) * 0.6
    if shape == "saw":
        return 2 * ((ph / (2 * np.pi)) % 1) - 1
    return np.sin(ph)


def honk():
    x = t(0.45)
    s = sum(np.sign(np.sin(2 * np.pi * f * x)) * w for f, w in ((330, .5), (415, .4), (247, .3)))
    return s * env(len(x), .01, .08) * 0.35


def boing():
    x = t(0.6)
    f = 180 + 260 * np.exp(-x * 6) * (1 + 0.35 * np.sin(2 * np.pi * 14 * x))
    s = np.sin(2 * np.pi * np.cumsum(f) / SR)
    return s * np.exp(-x * 4) * 0.8


def quack():
    parts = []
    for i in range(2):
        x = t(0.16)
        f = np.linspace(520, 380, len(x))
        s = sweep(520, 380, 0.16, "saw") * 0.5 + np.random.default_rng(i).normal(0, .08, len(x))
        s *= env(len(x), .005, .05)
        parts += [s, np.zeros(int(SR * .07))]
    return np.concatenate(parts) * 0.6


def cuckoo():
    a = np.sin(2 * np.pi * 659 * t(.22)) * env(int(SR * .22), .01, .08)
    b = np.sin(2 * np.pi * 523 * t(.32)) * env(int(SR * .32), .01, .15)
    return np.concatenate([a, np.zeros(int(SR * .06)), b]) * 0.7


def whistle():
    x = t(0.7)
    f = np.where(x < .35, np.linspace(900, 2000, len(x)), np.linspace(2000, 700, len(x)))
    s = np.sin(2 * np.pi * np.cumsum(f) / SR) * (1 + .2 * np.sin(2 * np.pi * 9 * x))
    return s * env(len(x), .02, .15) * 0.45


def jingle(notes, d=.11, shape="square"):
    out = []
    for n in notes:
        x = t(d)
        f = 440 * 2 ** ((n - 69) / 12)
        s = np.sign(np.sin(2 * np.pi * f * x)) * .35 + np.sin(2 * np.pi * f * 2 * x) * .15
        out.append(s * env(len(x), .005, .04))
    return np.concatenate(out)


def bells():
    out = []
    for n, d in ((76, .16), (76, .16), (76, .3), (76, .16), (76, .16), (76, .3), (76, .16), (79, .16), (72, .2), (74, .1), (76, .45)):
        x = t(d)
        f = 440 * 2 ** ((n - 69) / 12)
        s = (np.sin(2 * np.pi * f * x) + .5 * np.sin(2 * np.pi * f * 2.76 * x) + .25 * np.sin(2 * np.pi * f * 5.4 * x)) * np.exp(-x * 7)
        out.append(s * .35)
    return np.concatenate(out)


def spooky():
    x = t(1.1)
    f = 220 + 60 * np.sin(2 * np.pi * 3 * x)
    s = np.sin(2 * np.pi * np.cumsum(f) / SR) * env(len(x), .1, .4) * .5
    return s + np.random.default_rng(7).normal(0, .03, len(x)) * env(len(x), .1, .4)


def found():
    return jingle([72, 76, 79, 84], .09)


def solid():
    x = t(.08)
    return (np.random.default_rng(3).normal(0, .5, len(x)) * np.exp(-x * 60) + np.sin(2 * np.pi * 180 * x) * np.exp(-x * 40)) * .6


def start():
    return np.concatenate([jingle([60], .18), jingle([60], .18), jingle([67], .45)])


def win():
    return jingle([67, 72, 76, 79, 76, 79, 84], .12)


SOUNDS = {
    "taunt.honk": (honk, "Hupe"), "taunt.boing": (boing, "Boing"), "taunt.quack": (quack, "Quietscheente"),
    "taunt.cuckoo": (cuckoo, "Kuckuck"), "taunt.whistle": (whistle, "Pfiff"),
    "taunt.bells": (bells, "Glöckchen"), "taunt.spooky": (spooky, "Gespenst"),
    "game.found": (found, "Hider gefunden"), "game.solid": (solid, "Eingerastet"),
    "game.start": (start, "Suche beginnt"), "game.win": (win, "Sieg"),
}


def write_ogg(samples, path):
    samples = np.clip(samples, -1, 1)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        wav = tmp.name
    with wave.open(wav, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((samples * 32767).astype("<i2").tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-c:a", "libvorbis", "-q:a", "4", path], check=True)
    os.unlink(wav)


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    a = os.path.join(OUT, "assets", NS)
    for d in ("textures/item", "models/item", "items", "sounds"):
        os.makedirs(os.path.join(a, d), exist_ok=True)
    names = sorted(sprites.S)
    for n in names:
        icon(n).save(os.path.join(a, "textures/item", n + ".png"))
        json.dump({"parent": "minecraft:item/handheld" if n in ("swatter", "magnifier", "pan") else "minecraft:item/generated",
                   "textures": {"layer0": f"{NS}:item/{n}"}}, open(os.path.join(a, "models/item", n + ".json"), "w"), indent=2)
        json.dump({"model": {"type": "minecraft:model", "model": f"{NS}:item/{n}"}}, open(os.path.join(a, "items", n + ".json"), "w"), indent=2)
    sounds = {}
    for key, (fn, sub) in SOUNDS.items():
        file = key.replace(".", "_")
        write_ogg(fn(), os.path.join(a, "sounds", file + ".ogg"))
        sounds[key] = {"sounds": [f"{NS}:{file}"], "subtitle": sub}
    json.dump(sounds, open(os.path.join(a, "sounds.json"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    meta = {"pack": {"description": "§b§lHideAndSeek §7– CrafterTeam", "pack_format": 46,
                     "supported_formats": {"min_inclusive": 46, "max_inclusive": 999}, "min_format": 46, "max_format": 999}}
    json.dump(meta, open(os.path.join(OUT, "pack.mcmeta"), "w", encoding="utf-8"), indent=2, ensure_ascii=False)
    pack_png().save(os.path.join(OUT, "pack.png"))
    os.makedirs(os.path.dirname(ZIP), exist_ok=True)
    with zipfile.ZipFile(ZIP, "w", zipfile.ZIP_DEFLATED) as z:
        for base, _, files in os.walk(OUT):
            for f in sorted(files):
                full = os.path.join(base, f)
                info = zipfile.ZipInfo(os.path.relpath(full, OUT).replace(os.sep, "/"), date_time=(2026, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                z.writestr(info, open(full, "rb").read())
    print(f"{len(names)} Icons, {len(SOUNDS)} Sounds → {ZIP} ({os.path.getsize(ZIP) // 1024} KB)")


if __name__ == "__main__":
    main()
