package de.crafterteam.hideandseek.rank;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.crafterteam.hideandseek.HideAndSeek;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ränge im gleichen Look wie im ganzen Netzwerk:
 * <ol>
 *   <li>LuckPerms (Prefix, Suffix, Gewichtung, Meta „name-color“) – wenn installiert und der Spieler einen Prefix hat</li>
 *   <li>sonst die ranks.json des LobbySystems (plugins/LobbySystem/ranks.json, Rechte lobbysystem.rank.*)</li>
 *   <li>sonst die Standard-Ränge des LobbySystems (Owner … Spieler)</li>
 * </ol>
 */
public final class Ranks {

    private record JsonRank(String name, String permission, int priority, String prefix, NamedTextColor color) {
    }

    private final HideAndSeek plugin;
    private final Map<UUID, Rank> cache = new ConcurrentHashMap<>();
    private final List<JsonRank> jsonRanks = new ArrayList<>();
    private LuckPermsRanks luckPerms;
    private String source = "ranks.json";

    public Ranks(HideAndSeek plugin) {
        this.plugin = plugin;
    }

    public void start() {
        String mode = plugin.getConfig().getString("ranks.source", "auto").toLowerCase(Locale.ROOT);
        if (!mode.equals("lobbysystem") && Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            try {
                luckPerms = new LuckPermsRanks();
                source = "LuckPerms";
            } catch (Throwable t) {
                plugin.getLogger().warning("LuckPerms konnte nicht angebunden werden: " + t.getMessage());
            }
        }
        loadJson();
        plugin.getLogger().info("Ränge: " + source + (luckPerms != null ? " (Fallback ranks.json, " + jsonRanks.size() + " Ränge)" : " (" + jsonRanks.size() + " Ränge)"));
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
        }, 100L, 600L);
    }

    public String source() {
        return source;
    }

    private void loadJson() {
        jsonRanks.clear();
        File f = new File(plugin.getDataFolder().getParentFile(), "LobbySystem/ranks.json");
        if (f.isFile()) {
            try {
                JsonArray a = JsonParser.parseString(Files.readString(f.toPath(), StandardCharsets.UTF_8)).getAsJsonArray();
                for (JsonElement e : a) {
                    JsonObject o = e.getAsJsonObject();
                    String prefix = str(o, "prefix");
                    jsonRanks.add(new JsonRank(str(o, "name"), str(o, "permission"), o.has("priority") ? o.get("priority").getAsInt() : 99, prefix,
                            Rank.color(str(o, "color"), Rank.lastColor(prefix, NamedTextColor.GRAY))));
                }
                if (luckPerms == null) source = "LobbySystem/ranks.json";
            } catch (Exception ex) {
                plugin.getLogger().warning("LobbySystem/ranks.json nicht lesbar: " + ex.getMessage());
            }
        }
        if (jsonRanks.isEmpty()) {
            defaults();
            if (luckPerms == null) source = "Standard-Ränge (Rechte lobbysystem.rank.*)";
        }
        jsonRanks.sort(Comparator.comparingInt(JsonRank::priority));
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    /** Gleiche Standard-Ränge wie im LobbySystem. */
    private void defaults() {
        Object[][] d = {
                {"Owner", "owner", 0, "<gradient:#ff416c:#ff4b2b>ᴏᴡɴᴇʀ</gradient> <dark_gray>•</dark_gray> ", "dark_red"},
                {"Mallaga", "mallaga", 1, "<gradient:#00c6ff:#0072ff><b>ᴍᴀʟʟᴀɢᴀ</b></gradient> <dark_gray>•</dark_gray> ", "aqua"},
                {"Leitung", "leitung", 2, "<dark_red>ʟᴇɪᴛᴜɴɢ <dark_gray>•</dark_gray> ", "dark_red"},
                {"Admin", "admin", 3, "<red>ᴀᴅᴍɪɴ <dark_gray>•</dark_gray> ", "red"},
                {"Developer", "dev", 4, "<aqua>ᴅᴇᴠ <dark_gray>•</dark_gray> ", "aqua"},
                {"SrModerator", "srmod", 5, "<dark_green>ꜱʀ-ᴍᴏᴅ <dark_gray>•</dark_gray> ", "dark_green"},
                {"Moderator", "mod", 6, "<dark_green>ᴍᴏᴅ <dark_gray>•</dark_gray> ", "dark_green"},
                {"Supporter", "sup", 7, "<green>ꜱᴜᴘ <dark_gray>•</dark_gray> ", "green"},
                {"Builder", "builder", 8, "<yellow>ʙᴜɪʟᴅᴇʀ <dark_gray>•</dark_gray> ", "yellow"},
                {"Content", "content", 9, "<dark_purple>ᴄᴏɴᴛᴇɴᴛ <dark_gray>•</dark_gray> ", "dark_purple"},
                {"YouTuber", "youtuber", 10, "<red>ʏᴏᴜᴛᴜʙᴇʀ <dark_gray>•</dark_gray> ", "red"},
                {"Kek", "kek", 11, "<gradient:#c79081:#ffd27f><b>ᴋᴇᴋ</b></gradient> <dark_gray>•</dark_gray> ", "gold"},
                {"Legende", "legende", 12, "<gradient:#f9d423:#ff4e50>ʟᴇɢᴇɴᴅᴇ</gradient> <dark_gray>•</dark_gray> ", "gold"},
                {"Elite", "elite", 13, "<light_purple>ᴇʟɪᴛᴇ <dark_gray>•</dark_gray> ", "light_purple"},
                {"Premium+", "premiumplus", 14, "<gold>ᴘʀᴇᴍɪᴜᴍ+ <dark_gray>•</dark_gray> ", "gold"},
                {"Premium", "premium", 15, "<gold>ᴘʀᴇᴍɪᴜᴍ <dark_gray>•</dark_gray> ", "gold"},
                {"VIP", "vip", 16, "<green>ᴠɪᴘ <dark_gray>•</dark_gray> ", "green"},
        };
        for (Object[] r : d)
            jsonRanks.add(new JsonRank((String) r[0], "lobbysystem.rank." + r[1], (int) r[2], (String) r[3], Rank.color((String) r[4], NamedTextColor.WHITE)));
        jsonRanks.add(new JsonRank("Spieler", "", 99, "<gray>", NamedTextColor.GRAY));
    }

    /** Rang (aus dem Cache, wird regelmäßig aufgefrischt). */
    public Rank rank(Player p) {
        Rank r = cache.get(p.getUniqueId());
        return r != null ? r : refresh(p);
    }

    public Rank refresh(Player p) {
        Rank r = resolve(p);
        cache.put(p.getUniqueId(), r);
        return r;
    }

    public void forget(UUID id) {
        cache.remove(id);
    }

    private Rank resolve(Player p) {
        if (luckPerms != null) {
            try {
                if (luckPerms.hasPrefix(p) || jsonRanks.isEmpty()) return luckPerms.rank(p);
            } catch (Throwable ignored) {
                // LuckPerms noch nicht bereit
            }
        }
        for (JsonRank r : jsonRanks)
            if (r.permission() == null || r.permission().isBlank() || p.hasPermission(r.permission()))
                return new Rank(r.name(), r.priority(), r.prefix(), "", r.color());
        return Rank.DEFAULT;
    }

    // ── für Chat/Tab ─────────────────────────────────────────────

    public Component prefix(Player p) {
        return rank(p).prefixComponent();
    }

    /** Name in Rangfarbe */
    public Component name(Player p) {
        return Component.text(p.getName(), rank(p).color());
    }

    /** Suffix + Clantag (BungeeSystem) */
    public Component suffix(Player p) {
        Component s = rank(p).suffixComponent();
        String tag = plugin.bungee().clanTag(p.getUniqueId());
        if (tag == null || tag.isBlank()) return s;
        String fmt = plugin.getConfig().getString("ranks.clantag-format", " <dark_gray>[<yellow>{tag}<dark_gray>]");
        return s.append(Rank.parse(fmt.replace("{tag}", tag.replace("<", ""))));
    }

    /** Alter Einstieg (BungeeSystem-Clantag geändert) → Tab sofort neu. */
    public void applyTab(Player p) {
        plugin.tab().update(p);
    }
}
