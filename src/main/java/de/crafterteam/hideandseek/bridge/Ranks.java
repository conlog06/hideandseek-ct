package de.crafterteam.hideandseek.bridge;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/** LuckPerms-Präfixe für Chat und Tab (per Reflection, ohne LuckPerms läuft alles ohne Präfix). */
public final class Ranks {

    private final HideAndSeek plugin;
    private Object luckPerms;
    private Method adapterOf, metaOf, prefixOf;
    private boolean tried;

    public Ranks(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    private void init() {
        if (tried) return;
        tried = true;
        if (Bukkit.getPluginManager().getPlugin("LuckPerms") == null) return;
        try {
            luckPerms = Class.forName("net.luckperms.api.LuckPermsProvider").getMethod("get").invoke(null);
            adapterOf = Class.forName("net.luckperms.api.LuckPerms").getMethod("getPlayerAdapter", Class.class);
            metaOf = Class.forName("net.luckperms.api.platform.PlayerAdapter").getMethod("getMetaData", Object.class);
            prefixOf = Class.forName("net.luckperms.api.cacheddata.CachedMetaData").getMethod("getPrefix");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            luckPerms = null;
            plugin.getLogger().warning("LuckPerms gefunden, aber die API passt nicht: " + e);
        }
    }

    /** Präfix als Text (Legacy-Farben), leer wenn keins. */
    public String rawPrefix(Player p) {
        init();
        if (luckPerms == null) return "";
        try {
            Object adapter = adapterOf.invoke(luckPerms, Player.class);
            Object meta = metaOf.invoke(adapter, p);
            Object prefix = prefixOf.invoke(meta);
            return prefix == null ? "" : prefix.toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "";
        }
    }

    public Component prefix(Player p) {
        String raw = rawPrefix(p);
        if (raw.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(raw.replace('§', '&'));
    }

    /** Name in der Tab-Liste: Präfix + Name + Clantag (BungeeSystem). */
    public void applyTab(Player p) {
        Component c = prefix(p).append(Component.text(p.getName()));
        String tag = plugin.bungee().clanTag(p.getUniqueId());
        if (tag != null && !tag.isBlank()) c = c.append(Msg.mm(" <dim>[<mut>" + Msg.esc(tag) + "<dim>]"));
        p.playerListName(c);
    }
}
