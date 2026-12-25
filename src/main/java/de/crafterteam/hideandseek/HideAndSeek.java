package de.crafterteam.hideandseek;

import de.crafterteam.hideandseek.arena.ArenaManager;
import de.crafterteam.hideandseek.arena.MapCopier;
import de.crafterteam.hideandseek.bridge.BungeeBridge;
import de.crafterteam.hideandseek.bridge.Coins;
import de.crafterteam.hideandseek.bridge.LobbyBridge;
import de.crafterteam.hideandseek.bridge.NetworkDb;
import de.crafterteam.hideandseek.rank.Ranks;
import de.crafterteam.hideandseek.rank.TabList;
import de.crafterteam.hideandseek.command.HsCommand;
import de.crafterteam.hideandseek.cosmetic.Cosmetics;
import de.crafterteam.hideandseek.game.GameListener;
import de.crafterteam.hideandseek.game.Kits;
import de.crafterteam.hideandseek.map.MapImporter;
import de.crafterteam.hideandseek.map.MapRegistry;
import de.crafterteam.hideandseek.map.SetupWizard;
import de.crafterteam.hideandseek.pack.ResourcePack;
import de.crafterteam.hideandseek.progression.DataStore;
import de.crafterteam.hideandseek.progression.Progression;
import de.crafterteam.hideandseek.stats.Rewards;
import de.crafterteam.hideandseek.stats.StatsRepository;
import de.crafterteam.hideandseek.update.Updater;
import de.crafterteam.hideandseek.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * HideAndSeek – Block-Verstecken für das CrafterTeam-Netzwerk.
 * Hider verwandeln sich in Blöcke der Map, Seeker müssen sie finden, bevor die Zeit abläuft.
 */
public final class HideAndSeek extends JavaPlugin {

    private MapRegistry maps;
    private MapImporter importer;
    private SetupWizard setup;
    private ArenaManager arenas;
    private StatsRepository stats;
    private Rewards rewards;
    private LobbyBridge lobby;
    private NetworkDb db;
    private BungeeBridge bungee;
    private Ranks ranks;
    private DataStore data;
    private Progression progression;
    private Cosmetics cosmetics;
    private Coins coins;
    private ResourcePack pack;
    private Updater updater;
    private TabList tab;
    private de.crafterteam.hideandseek.cosmetic.Season season;
    private de.crafterteam.hideandseek.game.Tutorial tutorial;
    private de.crafterteam.hideandseek.game.AfkWatch afk;
    private de.crafterteam.hideandseek.bridge.DashboardSync dashboard;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // gemeinsamer Server: MySQL-Zugangsdaten aus der Turnier-Config übernehmen (stehen dann nur an einer Stelle)
        if (de.crafterteam.hideandseek.bridge.TurnierHook.mysql(getConfig(), "mysql")) getConfig().set("mysql.enabled", true);
        Items.init(this);
        Kits.init(this);
        MapCopier.cleanup(this);

        lobby = new LobbyBridge(this);
        db = new NetworkDb(this);
        bungee = new BungeeBridge(this);
        ranks = new Ranks(this);
        stats = new StatsRepository(this);
        rewards = new Rewards(this);
        importer = new MapImporter(this);
        maps = new MapRegistry(this);
        setup = new SetupWizard(this);
        arenas = new ArenaManager(this);
        data = new DataStore(this);
        progression = new Progression(this);
        cosmetics = new Cosmetics(this);
        coins = new Coins(this);
        pack = new ResourcePack(this);
        updater = new Updater(this, getFile());
        tab = new TabList(this);
        season = new de.crafterteam.hideandseek.cosmetic.Season(this);
        tutorial = new de.crafterteam.hideandseek.game.Tutorial(this);
        afk = new de.crafterteam.hideandseek.game.AfkWatch(this);
        dashboard = new de.crafterteam.hideandseek.bridge.DashboardSync(this);

        db.start();
        stats.start();
        data.start();
        pack.start();
        updater.start();
        bungee.start();
        maps.load();
        arenas.start();

        getServer().getPluginManager().registerEvents(new GameListener(this), this);
        getServer().getPluginManager().registerEvents(setup, this);
        getServer().getPluginManager().registerEvents(pack, this);
        getServer().getPluginManager().registerEvents(tab, this);
        getServer().getPluginManager().registerEvents(afk, this);
        season.start();
        afk.start();
        cosmetics.start();
        PluginCommand cmd = getCommand("hs");
        if (cmd != null) {
            HsCommand hs = new HsCommand(this);
            cmd.setExecutor(hs);
            cmd.setTabCompleter(hs);
        }

        // Nach dem Serverstart: LobbySystem ist geladen, Welten dürfen erstellt werden
        Bukkit.getScheduler().runTask(this, () -> {
            lobby.init();
            ranks.start();
            tab.start();
            dashboard.start();
            maps.installBundled();
            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) de.crafterteam.hideandseek.bridge.Placeholders.hook(this);
            boolean shared = de.crafterteam.hideandseek.bridge.TurnierHook.shared();
            if (shared) getLogger().info("Gemeinsamer Server mit dem Turnier-Plugin erkannt – HideAndSeek übernimmt nur Spieler in seinen Arenen.");
            for (Player p : Bukkit.getOnlinePlayers()) {
                data.load(p);
                if (shared) continue;
                pack.send(p);
                arenas.onJoin(p);
            }
        });
        getLogger().info("HideAndSeek " + getPluginMeta().getVersion() + " – " + arenas.all().size() + " Arenen, " + maps.all().size() + " Maps.");
    }

    @Override
    public void onDisable() {
        if (setup != null) setup.finishAll();
        if (arenas != null) arenas.shutdown();
        if (stats != null) stats.flush();
        if (data != null) data.saveAll();
        if (pack != null) pack.stop();
        if (db != null) db.stop();
    }

    public MapRegistry maps() {
        return maps;
    }

    public MapImporter importer() {
        return importer;
    }

    public SetupWizard setup() {
        return setup;
    }

    public ArenaManager arenas() {
        return arenas;
    }

    public StatsRepository stats() {
        return stats;
    }

    public Rewards rewards() {
        return rewards;
    }

    public LobbyBridge lobby() {
        return lobby;
    }

    public NetworkDb db() {
        return db;
    }

    public BungeeBridge bungee() {
        return bungee;
    }

    public Ranks ranks() {
        return ranks;
    }

    public DataStore data() {
        return data;
    }

    public Progression progression() {
        return progression;
    }

    public Cosmetics cosmetics() {
        return cosmetics;
    }

    public Coins coins() {
        return coins;
    }

    public ResourcePack pack() {
        return pack;
    }

    public de.crafterteam.hideandseek.cosmetic.Season season() {
        return season;
    }

    public de.crafterteam.hideandseek.game.Tutorial tutorial() {
        return tutorial;
    }

    public TabList tab() {
        return tab;
    }

    public Updater updater() {
        return updater;
    }
}
