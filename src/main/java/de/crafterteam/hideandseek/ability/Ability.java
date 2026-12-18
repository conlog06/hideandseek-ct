package de.crafterteam.hideandseek.ability;

import de.crafterteam.hideandseek.game.Role;
import org.bukkit.Material;

import java.util.Locale;

/** Fähigkeiten (Hotbar). cooldown = Sekunden, -1 = einmal pro Runde. */
public enum Ability {
    TAUNT(Role.HIDER, 20, 0, Material.FIREWORK_STAR, "taunt", "<acc><b>Taunt", "Ton & Partikel an deinem Block", "+5 Coins"),
    DECOY(Role.HIDER, 45, 1, Material.ARMOR_STAND, "decoy", "<hid><b>Köder", "Stellt 20 s einen falschen Hider-Block ab"),
    SPRINT(Role.HIDER, 30, 2, Material.FEATHER, "sprint", "<hid><b>Sprint", "3 s Speed II"),
    BLOCKSWAP(Role.HIDER, -1, 3, Material.CHEST, "blockswap", "<hid><b>Blockwechsel", "Einmal pro Runde einen anderen Block wählen"),
    SONAR(Role.SEEKER, 25, 1, Material.HEART_OF_THE_SEA, "sonar", "<see><b>Sonar", "Zeigt die Entfernung zum nächsten Hider"),
    SCANNER(Role.SEEKER, 60, 2, Material.SPYGLASS, "scanner", "<see><b>Scanner", "8 Blöcke Umkreis: Hider-Blöcke leuchten 2 s"),
    FLARE(Role.SEEKER, 40, 3, Material.FIREWORK_ROCKET, "flare", "<see><b>Feuerwerk", "Funken an allen Hidern – ohne Position im Chat");

    public final Role role;
    public final int cooldown, slot;
    public final Material icon;
    public final String model, title;
    public final String[] lore;

    Ability(Role role, int cooldown, int slot, Material icon, String model, String title, String... lore) {
        this.role = role;
        this.cooldown = cooldown;
        this.slot = slot;
        this.icon = icon;
        this.model = model;
        this.title = title;
        this.lore = lore;
    }

    public String tag() {
        return "ab:" + name().toLowerCase(Locale.ROOT);
    }

    public static Ability byTag(String tag) {
        if (tag == null || !tag.startsWith("ab:")) return null;
        try {
            return valueOf(tag.substring(3).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
