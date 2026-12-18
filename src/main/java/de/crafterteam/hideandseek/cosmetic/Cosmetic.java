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
    DANCE_SPIN(Category.DANCE, "Pirouette", 1200, Material.FEATHER, null, null, null);

    public enum Category {
        WEAPON("Seeker-Waffen", Material.IRON_SWORD), TAUNT("Taunt-Sounds", Material.NOTE_BLOCK),
        FIND("Fund-Effekte", Material.FIREWORK_STAR), DANCE("Siegestänze", Material.FIREWORK_ROCKET);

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
            for (Cosmetic c : Cosmetic.values()) if (c.category == this && c.price == 0) return c;
            return null;
        }
    }

    public final Category category;
    public final String title;
    public final int price;
    public final Material icon;
    public final String model, sound;
    public final Sound fallbackSound;

    Cosmetic(Category category, String title, int price, Material icon, String model, String sound, Sound fallbackSound) {
        this.category = category;
        this.title = title;
        this.price = price;
        this.icon = icon;
        this.model = model;
        this.sound = sound;
        this.fallbackSound = fallbackSound;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean free() {
        return price == 0;
    }

    public static Cosmetic byId(String id) {
        if (id == null) return null;
        for (Cosmetic c : values()) if (c.id().equalsIgnoreCase(id)) return c;
        return null;
    }
}
