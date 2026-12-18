package de.crafterteam.hideandseek.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Texte & Farbpalette. Eigene Tags:
 * &lt;pri&gt; Türkis, &lt;acc&gt; Gold, &lt;ok&gt; Grün, &lt;bad&gt; Rot, &lt;info&gt; Hellblau, &lt;mut&gt; Grau,
 * &lt;dim&gt; Dunkelgrau, &lt;txt&gt; fast Weiß, &lt;hid&gt; Hider-Farbe, &lt;see&gt; Seeker-Farbe, &lt;logo&gt;.
 */
public final class Msg {

    public static final String PRIMARY = "#22D3EE";
    public static final String ACCENT = "#FBBF24";
    public static final String OK = "#4ADE80";
    public static final String BAD = "#F87171";
    public static final String INFO = "#60A5FA";
    public static final String MUTED = "#A1A1AA";
    public static final String DIM = "#52525B";
    public static final String TEXT = "#F4F4F5";
    public static final String HIDER = "#34D399";
    public static final String SEEKER = "#F97316";

    public static final String LOGO = "<bold><gradient:#22D3EE:#A78BFA>HideAndSeek</gradient></bold>";
    public static final String PREFIX = "<dim>[</dim><gradient:#22D3EE:#A78BFA>HS</gradient><dim>]</dim> <mut>";

    private static final TagResolver PALETTE = TagResolver.resolver(
            color("pri", PRIMARY), color("acc", ACCENT), color("ok", OK), color("bad", BAD), color("info", INFO),
            color("mut", MUTED), color("dim", DIM), color("txt", TEXT), color("hid", HIDER), color("see", SEEKER),
            Placeholder.parsed("logo", LOGO));

    private static final MiniMessage MM = MiniMessage.builder().editTags(b -> b.resolver(PALETTE)).build();

    private Msg() {
    }

    private static TagResolver color(String name, String hex) {
        return TagResolver.resolver(name, (args, ctx) -> Tag.styling(TextColor.fromHexString(hex)));
    }

    public static Component mm(String text) {
        return MM.deserialize(text);
    }

    /** Für Item-Namen und Lore: ohne Kursiv. */
    public static Component item(String text) {
        return MM.deserialize(text).decoration(TextDecoration.ITALIC, false);
    }

    public static void send(CommandSender to, String text) {
        to.sendMessage(MM.deserialize(PREFIX + text));
    }

    public static void bar(Player p, String text) {
        p.sendActionBar(MM.deserialize(text));
    }

    /** Fortschrittsbalken aus ▌-Zeichen */
    public static String progress(double fraction, int length, String color) {
        int filled = (int) Math.round(Math.max(0, Math.min(1, fraction)) * length);
        return "<" + color + ">" + "▌".repeat(filled) + "<dim>" + "▌".repeat(length - filled);
    }

    public static String esc(String raw) {
        return raw == null ? "" : MM.escapeTags(raw);
    }

    public static String time(int seconds) {
        seconds = Math.max(0, seconds);
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** "OAK_PLANKS" → "Oak Planks" */
    public static String pretty(Enum<?> e) {
        return pretty(e.name());
    }

    public static String pretty(String name) {
        StringBuilder b = new StringBuilder();
        for (String part : name.toLowerCase(java.util.Locale.ROOT).split("_")) {
            if (part.isEmpty()) continue;
            if (!b.isEmpty()) b.append(' ');
            b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return b.toString();
    }
}
