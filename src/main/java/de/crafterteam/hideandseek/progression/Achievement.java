package de.crafterteam.hideandseek.progression;

import de.crafterteam.hideandseek.stats.StatsRepository.Stat;
import org.bukkit.Material;

/** Erfolge. Mit stat = automatisch bei Erreichen der Summe, ohne stat = wird in der Runde vergeben. */
public enum Achievement {
    FIRST_FIND("Erster Fund", "Finde deinen ersten Hider", Material.WOODEN_SWORD, Stat.FINDS, 1),
    INVISIBLE("Unsichtbar", "Überlebe 10 Runden als Hider", Material.GLASS, Stat.HIDER_WINS, 10),
    SNIFFER("Spürnase", "Finde 5 Hider in einer Runde", Material.SPYGLASS, null, 0),
    CHEEKY_BARREL("Frecher Fass", "Taunte 50-mal", Material.BARREL, Stat.TAUNTS, 50),
    HUNTER("Jäger", "Finde insgesamt 100 Hider", Material.IRON_SWORD, Stat.FINDS, 100),
    REGULAR("Stammgast", "Spiele 50 Runden", Material.CLOCK, Stat.GAMES, 50),
    PATIENT("Geduldig", "Bleib 2 Minuten am Stück eingerastet", Material.COBWEB, Stat.LONGEST_HIDE, 120),
    LAST_ONE("Letzter Überlebender", "Gewinne als einziger übriger Hider", Material.TOTEM_OF_UNDYING, null, 0),
    EPIDEMIC("Seuche", "Finde als infizierter Seeker 3 Hider in einer Runde", Material.ZOMBIE_HEAD, null, 0),
    VETERAN("Veteran", "Gewinne 100 Runden", Material.NETHERITE_SWORD, Stat.WINS, 100);

    public final String title, description;
    public final Material icon;
    public final Stat stat;
    public final long target;

    Achievement(String title, String description, Material icon, Stat stat, long target) {
        this.title = title;
        this.description = description;
        this.icon = icon;
        this.stat = stat;
        this.target = target;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
