package de.crafterteam.hideandseek.cosmetic;

import org.bukkit.Material;
import org.bukkit.Sound;

import java.util.Locale;

/**
 * Kosmetik – reine Optik/Sound, nie ein Spielvorteil.
 * model = Item-Modell im HideAndSeek-Resourcepack (ohne Pack: das Vanilla-Material), sound = eigener Pack-Sound (ohne Pack: fallback).
 */
public enum Cosmetic {
    // Seeker-Waffenskins
    WEAPON_DEFAULT(Category.WEAPON, "Seeker-Schwert", 0, Material.IRON_SWORD, null, null, null),
    WEAPON_GOLD(Category.WEAPON, "Goldklinge", 800, Material.GOLDEN_SWORD, null, null, null),
    WEAPON_SWATTER(Category.WEAPON, "Fliegenklatsche", 1500, Material.STICK, "swatter", null, null),
    WEAPON_MAGNIFIER(Category.WEAPON, "Detektiv-Lupe", 2000, Material.STICK, "magnifier", null, null),
    WEAPON_PAN(Category.WEAPON, "Bratpfanne", 2500, Material.STICK, "pan", null, null),
    // Taunt-Sounds
    TAUNT_DEFAULT(Category.TAUNT, "Tierstimmen", 0, Material.NOTE_BLOCK, null, null, null),
    TAUNT_HONK(Category.TAUNT, "Hupe", 600, Material.GOAT_HORN, null, "taunt.honk", Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO),
    TAUNT_BOING(Category.TAUNT, "Boing", 600, Material.SLIME_BALL, null, "taunt.boing", Sound.ENTITY_SLIME_JUMP),
    TAUNT_QUACK(Category.TAUNT, "Quietscheente", 900, Material.YELLOW_DYE, null, "taunt.quack", Sound.ENTITY_PARROT_AMBIENT),
    TAUNT_CUCKOO(Category.TAUNT, "Kuckuck", 900, Material.CLOCK, null, "taunt.cuckoo", Sound.BLOCK_NOTE_BLOCK_FLUTE),
    TAUNT_WHISTLE(Category.TAUNT, "Pfiff", 1200, Material.BREEZE_ROD, null, "taunt.whistle", Sound.ENTITY_BREEZE_WIND_BURST),
    // Fund-Effekte
    FIND_DEFAULT(Category.FIND, "Funken", 0, Material.FIREWORK_STAR, null, null, null),
    FIND_CONFETTI(Category.FIND, "Konfetti", 700, Material.PINK_DYE, null, null, null),
    FIND_HEARTS(Category.FIND, "Herzen", 700, Material.RED_DYE, null, null, null),
    FIND_LIGHTNING(Category.FIND, "Blitz", 1500, Material.LIGHTNING_ROD, null, null, null),
    FIND_SMOKE(Category.FIND, "Rauchwolke", 1000, Material.CAMPFIRE, null, null, null),
    FIND_FIREWORK(Category.FIND, "Feuerwerk", 2000, Material.FIREWORK_ROCKET, null, null, null),
    // Siegestänze
    DANCE_NONE(Category.DANCE, "Kein Siegestanz", 0, Material.BARRIER, null, null, null),
    DANCE_FIREWORKS(Category.DANCE, "Feuerwerk-Show", 1500, Material.FIREWORK_ROCKET, null, null, null),
    DANCE_NOTES(Category.DANCE, "Notenregen", 1000, Material.JUKEBOX, null, null, null),
    DANCE_TOTEM(Category.DANCE, "Totem-Wirbel", 2500, Material.TOTEM_OF_UNDYING, null, null, null),
    DANCE_SPIN(Category.DANCE, "Pirouette", 1200, Material.FEATHER, null, null, null),
    // Spuren (nur im Wartebereich und als Seeker sichtbar – nie als Hider, das würde dich verraten)
    TRAIL_NONE(Category.TRAIL, "Keine Spur", 0, Material.BARRIER, null, null, null),
    TRAIL_HEARTS(Category.TRAIL, "Herzspur", 800, Material.RED_DYE, null, null, null),
    TRAIL_NOTES(Category.TRAIL, "Notenspur", 800, Material.NOTE_BLOCK, null, null, null),
    TRAIL_SOULFIRE(Category.TRAIL, "Seelenflamme", 1500, Material.SOUL_TORCH, null, null, null),
    TRAIL_ENCHANT(Category.TRAIL, "Zauberglanz", 1200, Material.ENCHANTED_BOOK, null, null, null),
    // Titel (Tab & Chat) – manche per Erfolg, manche kaufbar
    TITLE_NONE(Category.TITLE, "Kein Titel", 0, Material.NAME_TAG, null, null, null),
    TITLE_SNIFFER(Category.TITLE, "Spürnase", 0, Material.SPYGLASS, "sniffer"),
    TITLE_INVISIBLE(Category.TITLE, "Unsichtbar", 0, Material.GLASS, "invisible"),
    TITLE_TAUNT(Category.TITLE, "Taunt-König", 0, Material.BARREL, "cheeky_barrel"),
    TITLE_HUNTER(Category.TITLE, "Jäger", 0, Material.IRON_SWORD, "hunter"),
    TITLE_VETERAN(Category.TITLE, "Veteran", 0, Material.NETHERITE_SWORD, "veteran"),
    TITLE_NINJA(Category.TITLE, "Ninja", 3000, Material.BLACK_DYE, null, null, null),
    TITLE_GHOST(Category.TITLE, "Geist", 2500, Material.PHANTOM_MEMBRANE, null, null, null),
    // Event-Kosmetik (Saison) – gibt es nur während des Events, wer eine Runde spielt, bekommt sie geschenkt
    FIND_SNOW(Category.FIND, "Schneegestöber", 0, Material.SNOWBALL, Season.Kind.WINTER),
    TAUNT_BELLS(Category.TAUNT, "Glöckchen", 0, Material.BELL, null, "taunt.bells", Sound.BLOCK_NOTE_BLOCK_CHIME, Season.Kind.WINTER, null),
    TRAIL_SNOW(Category.TRAIL, "Schneeflocken", 0, Material.POWDER_SNOW_BUCKET, Season.Kind.WINTER),
    TAUNT_SPOOKY(Category.TAUNT, "Gespenst", 0, Material.CARVED_PUMPKIN, null, "taunt.spooky", Sound.AMBIENT_CAVE, Season.Kind.HALLOWEEN, null),
    TRAIL_SOUL(Category.TRAIL, "Seelenspur", 0, Material.SOUL_LANTERN, Season.Kind.HALLOWEEN);

