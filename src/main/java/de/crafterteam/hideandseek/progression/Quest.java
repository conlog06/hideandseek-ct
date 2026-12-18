package de.crafterteam.hideandseek.progression;

import de.crafterteam.hideandseek.stats.StatsRepository.Stat;
import org.bukkit.Material;

/** Tagesquests – jeden Tag 3 zufällige pro Spieler. Fortschritt zählt über die passende Statistik. */
public enum Quest {
    FIND_8("Finde 8 Hider", Stat.FINDS, 8, Material.IRON_SWORD),
    FIND_4("Finde 4 Hider", Stat.FINDS, 4, Material.STONE_SWORD),
    SURVIVE_2("Überlebe 2 Runden als Hider", Stat.HIDER_WINS, 2, Material.OAK_PLANKS),
    TAUNT_15("Taunte 15-mal", Stat.TAUNTS, 15, Material.NOTE_BLOCK),
    PLAY_3("Spiele 3 Runden", Stat.GAMES, 3, Material.CLOCK),
    PLAY_5("Spiele 5 Runden", Stat.GAMES, 5, Material.CLOCK),
    WIN_2("Gewinne 2 Runden", Stat.WINS, 2, Material.GOLD_INGOT),
    SEEKER_WIN_2("Gewinne 2-mal als Seeker", Stat.SEEKER_WINS, 2, Material.SPYGLASS),
    HIDE_300("Bleib insgesamt 5 Minuten versteckt", Stat.SURVIVED, 300, Material.BARREL);

    public final String title;
    public final Stat stat;
    public final int target;
    public final Material icon;

    Quest(String title, Stat stat, int target, Material icon) {
        this.title = title;
        this.stat = stat;
        this.target = target;
        this.icon = icon;
    }
}
