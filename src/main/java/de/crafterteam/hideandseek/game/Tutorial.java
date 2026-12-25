package de.crafterteam.hideandseek.game;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.progression.PlayerData;
import de.crafterteam.hideandseek.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Kurzes Tutorial beim ersten Besuch (Titel + Chat), jederzeit mit /hs tutorial. */
public final class Tutorial {

    private static final String[][] STEPS = {
            {"<pri><b>Willkommen!", "<mut>Hider werden zu Blöcken – Seeker suchen sie", "<txt>In <logo><txt> verwandeln sich die <hid>Hider<txt> in Blöcke der Map. Die <see>Seeker<txt> müssen sie finden, bevor die Zeit abläuft."},
            {"<hid><b>Als Hider", "<mut>Wähle deinen Block", "<txt>In der Versteckphase wählst du einen Block aus der Liste (Truhe in Slot 5). Nimm einen, der oft auf der Map vorkommt!"},
            {"<hid><b>Stillstehen", "<mut>Nach 4 s rastest du ein", "<txt>Bleib <acc>4 Sekunden<txt> stehen, dann bist du ein echter Block im Raster <dim>(„■ Solide“)<txt>. Bewegen löst dich wieder."},
            {"<see><b>Als Seeker", "<mut>Schlag verdächtige Blöcke", "<txt>Ein bewegter Block ist mit <acc>1 Treffer<txt> gefunden, ein eingerasteter mit <acc>2<txt>. Schläge auf echte Blöcke kosten dich ein Herz!"},
            {"<acc><b>Fähigkeiten", "<mut>Taunt, Köder, Sprint · Sonar, Scanner, Feuerwerk", "<txt>Hider: <acc>Taunt<txt> (+Coins), <acc>Köder<txt>, <acc>Sprint<txt>. Seeker: <acc>Sonar<txt>, <acc>Scanner<txt>, <acc>Feuerwerk<txt>. In den letzten 60 s müssen Hider regelmäßig tauntten."},
            {"<ok><b>Viel Spaß!", "<mut>/hs profil · /hs shop", "<txt>Coins, Level, Erfolge und Tagesquests gibt es in jeder Runde. Tutorial nochmal: <acc>/hs tutorial"}
    };

    private final HideAndSeek plugin;
    private final Set<UUID> running = new HashSet<>();

    public Tutorial(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    /** Beim ersten Besuch automatisch. */
    public void maybeStart(Player p, PlayerData d) {
        if (d == null || d.tutorialDone || !plugin.getConfig().getBoolean("tutorial.enabled", true)) return;
        if (d.stat(de.crafterteam.hideandseek.stats.StatsRepository.Stat.GAMES) >= 3) {
            // Erfahrene Spieler (vor dem Tutorial-Update) bekommen es nicht mehr ungefragt
            d.tutorialDone = true;
            d.markDirty();
            return;
        }
        d.tutorialDone = true;
        d.markDirty();
        Bukkit.getScheduler().runTaskLater(plugin, () -> start(p), 60L);
    }

    public void start(Player p) {
        if (!p.isOnline() || !running.add(p.getUniqueId())) return;
        for (int i = 0; i < STEPS.length; i++) {
            String[] s = STEPS[i];
            boolean last = i == STEPS.length - 1;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline()) {
                    running.remove(p.getUniqueId());
                    return;
                }
                var a = plugin.arenas().arena(p);
                if (a == null || !a.state().running())
                    p.showTitle(Title.title(Msg.mm(s[0]), Msg.mm(s[1]), Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(3200), Duration.ofMillis(400))));
                Msg.send(p, s[2]);
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.4f);
                if (last) running.remove(p.getUniqueId());
            }, i * 90L);
        }
    }
}
