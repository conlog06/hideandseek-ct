package de.crafterteam.hideandseek.cosmetic;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.arena.Arena;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

/**
 * Saison-Events: Winter (1.12.–6.1.) und Halloween (15.10.–2.11.), oder fest per Config.
 * Während eines Events: XP-Bonus, Wetter-Partikel im Wartebereich, Hinweis in der Tab-Liste
 * und Event-Kosmetik, die jeder fürs Mitspielen geschenkt bekommt.
 */
public final class Season {

    public enum Kind {
        WINTER("<aqua>❄ Winter-Event", MonthDay.of(12, 1), MonthDay.of(1, 6)),
        HALLOWEEN("<gold>🎃 Halloween-Event", MonthDay.of(10, 15), MonthDay.of(11, 2));

        public final String label;
        final MonthDay from, to;

        Kind(String label, MonthDay from, MonthDay to) {
            this.label = label;
            this.from = from;
            this.to = to;
        }

        boolean contains(MonthDay d) {
            return from.isBefore(to) ? !d.isBefore(from) && !d.isAfter(to) : !d.isBefore(from) || !d.isAfter(to);
        }
    }

    private final HideAndSeek plugin;

    public Season(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::particles, 40L, 10L);
    }

    private Kind cached;
    private long cachedAt;

    /** Aktuelles Event oder null (eine Minute gecacht – wird pro Spieler und Sekunde abgefragt). */
    public Kind current() {
        long now = System.currentTimeMillis();
        if (now - cachedAt < 60_000L) return cached;
        cached = compute();
        cachedAt = now;
        return cached;
    }

    /** Nach /hs reload neu bestimmen. */
    public void invalidate() {
        cachedAt = 0;
    }

    private Kind compute() {
        String mode = plugin.getConfig().getString("season.mode", "auto").toLowerCase(Locale.ROOT);
        if (mode.equals("off")) return null;
        if (!mode.equals("auto")) {
            try {
                return Kind.valueOf(mode.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        MonthDay today = MonthDay.from(LocalDate.now(ZoneId.of("Europe/Berlin")));
        for (Kind k : Kind.values()) if (k.contains(today)) return k;
        return null;
    }

    public double xpMultiplier() {
        return current() == null ? 1.0 : Math.max(1.0, plugin.getConfig().getDouble("season.xp-multiplier", 1.5));
    }

    /** Text für Tab/Bossbar, leer ohne Event. */
    public String label() {
        Kind k = current();
        if (k == null) return "";
        double m = xpMultiplier();
        return k.label + (m > 1 ? " <dark_gray>· <yellow>" + (m == Math.floor(m) ? String.valueOf((int) m) : String.valueOf(m).replace('.', ',')) + "× XP" : "");
    }

    /** Nach einer Runde: Event-Kosmetik verschenken. */
    public void reward(UUID id, String name) {
        Kind k = current();
        if (k == null) return;
        for (Cosmetic c : Cosmetic.values()) {
            if (c.season != k) continue;
            var d = plugin.data().get(id);
            if (d != null && d.cosmetics.contains(c.id())) continue;
            plugin.cosmetics().give(id, name, c);
        }
    }

    private void particles() {
        Kind k = current();
        if (k == null || !plugin.getConfig().getBoolean("season.particles", true)) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Arena a = plugin.arenas().arena(p);
            if (a != null && (a.state().running() || a.state() == de.crafterteam.hideandseek.arena.ArenaState.ENDING)) continue;
            Location l = p.getLocation().add(0, 3, 0);
            if (k == Kind.WINTER) p.spawnParticle(Particle.SNOWFLAKE, l, 8, 4, 2, 4, 0);
            else p.spawnParticle(Particle.SOUL, l, 2, 4, 1, 4, 0);
        }
    }

    public void announce(Player p) {
        Kind k = current();
        if (k != null) Msg.send(p, label() + " <dim>– <mut>spiel eine Runde und hol dir die Event-Kosmetik!");
    }
}