    public enum Category {
        WEAPON("Seeker-Waffen", Material.IRON_SWORD), TAUNT("Taunt-Sounds", Material.NOTE_BLOCK),
        FIND("Fund-Effekte", Material.FIREWORK_STAR), DANCE("Siegestänze", Material.FIREWORK_ROCKET),
        TRAIL("Spuren", Material.BLAZE_POWDER), TITLE("Titel", Material.NAME_TAG);

        public final String title;
        public final Material icon;

        Category(String title, Material icon) {
            this.title = title;
            this.icon = icon;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public Cosmetic fallback() {
            for (Cosmetic c : Cosmetic.values()) if (c.category == this && c.free()) return c;
            return null;
        }
    }

    public final Category category;
    public final String title;
    public final int price;
    public final Material icon;
    public final String model, sound;
    public final Sound fallbackSound;
    /** Nur während dieses Events erhältlich (geschenkt fürs Mitspielen) */
    public final Season.Kind season;
    /** Wird mit diesem Erfolg freigeschaltet */
    public final String achievement;

    Cosmetic(Category category, String title, int price, Material icon, String model, String sound, Sound fallbackSound) {
        this(category, title, price, icon, model, sound, fallbackSound, null, null);
    }

    Cosmetic(Category category, String title, int price, Material icon, String achievement) {
        this(category, title, price, icon, null, null, null, null, achievement);
    }

    Cosmetic(Category category, String title, int price, Material icon, Season.Kind season) {
        this(category, title, price, icon, null, null, null, season, null);
    }

    Cosmetic(Category category, String title, int price, Material icon, String model, String sound, Sound fallbackSound, Season.Kind season, String achievement) {
        this.category = category;
        this.title = title;
        this.price = price;
        this.icon = icon;
        this.model = model;
        this.sound = sound;
        this.fallbackSound = fallbackSound;
        this.season = season;
        this.achievement = achievement;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Standard (für alle) – nicht Event- oder Erfolgs-Kosmetik */
    public boolean free() {
        return price == 0 && season == null && achievement == null;
    }

    public boolean buyable() {
        return price > 0;
    }

    public static Cosmetic byId(String id) {
        if (id == null) return null;
        for (Cosmetic c : values()) if (c.id().equalsIgnoreCase(id)) return c;
        return null;
    }
}
