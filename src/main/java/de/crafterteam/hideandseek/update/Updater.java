package de.crafterteam.hideandseek.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

/**
 * Auto-Updater wie im LobbySystem: neueste GitHub-Release von conlog06/hideandseek-ct → plugins/update/&lt;aktuelle Jar&gt;.
 * Paper spielt das Update beim nächsten Neustart ein; beim Start wird die Jar nach der Version benannt.
 */
public final class Updater {

    private final HideAndSeek plugin;
    private final File jar;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build();
    private volatile String pending;

    public Updater(HideAndSeek plugin, File jar) {
        this.plugin = plugin;
        this.jar = jar;
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("updater.enabled", true)) return;
        renameJar();
        long period = Math.max(10, plugin.getConfig().getInt("updater.check-minutes", 30)) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> check(null), 20L * 60, period);
    }

    /** HideAndSeek-1.1.0.jar → HideAndSeek-1.5.0.jar, nachdem Paper das Update eingespielt hat (Linux kann geladene Jars umbenennen). */
    private void renameJar() {
        if (jar == null || !jar.isFile()) return;
        String want = "HideAndSeek-" + plugin.getPluginMeta().getVersion() + ".jar";
        if (jar.getName().equals(want) || !jar.getName().startsWith("HideAndSeek-")) return;
        Path dest = jar.toPath().resolveSibling(want);
        if (Files.exists(dest)) return;
        try {
            Files.move(jar.toPath(), dest);
            plugin.getLogger().info("Jar umbenannt: " + jar.getName() + " → " + want);
        } catch (Exception e) {
            plugin.getLogger().fine("Jar umbenennen nicht möglich: " + e.getMessage());
        }
    }

    public String pending() {
        return pending;
    }

    /** Prüfen (asynchron aufrufen). sender = Rückmeldung an einen Admin (oder null). */
    public void check(CommandSender sender) {
        String repo = plugin.getConfig().getString("updater.repo", "conlog06/hideandseek-ct");
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + repo + "/releases/latest"))
                    .header("Accept", "application/vnd.github+json").header("User-Agent", "HideAndSeek-Updater").timeout(Duration.ofSeconds(15)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new IllegalStateException("GitHub antwortet " + res.statusCode());
            JsonObject rel = JsonParser.parseString(res.body()).getAsJsonObject();
            String tag = rel.get("tag_name").getAsString().replaceFirst("^v", "");
            String current = plugin.getPluginMeta().getVersion();
            if (compare(tag, current) <= 0 || tag.equals(pending)) {
                reply(sender, "<ok>HideAndSeek ist aktuell <dim>(" + current + (pending != null ? ", " + pending + " wartet auf Neustart" : "") + ")");
                return;
            }
            String url = null;
            for (JsonElement a : rel.getAsJsonArray("assets")) {
                String name = a.getAsJsonObject().get("name").getAsString();
                if (name.startsWith("HideAndSeek-") && name.endsWith(".jar")) url = a.getAsJsonObject().get("browser_download_url").getAsString();
            }
            if (url == null) throw new IllegalStateException("keine Jar in Release " + tag);
            File updateDir = new File(plugin.getDataFolder().getParentFile(), "update");
            updateDir.mkdirs();
            Path tmp = new File(updateDir, jar.getName() + ".part").toPath();
            HttpResponse<Path> dl = http.send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "HideAndSeek-Updater").build(),
                    HttpResponse.BodyHandlers.ofFile(tmp));
            if (dl.statusCode() != 200) throw new IllegalStateException("Download " + dl.statusCode());
            Files.move(tmp, new File(updateDir, jar.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
            pending = tag;
            plugin.getLogger().info("Update " + tag + " heruntergeladen – wird beim nächsten Neustart eingespielt.");
            reply(sender, "<ok>Update <txt>" + tag + "<ok> heruntergeladen – wird beim nächsten Neustart eingespielt.");
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (Player p : Bukkit.getOnlinePlayers())
                    if (p.hasPermission("hideandseek.admin")) Msg.send(p, "<acc>HideAndSeek " + tag + " <mut>ist bereit – Neustart spielt es ein.");
            });
        } catch (Exception e) {
            plugin.getLogger().fine("Update-Prüfung: " + e.getMessage());
            reply(sender, "<bad>Update-Prüfung fehlgeschlagen: " + Msg.esc(String.valueOf(e.getMessage())));
        }
    }

    private void reply(CommandSender s, String text) {
        if (s != null) Bukkit.getScheduler().runTask(plugin, () -> Msg.send(s, text));
    }

    static int compare(String a, String b) {
        String[] x = a.split("[.-]"), y = b.split("[.-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
