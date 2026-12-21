package de.crafterteam.hideandseek.rank;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * Rang eines Spielers – wie im LobbySystem: Name, Priorität (0 = ganz oben), Prefix, Namensfarbe.
 * Prefix/Suffix dürfen MiniMessage, &amp;-Codes, §-Codes oder &amp;#hex enthalten.
 */
public record Rank(String name, int priority, String prefix, String suffix, NamedTextColor color) {

    public static final Rank DEFAULT = new Rank("Spieler", 99, "<gray>", "", NamedTextColor.GRAY);

    public Component prefixComponent() {
        return parse(prefix);
    }

    public Component suffixComponent() {
        return parse(suffix);
    }

    public static Component parse(String raw) {
        if (raw == null || raw.isEmpty()) return Component.empty();
        if (raw.indexOf('<') >= 0 && raw.indexOf('>') > raw.indexOf('<')) return MiniMessage.miniMessage().deserialize(raw);
        return LegacyComponentSerializer.builder().character('&').hexColors().build().deserialize(raw.replace('§', '&'));
    }

    private static final String[] NAMES = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold",
            "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};

    /** Farbname (red, dark_aqua, #hex …) → Teamfarbe. */
    public static NamedTextColor color(String s, NamedTextColor def) {
        if (s == null || s.isBlank()) return def;
        NamedTextColor named = NamedTextColor.NAMES.value(s.trim().toLowerCase(java.util.Locale.ROOT));
        if (named != null) return named;
        var hex = net.kyori.adventure.text.format.TextColor.fromHexString(s.startsWith("#") ? s : "#" + s);
        return hex == null ? def : NamedTextColor.nearestTo(hex);
    }

    /** Letzte Farbe im Prefix (&amp;c, §c oder &lt;red&gt;) – für die Namensfarbe. */
    public static NamedTextColor lastColor(String prefix, NamedTextColor def) {
        if (prefix == null) return def;
        String color = null;
        var m = java.util.regex.Pattern.compile("[&§]([0-9a-fA-F])").matcher(prefix);
        while (m.find()) color = NAMES[Integer.parseInt(m.group(1), 16)];
        var mm = java.util.regex.Pattern.compile("<(" + String.join("|", NAMES) + ")>").matcher(prefix);
        while (mm.find()) color = mm.group(1);
        return color(color, def);
    }
}
