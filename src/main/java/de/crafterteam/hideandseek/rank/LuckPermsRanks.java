package de.crafterteam.hideandseek.rank;

import net.kyori.adventure.text.format.NamedTextColor;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import org.bukkit.entity.Player;

/**
 * Ränge aus LuckPerms (wie im LobbySystem): primäre Gruppe → Name, Prefix/Suffix aus den Meta-Daten,
 * Gewichtung → Sortierung (Priorität = 999 − Gewichtung), Namensfarbe = Meta "name-color" oder letzte Farbe im Prefix.
 * Wird nur geladen, wenn LuckPerms installiert ist.
 */
final class LuckPermsRanks {

    private final LuckPerms api = LuckPermsProvider.get();

    Rank rank(Player p) {
        User u = api.getPlayerAdapter(Player.class).getUser(p);
        String groupName = u.getPrimaryGroup();
        Group g = api.getGroupManager().getGroup(groupName);
        int weight = g == null ? 0 : g.getWeight().orElse(0);
        String display = g != null && g.getDisplayName() != null ? g.getDisplayName()
                : Character.toUpperCase(groupName.charAt(0)) + groupName.substring(1);
        CachedMetaData meta = u.getCachedData().getMetaData();
        String prefix = meta.getPrefix() == null ? "" : meta.getPrefix();
        String suffix = meta.getSuffix() == null ? "" : meta.getSuffix();
        String nameColor = meta.getMetaValue("name-color");
        NamedTextColor color = nameColor != null ? Rank.color(nameColor, NamedTextColor.WHITE) : Rank.lastColor(prefix, NamedTextColor.WHITE);
        return new Rank(display, Math.max(0, Math.min(999, 999 - weight)), prefix, suffix, color);
    }

    /** Hat der Spieler überhaupt einen LuckPerms-Prefix? (sonst ranks.json) */
    boolean hasPrefix(Player p) {
        User u = api.getPlayerAdapter(Player.class).getUser(p);
        String prefix = u.getCachedData().getMetaData().getPrefix();
        return prefix != null && !prefix.isBlank();
    }
}
