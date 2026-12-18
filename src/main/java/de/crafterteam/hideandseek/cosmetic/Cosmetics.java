package de.crafterteam.hideandseek.cosmetic;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.progression.PlayerData;
import de.crafterteam.hideandseek.util.Gui;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Kosmetik-Shop (Coin-Senke ohne Pay-to-Win), Auswahl und die Effekte selbst. */
public final class Cosmetics {

    private final HideAndSeek plugin;

    public Cosmetics(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public boolean owns(PlayerData d, Cosmetic c) {
        return c.free() || d != null && d.cosmetics.contains(c.id());
    }

    /** Ausgewählte Kosmetik einer Kategorie (Standard, wenn nichts gewählt oder nicht im Besitz). */
    public Cosmetic selected(UUID id, Cosmetic.Category cat) {
        PlayerData d = plugin.data().get(id);
        if (d != null) {
            Cosmetic c = Cosmetic.byId(d.selected.get(cat.key()));
            if (c != null && c.category == cat && owns(d, c)) return c;
        }
        return cat.fallback();
    }

    /** Aus Lobby-Kisten/Season-Pass (Konsole): /hs cosmetic give &lt;spieler&gt; &lt;id&gt; */
    public void give(UUID id, String name, Cosmetic c) {
        plugin.data().edit(id, name, d -> {
            d.cosmetics.add(c.id());
            Player p = Bukkit.getPlayer(id);
            if (p != null) Msg.send(p, "<ok>Neue Kosmetik: <txt>" + c.title + " <dim>(" + c.category.title + ")");
        });
    }

    // ── Shop ─────────────────────────────────────────────────────

    public void openShop(Player p) {
        Gui gui = new Gui(3, "<dark_gray>HideAndSeek-Shop");
        int[] slots = {10, 12, 14, 16};
        int i = 0;
        for (Cosmetic.Category cat : Cosmetic.Category.values()) {
            Cosmetic sel = selected(p.getUniqueId(), cat);
            gui.set(slots[i++], Items.make(cat.icon, null, "<pri><b>" + cat.title, "<mut>Aktiv: <txt>" + sel.title, "", "<acc>Klicke zum Öffnen"),
                    pl -> openCategory(pl, cat));
        }
        balanceItem(p, gui, 22);
        gui.fill().open(p);
        plugin.pack().apply(p, gui.getInventory());
    }

    private void balanceItem(Player p, Gui gui, int slot) {
        gui.set(slot, Items.make(Material.SUNFLOWER, null, "<acc><b>Coins", "<mut>Wird geladen …"), null);
        plugin.coins().balance(p, v -> gui.set(slot, Items.make(Material.SUNFLOWER, null, "<acc><b>" + (v < 0 ? "?" : v) + " Coins",
                "<mut>Coins verdienst du in jeder Runde", "<dim>Guthaben: " + plugin.coins().mode()), null));
    }

    public void openCategory(Player p, Cosmetic.Category cat) {
        PlayerData d = plugin.data().get(p);
        Gui gui = new Gui(4, "<dark_gray>" + cat.title);
        Cosmetic sel = selected(p.getUniqueId(), cat);
        int slot = 10;
        for (Cosmetic c : Cosmetic.values()) {
            if (c.category != cat) continue;
            boolean owned = owns(d, c), active = c == sel;
            List<String> lore = new ArrayList<>();
            lore.add(c.free() ? "<mut>Standard" : "<mut>Preis: <acc>" + c.price + " Coins");
            lore.add("");
            lore.add(active ? "<ok>✔ Ausgewählt" : owned ? "<acc>Klicke zum Auswählen" : "<acc>Klicke zum Kaufen");
            if (cat == Cosmetic.Category.TAUNT && c.sound != null) lore.add("<dim>Beim Auswählen hörst du eine Probe");
            ItemStack icon = Items.glow(Items.make(c.icon, null, (owned ? "<ok>" : "<txt>") + c.title, lore.toArray(String[]::new)), active);
            if (c.model != null) Items.model(icon, c.model);
            gui.set(slot, icon, pl -> click(pl, c));
            slot++;
            if (slot % 9 == 8) slot += 2;
        }
        gui.set(27, Items.make(Material.ARROW, null, "<mut>Zurück"), this::openShop);
        balanceItem(p, gui, 31);
        gui.fill().open(p);
        plugin.pack().apply(p, gui.getInventory());
    }

    private void click(Player p, Cosmetic c) {
        PlayerData d = plugin.data().get(p);
        if (d == null) {
            Msg.send(p, "<bad>Deine Daten werden noch geladen.");
            return;
        }
        if (owns(d, c)) {
            d.selected.put(c.category.key(), c.id());
            d.markDirty();
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.2f);
            if (c.category == Cosmetic.Category.TAUNT) previewTaunt(p, c);
            openCategory(p, c.category);
            return;
        }
        plugin.coins().spend(p, c.price, "hideandseek_cosmetic", ok -> {
            if (!ok) {
                Msg.send(p, "<bad>Nicht genug Coins für <txt>" + c.title + "<bad> (" + c.price + ").");
                p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }
            PlayerData now = plugin.data().get(p);
            if (now == null) return;
            now.cosmetics.add(c.id());
            now.selected.put(c.category.key(), c.id());
            now.markDirty();
            Msg.send(p, "<ok>Gekauft: <txt>" + c.title + " <dim>(−" + c.price + " Coins)");
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            if (p.isOnline()) openCategory(p, c.category);
        });
    }

    private void previewTaunt(Player p, Cosmetic c) {
        if (c.sound != null) plugin.pack().playTo(p, p.getLocation(), c.sound, c.fallbackSound, 1f, 1f);
    }

    // ── Effekte ──────────────────────────────────────────────────

    /** Taunt-Sound an einer Stelle (für alle in der Nähe, mit/ohne Pack). */
    public void taunt(UUID hider, Location at, Sound[] defaults) {
        Cosmetic c = selected(hider, Cosmetic.Category.TAUNT);
        float pitch = 0.8f + ThreadLocalRandom.current().nextFloat() * 0.5f;
        if (c.sound != null) plugin.pack().play(at, c.sound, c.fallbackSound, 1.6f, pitch);
        else at.getWorld().playSound(at, defaults[ThreadLocalRandom.current().nextInt(defaults.length)], 1.6f, pitch);
    }

    /** Effekt, wenn ein Seeker einen Hider findet. */
    public void find(UUID seeker, Location at) {
        Cosmetic c = seeker == null ? Cosmetic.FIND_DEFAULT : selected(seeker, Cosmetic.Category.FIND);
        var w = at.getWorld();
        switch (c) {
            case FIND_CONFETTI -> {
                for (Color col : new Color[]{Color.RED, Color.YELLOW, Color.LIME, Color.AQUA, Color.FUCHSIA})
                    w.spawnParticle(Particle.DUST, at, 12, 0.6, 0.6, 0.6, 0, new Particle.DustOptions(col, 1.3f));
            }
            case FIND_HEARTS -> w.spawnParticle(Particle.HEART, at, 10, 0.5, 0.5, 0.5, 0);
            case FIND_LIGHTNING -> w.strikeLightningEffect(at);
            case FIND_SMOKE -> w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, at, 20, 0.4, 0.4, 0.4, 0.02);
            case FIND_FIREWORK -> firework(at, Color.ORANGE);
            default -> w.spawnParticle(Particle.FIREWORK, at, 40, 0.4, 0.6, 0.4, 0.05);
        }
        plugin.pack().play(at, "game.found", Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1.2f);
    }

    /** Siegestanz – einmal pro Aufruf (die Arena ruft das während der Endphase mehrmals auf). */
    public void dance(Player p, int step) {
        Cosmetic c = selected(p.getUniqueId(), Cosmetic.Category.DANCE);
        Location l = p.getLocation();
        switch (c) {
            case DANCE_FIREWORKS -> {
                if (step % 2 == 0) firework(l.clone().add(0, 1, 0), Color.fromRGB(ThreadLocalRandom.current().nextInt(0xFFFFFF)));
            }
            case DANCE_NOTES -> p.getWorld().spawnParticle(Particle.NOTE, l.clone().add(0, 2.2, 0), 6, 0.6, 0.3, 0.6, 1);
            case DANCE_TOTEM -> p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, l.clone().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.3);
            case DANCE_SPIN -> {
                Location r = l.clone();
                r.setYaw(l.getYaw() + 45);
                p.setRotation(r.getYaw(), l.getPitch());
                p.getWorld().spawnParticle(Particle.END_ROD, l.clone().add(0, 0.2, 0), 8, 0.5, 0.1, 0.5, 0.02);
            }
            default -> {
            }
        }
    }

    private static void firework(Location at, Color color) {
        at.getWorld().spawn(at, Firework.class, fw -> {
            FireworkMeta meta = fw.getFireworkMeta();
            meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(color).withFade(Color.WHITE).trail(true).build());
            meta.setPower(0);
            fw.setFireworkMeta(meta);
            fw.detonate();
        });
    }
}
