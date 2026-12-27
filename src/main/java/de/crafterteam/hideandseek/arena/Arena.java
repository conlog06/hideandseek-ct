package de.crafterteam.hideandseek.arena;

import de.crafterteam.hideandseek.HideAndSeek;
import de.crafterteam.hideandseek.disguise.BlockMenu;
import de.crafterteam.hideandseek.disguise.Disguise;
import de.crafterteam.hideandseek.disguise.DisguiseManager;
import de.crafterteam.hideandseek.game.Board;
import de.crafterteam.hideandseek.game.GamePlayer;
import de.crafterteam.hideandseek.game.Kits;
import de.crafterteam.hideandseek.game.Role;
import de.crafterteam.hideandseek.game.RoleAssigner;
import de.crafterteam.hideandseek.game.Visibility;
import de.crafterteam.hideandseek.game.WinCheck;
import de.crafterteam.hideandseek.map.GameMap;
import de.crafterteam.hideandseek.stats.Rewards;
import de.crafterteam.hideandseek.stats.StatsRepository.Stat;
import de.crafterteam.hideandseek.util.Gui;
import de.crafterteam.hideandseek.util.Items;
import de.crafterteam.hideandseek.util.Loc;
import de.crafterteam.hideandseek.util.Msg;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Eine Runde: Wartebereich → Countdown (Map wird kopiert) → Versteckphase → Suchphase → Ende.
 * Ein gemeinsamer Tick-Task pro Arena (Verwandlungen jeden Tick, Ablauf jede Sekunde).
 */
public final class Arena {

    private static final Sound[] TAUNTS = {Sound.ENTITY_CAT_AMBIENT, Sound.ENTITY_CHICKEN_AMBIENT, Sound.ENTITY_VILLAGER_YES,
            Sound.BLOCK_NOTE_BLOCK_BELL, Sound.ENTITY_GOAT_SCREAMING_AMBIENT, Sound.ENTITY_PARROT_AMBIENT, Sound.ENTITY_FOX_AMBIENT};

    private final HideAndSeek plugin;
    private final int id;
    private final Map<UUID, GamePlayer> players = new LinkedHashMap<>();
    private final DisguiseManager disguises = new DisguiseManager(this);
    private final BossBar bar = BossBar.bossBar(Msg.mm(""), 1f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
    private ArenaState state = ArenaState.WAITING;
    private GameMap map, lastMap;
    private World world;
    private boolean loading, forced, infection, tauntWindow;
    private int timer, round, ticks, phaseLength;
    private long seekStart;
    private final int taskId;
    /** Map-Abstimmung: bis zu 3 Maps, entschieden 10 s vor Start */
    private final List<GameMap> candidates = new ArrayList<>();
    private final List<UUID> winners = new ArrayList<>();
    /** Private Runde (null = öffentliche Arena) */
    private PrivateRound priv;
    private int danceStep;

    public Arena(HideAndSeek plugin, int id) {
        this.plugin = plugin;
        this.id = id;
        this.taskId = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L).getTaskId();
    }

    // ── Getter ───────────────────────────────────────────────────

    public HideAndSeek plugin() {
        return plugin;
    }

    public int id() {
        return id;
    }

    public ArenaState state() {
        return state;
    }

    public GameMap map() {
        return map;
    }

    public World world() {
        return world;
    }

    public DisguiseManager disguises() {
        return disguises;
    }

    public boolean infection() {
        return infection;
    }

    public GamePlayer gp(UUID id) {
        return players.get(id);
    }

    public Collection<GamePlayer> players() {
        return players.values();
    }

    public int playerCount() {
        return players.size();
    }

    public int maxPlayers() {
        return Math.max(2, plugin.getConfig().getInt("max-players", 24));
    }

    public PrivateRound privateRound() {
        return priv;
    }

    public void makePrivate(PrivateRound p) {
        this.priv = p;
    }

    /** Zählt für Statistiken & Belohnungen? (private Runden nur, wenn private.rewards an ist) */
    public boolean ranked() {
        return priv == null || plugin.getConfig().getBoolean("private.rewards", false);
    }

    private int hideTime() {
        return priv != null && priv.hideTime > 0 ? priv.hideTime : cfg("hide-time", 30);
    }

    private int seekTime() {
        return priv != null && priv.seekTime > 0 ? priv.seekTime : cfg("seek-time", 300);
    }

    public int minPlayers() {
        if (priv != null) return 2;
        return Math.max(2, plugin.getConfig().getInt("min-players", 4));
    }

    public boolean hasRoom() {
        return players.size() < maxPlayers();
    }

    /** Online-Spieler dieser Arena (ohne Spieler mit gehaltenem Platz). */
    public List<Player> online() {
        List<Player> l = new ArrayList<>();
        for (GamePlayer gp : players.values()) {
            if (gp.offline) continue;
            Player p = Bukkit.getPlayer(gp.id);
            if (p != null) l.add(p);
        }
        return l;
    }

    public boolean hasOffline(UUID id) {
        GamePlayer gp = players.get(id);
        return gp != null && gp.offline;
    }

    private int cfg(String key, int def) {
        return plugin.getConfig().getInt(key, def);
    }

    private void broadcast(String text) {
        for (Player p : online()) Msg.send(p, text);
    }

    private void title(Player p, String title, String sub) {
        p.showTitle(Title.title(Msg.mm(title), Msg.mm(sub),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2200), Duration.ofMillis(500))));
    }

    // ── Beitreten / Verlassen ────────────────────────────────────

    /** In den Wartebereich. */
    public boolean join(Player p) {
        if (!state.joinable() || !hasRoom() || players.containsKey(p.getUniqueId())) return false;
        if (priv != null && !priv.mayJoin(p)) return false;
        if (!hasMap()) pickMap();
        GamePlayer gp = new GamePlayer(p);
        var data = plugin.data().get(p);
        if (data != null && data.preferredRole != null && p.hasPermission("hideandseek.pass.role")) {
            try {
                gp.prefer = Role.valueOf(data.preferredRole);
            } catch (IllegalArgumentException ignored) {
            }
        }
        players.put(p.getUniqueId(), gp);
        plugin.arenas().index(p, this);
        p.teleport(plugin.arenas().waitingLobby());
        giveWaitingKit(p);
        p.showBossBar(bar);
        broadcast("<ok>+ <txt>" + Msg.esc(p.getName()) + " <dim>(" + players.size() + "/" + maxPlayers() + ")");
        if (!hasMap()) Msg.send(p, "<bad>Es ist noch keine Map spielbar. <mut>Ein Admin muss eine einrichten (/hs maps).");
        Visibility.refresh(plugin);
        updateBoards();
        return true;
    }

    /** Runde läuft schon: als Zuschauer dazu. */
    public boolean spectate(Player p) {
        if (!state.running() || world == null || players.containsKey(p.getUniqueId())) return false;
        GamePlayer gp = new GamePlayer(p);
        gp.role = Role.SPECTATOR;
        players.put(p.getUniqueId(), gp);
        plugin.arenas().index(p, this);
        Kits.spectator(p);
        p.teleport(map.hiderSpawn().in(world));
        p.showBossBar(bar);
        disguises.sendFakesTo(p);
        Msg.send(p, "<mut>Du schaust Arena <txt>#" + id + "<mut> zu – in der nächsten Runde spielst du mit. <dim>Spielern folgen: <txt>/hs spec");
        Visibility.refresh(plugin);
        updateBoards();
        return true;
    }

    /** Verlassen (Befehl, Item, Kick). Der Aufrufer bringt den Spieler danach in die Lobby. */
    public void leave(Player p) {
        GamePlayer gp = players.remove(p.getUniqueId());
        plugin.arenas().unindex(p.getUniqueId());
        p.hideBossBar(bar);
        Board.remove(p);
        if (gp == null) return;
        Disguise d = disguises.remove(p.getUniqueId());
        if (state.running() && gp.hider()) {
            recordHide(gp, d);
            broadcast("<hid>" + Msg.esc(gp.name) + " <mut>hat die Runde verlassen.");
        } else if (state.joinable()) {
            broadcast("<bad>- <txt>" + Msg.esc(gp.name) + " <dim>(" + players.size() + "/" + maxPlayers() + ")");
        }
        afterLeave();
    }

    /** Verbindungsabbruch: in der Runde wird der Platz gehalten (Rejoin). */
    public void quit(Player p) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null) return;
        if (state.running() && (gp.hider() || gp.seeker())) {
            gp.offline = true;
            gp.offlineSince = System.currentTimeMillis();
            gp.lastLocation = p.getLocation();
            Disguise d = disguises.remove(p.getUniqueId());
            if (d != null) gp.block = d.material();
            plugin.arenas().unindex(p.getUniqueId());
            Board.remove(p);
            broadcast("<mut>" + Msg.esc(gp.name) + " hat die Verbindung verloren <dim>(" + cfg("rejoin-seconds", 30) + " s Rejoin)");
            Visibility.refresh(plugin);
            return;
        }
        leave(p);
    }

    /** Zurück nach Verbindungsabbruch. */
    public void rejoin(Player p) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null || !gp.offline) return;
        gp.offline = false;
        plugin.arenas().index(p, this);
        p.showBossBar(bar);
        Location to = gp.lastLocation != null && world != null && world.equals(gp.lastLocation.getWorld()) ? gp.lastLocation
                : (gp.hider() ? map.hiderSpawn() : map.seekerSpawn()).in(world);
        p.teleport(to);
        if (gp.hider()) {
            Kits.hider(p, state == ArenaState.HIDING);
            disguises.apply(p, gp.block != null ? gp.block : randomBlock());
        } else {
            Kits.seeker(p, state == ArenaState.SEEKING);
            if (state == ArenaState.HIDING) freezeSeeker(p);
        }
        disguises.sendFakesTo(p);
        broadcast("<ok>" + Msg.esc(gp.name) + " ist zurück.");
        Visibility.refresh(plugin);
        updateBoards();
    }

    private void afterLeave() {
        if (priv != null && players.isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (players.isEmpty()) plugin.arenas().closePrivate(this);
            });
            return;
        }
        if (state.running()) checkWin(false);
        else if (state == ArenaState.COUNTDOWN && players.size() < minPlayers() && !forced) cancelCountdown();
        if (players.isEmpty() && state == ArenaState.ENDING) timer = Math.min(timer, 1);
        Visibility.refresh(plugin);
        updateBoards();
    }

    // ── Ablauf ───────────────────────────────────────────────────

    private void tick() {
        ticks++;
        if (state.running() && world != null) {
            try {
                disguises.tick();
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Arena " + id + " Tick: " + e);
            }
        }
        if (state == ArenaState.ENDING && ticks % 10 == 0 && !winners.isEmpty()) {
            danceStep++;
            for (UUID w : winners) {
                Player p = Bukkit.getPlayer(w);
                if (p != null && world != null && p.getWorld().equals(world)) plugin.cosmetics().dance(p, danceStep);
            }
        }
        if (ticks % 20 == 0) {
            try {
                second();
            } catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Arena " + id + " Sekunde", e);
            }
        }
    }

    private void second() {
        expireOffline();
        switch (state) {
            case WAITING -> {
                if (!hasMap() && !players.isEmpty()) pickMap();
                if (hasMap() && players.size() >= minPlayers() && priv == null) startCountdown(cfg("countdown", 30));
            }
            case COUNTDOWN -> {
                if (!hasMap()) {
                    // Keine spielbare Map mehr (z. B. Laden fehlgeschlagen)
                    state = ArenaState.WAITING;
                    broadcast("<bad>Keine spielbare Map – Countdown abgebrochen.");
                    break;
                }
                if (!players.isEmpty() && players.size() >= maxPlayers()) timer = Math.min(timer, cfg("countdown-full", 10));
                timer--;
                if (map == null && timer <= 10) decideMap();
                if (timer <= 0) {
                    if (map == null) decideMap();
                    if (world == null) {
                        timer = 1;
                        if (!loading) loadWorld();
                        for (Player p : online()) Msg.bar(p, "<acc>Map wird geladen …");
                    } else startHiding();
                } else if (timer <= 5 || timer == 10) {
                    for (Player p : online()) {
                        title(p, "<pri>" + timer, map == null ? "<mut>Map-Abstimmung läuft" : "<mut>Map: <txt>" + Msg.esc(map.name()));
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                    }
                }
            }
            case HIDING -> {
                timer--;
                if (timer <= 0) startSeeking();
                else if (timer <= 3) for (Player p : online()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.8f);
            }
            case SEEKING -> {
                timer--;
                forcedTaunts();
                endgameHints();
                antiCamping();
                if (timer == 60) broadcast("<acc>Noch 1 Minute!");
                checkWin(timer <= 0);
            }
            case ENDING -> {
                timer--;
                if (timer <= 0) finish();
            }
        }
        updateBar();
        updateBoards();
    }

    private void expireOffline() {
        if (!state.running()) return;
        long limit = cfg("rejoin-seconds", 30) * 1000L, now = System.currentTimeMillis();
        List<GamePlayer> gone = new ArrayList<>();
        for (GamePlayer gp : players.values()) if (gp.offline && now - gp.offlineSince > limit) gone.add(gp);
        for (GamePlayer gp : gone) {
            players.remove(gp.id);
            if (gp.hider()) {
                if (ranked()) plugin.stats().add(gp.id, gp.name, Stat.FOUND, 1);
                broadcast("<hid>" + Msg.esc(gp.name) + " <mut>ist nicht zurückgekommen und zählt als gefunden.");
            }
        }
        if (!gone.isEmpty()) afterLeave();
    }

    /** Bis zu 3 spielbare Maps zur Abstimmung (möglichst nicht die letzte). Nur eine Map → steht direkt fest. */
    /** Neue Map-Auswahl (auch nach Änderung der privaten Einstellungen). */
    public void pickMap() {
        candidates.clear();
        List<GameMap> l = new ArrayList<>(plugin.maps().playable());
        java.util.Collections.shuffle(l);
        if (l.size() > 1 && lastMap != null) l.removeIf(m -> m.id().equals(lastMap.id()));
        for (GameMap m : l) if (candidates.size() < 3) candidates.add(m);
        if (priv != null && priv.mapId != null) {
            GameMap fixed = plugin.maps().get(priv.mapId);
            if (fixed != null && plugin.maps().playable(fixed)) {
                candidates.clear();
                candidates.add(fixed);
            }
        } else if (candidates.size() > 1) {
            // Gut bewertete Maps kommen öfter in die Abstimmung
            candidates.clear();
            candidates.addAll(plugin.maps().weightedPick(l, 3));
        }
        map = candidates.size() == 1 ? candidates.getFirst() : null;
        for (GamePlayer gp : players.values()) gp.voteMap = null;
    }

    public boolean hasMap() {
        return map != null || !candidates.isEmpty();
    }

    public List<GameMap> candidates() {
        return candidates;
    }

    /** Abstimmung auswerten (Gleichstand = Zufall) und die Map laden. */
    private void decideMap() {
        if (map != null) return;
        candidates.removeIf(m -> !plugin.maps().playable(m));
        if (candidates.isEmpty()) {
            pickMap();
            if (candidates.isEmpty()) return;
            if (map != null) {
                loadWorld();
                return;
            }
        }
        Map<String, Integer> votes = new java.util.HashMap<>();
        for (GamePlayer gp : players.values()) if (gp.voteMap != null) votes.merge(gp.voteMap, 1, Integer::sum);
        int best = -1;
        List<GameMap> top = new ArrayList<>();
        for (GameMap m : candidates) {
            int v = votes.getOrDefault(m.id(), 0);
            if (v > best) {
                best = v;
                top.clear();
            }
            if (v == best) top.add(m);
        }
        map = top.get(ThreadLocalRandom.current().nextInt(top.size()));
        broadcast("<mut>Map: <txt><b>" + Msg.esc(map.name()) + "</b> <dim>(" + best + (best == 1 ? " Stimme)" : " Stimmen)"));
        loadWorld();
        for (Player p : online()) giveWaitingKit(p);
    }

    private void giveWaitingKit(Player p) {
        Kits.waiting(p, plugin.getConfig().getBoolean("mode-vote", true), map == null && candidates.size() > 1, map != null);
    }

    public void openMapVote(Player p) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null || map != null || candidates.size() < 2) {
            Msg.send(p, "<mut>Die Map steht schon fest.");
            return;
        }
        Gui gui = new Gui(3, "<dark_gray>Map-Abstimmung");
        Map<String, Integer> votes = new java.util.HashMap<>();
        for (GamePlayer o : players.values()) if (o.voteMap != null) votes.merge(o.voteMap, 1, Integer::sum);
        int[] slots = {11, 13, 15};
        for (int i = 0; i < candidates.size() && i < 3; i++) {
            GameMap m = candidates.get(i);
            boolean mine = m.id().equals(gp.voteMap);
            Material icon = m.blocks().isEmpty() ? Material.FILLED_MAP : m.blocks().getFirst();
            gui.set(slots[i], Items.glow(Items.make(icon.isItem() ? icon : Material.FILLED_MAP, null, "<txt><b>" + Msg.esc(m.name()),
                    "<mut>Stimmen: <txt>" + votes.getOrDefault(m.id(), 0), "<mut>Blöcke: <txt>" + m.blocks().size(),
                    "<mut>Bewertung: <txt>" + Math.round(plugin.maps().score(m) * 100) + " % <dim>(" + plugin.maps().rating(m)[0] + " 👍 · " + plugin.maps().rating(m)[1] + " 👎)", "",
                    mine ? "<ok>Deine Stimme" : "<acc>Klicke zum Abstimmen"), mine), pl -> {
                GamePlayer g = players.get(pl.getUniqueId());
                if (g == null || map != null) return;
                g.voteMap = m.id();
                pl.closeInventory();
                pl.playSound(pl.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
                Msg.send(pl, "<mut>Stimme für <txt>" + Msg.esc(m.name()) + "<mut> gezählt.");
                updateBoards();
            });
        }
        gui.fill().open(p);
    }

    /** Rollen-Pass: Seeker/Hider bevorzugen. */
    public void openRolePass(Player p) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null || !p.hasPermission("hideandseek.pass.role")) return;
        Gui gui = new Gui(3, "<dark_gray>Rollen-Pass");
        Role[] roles = {Role.HIDER, null, Role.SEEKER};
        int[] slots = {11, 13, 15};
        for (int i = 0; i < 3; i++) {
            Role r = roles[i];
            boolean sel = gp.prefer == r;
            String name = r == null ? "<txt><b>Egal" : r.label();
            Material icon = r == Role.HIDER ? Material.OAK_PLANKS : r == Role.SEEKER ? Material.IRON_SWORD : Material.GRAY_DYE;
            gui.set(slots[i], Items.glow(Items.make(icon, null, name, sel ? "<ok>Ausgewählt" : "<acc>Klicke zum Bevorzugen"), sel), pl -> {
                GamePlayer g = players.get(pl.getUniqueId());
                if (g == null) return;
                g.prefer = r;
                plugin.data().edit(pl.getUniqueId(), pl.getName(), d -> d.preferredRole = r == null ? null : r.name());
                pl.closeInventory();
                Msg.send(pl, "<mut>Bevorzugte Rolle: " + (r == null ? "<txt>egal" : r.label()));
            });
        }
        gui.fill().open(p);
    }

    /** Private Runde starten (Besitzer). */
    public void privateStart(Player p) {
        if (priv == null) return;
        if (!p.getUniqueId().equals(priv.owner) && !p.hasPermission("hideandseek.admin")) {
            Msg.send(p, "<bad>Nur " + Msg.esc(priv.ownerName) + " kann die Runde starten.");
            return;
        }
        if (!state.joinable()) {
            Msg.send(p, "<mut>Die Runde läuft schon.");
            return;
        }
        if (players.size() < 2) {
            Msg.send(p, "<bad>Mindestens 2 Spieler. <mut>Lade Freunde ein: <txt>/hs private invite <Name>");
            return;
        }
        if (!hasMap()) pickMap();
        if (!hasMap()) {
            Msg.send(p, "<bad>Keine spielbare Map.");
            return;
        }
        if (state == ArenaState.WAITING) startCountdown(10);
        else timer = Math.min(timer, 10);
    }

    /** VIP-Start: Countdown auf 10 Sekunden. */
    public void quickStart(Player p) {
        if (!p.hasPermission("hideandseek.vipstart")) return;
        if (state == ArenaState.WAITING) {
            Msg.send(p, "<bad>Es fehlen noch Spieler <dim>(" + players.size() + "/" + minPlayers() + ")");
            return;
        }
        if (state != ArenaState.COUNTDOWN || timer <= 10) {
            Msg.send(p, "<mut>Die Runde startet sowieso gleich.");
            return;
        }
        timer = 10;
        broadcast("<acc>" + Msg.esc(p.getName()) + " <mut>hat den Schnellstart benutzt.");
    }

    void startCountdown(int seconds) {
        state = ArenaState.COUNTDOWN;
        timer = seconds;
        phaseLength = seconds;
        if (map != null) loadWorld();
        broadcast("<ok>Genug Spieler! <mut>Die Runde startet in <txt>" + seconds + " s"
                + (map != null ? "<mut> auf <txt>" + Msg.esc(map.name()) + "<mut>." : "<mut> – stimmt jetzt über die Map ab!"));
    }

    private void cancelCountdown() {
        state = ArenaState.WAITING;
        broadcast("<bad>Zu wenige Spieler – Countdown abgebrochen.");
    }

    /** Admin: sofort starten (ab 2 Spielern). */
    public boolean forceStart() {
        if (!state.joinable() || players.size() < 2) return false;
        if (!hasMap()) pickMap();
        if (map == null) decideMap();
        if (map == null) return false;
        forced = true;
        if (state == ArenaState.WAITING) startCountdown(5);
        else timer = Math.min(timer, 5);
        return true;
    }

    private void loadWorld() {
        if (world != null || loading || map == null) return;
        if (!plugin.maps().playable(map)) {
            map = plugin.maps().random(null);
            if (map == null) {
                candidates.clear();
                return;
            }
        }
        loading = true;
        round++;
        GameMap m = map;
        MapCopier.prepare(plugin, m, MapCopier.PREFIX + id + "_" + round, w -> {
            loading = false;
            if (w == null) {
                broadcast("<bad>Die Map " + Msg.esc(m.name()) + " konnte nicht geladen werden – nehme eine andere.");
                lastMap = m;
                map = plugin.maps().random(m);
                return;
            }
            if (map != m || !state.joinable()) {
                MapCopier.discard(plugin, w);
                return;
            }
            world = w;
        });
    }

    private void startHiding() {
        state = ArenaState.HIDING;
        timer = hideTime();
        phaseLength = timer;
        forced = false;
        tauntWindow = false;
        // Modus: Abstimmung, Gleichstand = Standard
        int yes = 0, no = 0;
        for (GamePlayer gp : players.values()) {
            if (gp.voteInfection == null) continue;
            if (gp.voteInfection) yes++;
            else no++;
        }
        infection = yes == no ? plugin.getConfig().getBoolean("infection", true) : yes > no;
        if (priv != null && priv.infection != null) infection = priv.infection;
        List<GamePlayer> list = new ArrayList<>();
        for (GamePlayer gp : players.values()) {
            gp.resetRound();
            if (Bukkit.getPlayer(gp.id) != null) list.add(gp);
        }
        RoleAssigner.assign(list, cfg("seeker-ratio", 6));
        long now = System.currentTimeMillis();
        for (GamePlayer gp : list) {
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null) continue;
            p.closeInventory();
            if (gp.hider()) {
                p.teleport(map.hiderSpawn().in(world));
                Kits.hider(p, true);
                Material fav = null;
                var data = plugin.data().get(p);
                if (data != null && data.favoriteBlock != null && p.hasPermission("hideandseek.pass.block")) fav = Material.matchMaterial(data.favoriteBlock);
                Material m = gp.block != null && map.blocks().contains(gp.block) ? gp.block
                        : fav != null && map.blocks().contains(fav) ? fav : randomBlock();
                gp.block = m;
                disguises.apply(p, m);
                gp.hideStart = now;
                title(p, "<hid><b>Verstecke dich!", "<mut>Du bist ein Block – bleib stehen, um einzurasten");
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (p.isOnline() && state == ArenaState.HIDING && gp.hider()) BlockMenu.open(this, p);
                }, 10L);
            } else {
                p.teleport(map.seekerSpawn().in(world));
                Kits.seeker(p, false);
                freezeSeeker(p);
                title(p, "<see><b>Du bist Seeker", "<mut>In " + timer + " s geht die Suche los");
            }
        }
        broadcast("<mut>Modus: <txt>" + (infection ? "Infektion <dim>(Gefundene suchen mit)" : "Klassisch <dim>(Gefundene schauen zu)")
                + " <dim>· <hid>" + WinCheck.hiders(players.values()) + " Hider <dim>vs <see>" + WinCheck.seekers(players.values()) + " Seeker");
        Visibility.refresh(plugin);
    }

    private void freezeSeeker(Player p) {
        int ticks = (timer + 1) * 20;
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, ticks, 0, false, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 10, false, false, false));
    }

    private void startSeeking() {
        state = ArenaState.SEEKING;
        timer = seekTime();
        phaseLength = timer;
        seekStart = System.currentTimeMillis();
        for (int[] b : map.openOnSeek()) world.getBlockAt(b[0], b[1], b[2]).setType(Material.AIR, false);
        for (GamePlayer gp : players.values()) {
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null || gp.offline) continue;
            if (gp.seeker()) {
                if (map.seekerRelease() != null) p.teleport(map.seekerRelease().in(world));
                Kits.seeker(p, true);
                title(p, "<see><b>Los geht's!", "<mut>Finde alle Hider-Blöcke");
            } else if (gp.hider()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Gui) p.closeInventory();
                Kits.hider(p, false);
                title(p, "", "<see>Die Seeker sind los!");
            }
            plugin.pack().playTo(p, p.getLocation(), "game.start", Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.4f);
        }
    }

    private void checkWin(boolean timeUp) {
        if (!state.running()) return;
        if (state == ArenaState.HIDING) {
            // In der Versteckphase nur abbrechen, wenn eine Seite leer ist
            if (WinCheck.hiders(players.values()) == 0 || WinCheck.seekers(players.values()) == 0) end(WinCheck.check(players.values(), true));
            return;
        }
        Role winner = WinCheck.check(players.values(), timeUp);
        if (winner != null) end(winner);
    }

    // ── Spielaktionen ────────────────────────────────────────────

    public void chooseBlock(Player p, Material m) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null || map == null || !map.blocks().contains(m)) return;
        if (state.joinable()) {
            // Block-Pass: Wunschblock vorab
            if (!p.hasPermission("hideandseek.pass.block")) return;
            gp.block = m;
            plugin.data().edit(p.getUniqueId(), p.getName(), d -> d.favoriteBlock = m.name());
            Msg.send(p, "<mut>Wunschblock: <hid>" + Msg.pretty(m) + " <dim>(wenn du Hider wirst)");
            return;
        }
        if (!gp.hider()) return;
        if (state == ArenaState.SEEKING) {
            if (gp.swapUsed) {
                Msg.send(p, "<bad>Blockwechsel schon benutzt.");
                return;
            }
            gp.swapUsed = true;
            p.getInventory().setItem(de.crafterteam.hideandseek.ability.Ability.BLOCKSWAP.slot, null);
        } else if (state != ArenaState.HIDING) return;
        gp.block = m;
        disguises.apply(p, m);
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1.2f);
        Msg.send(p, "<mut>Du bist jetzt <hid>" + Msg.pretty(m) + "<mut>.");
    }

    private Material randomBlock() {
        List<Material> l = map.blocks();
        return l.isEmpty() ? Material.OAK_PLANKS : l.get(ThreadLocalRandom.current().nextInt(l.size()));
    }

    public void openVote(Player p) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null || !state.joinable()) return;
        Gui gui = new Gui(3, "<dark_gray>Modus wählen");
        gui.set(11, Items.glow(Items.make(Material.ZOMBIE_HEAD, null, "<see><b>Infektion",
                "<mut>Gefundene Hider werden Seeker", "", Boolean.TRUE.equals(gp.voteInfection) ? "<ok>Deine Stimme" : "<acc>Klicke zum Abstimmen"),
                Boolean.TRUE.equals(gp.voteInfection)), pl -> vote(pl, true));
        gui.set(15, Items.glow(Items.make(Material.SPYGLASS, null, "<hid><b>Klassisch",
                "<mut>Feste Seeker, Gefundene schauen zu", "", Boolean.FALSE.equals(gp.voteInfection) ? "<ok>Deine Stimme" : "<acc>Klicke zum Abstimmen"),
                Boolean.FALSE.equals(gp.voteInfection)), pl -> vote(pl, false));
        gui.fill().open(p);
    }

    private void vote(Player p, boolean inf) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null) return;
        gp.voteInfection = inf;
        p.closeInventory();
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
        Msg.send(p, "<mut>Stimme für <txt>" + (inf ? "Infektion" : "Klassisch") + "<mut> gezählt.");
    }

    /** Linksklick/Angriff eines Seekers. attackedHitbox = getroffene Interaction (oder null), clicked = echter Block (oder null). */
    public void swing(Player seeker, Disguise attacked, Block clicked) {
        if (state != ArenaState.SEEKING) return;
        GamePlayer gp = players.get(seeker.getUniqueId());
        if (gp == null || !gp.seeker()) return;
        long now = System.currentTimeMillis();
        if (now < gp.stunnedUntil) {
            Msg.bar(seeker, "<bad>Du bist betäubt!");
            return;
        }
        if (now - gp.lastSwing < 200) return;
        gp.lastSwing = now;
        Disguise d = attacked != null ? attacked : disguises.target(seeker, plugin.getConfig().getDouble("seeker.reach", 3.5));
        if (d != null) {
            hit(seeker, gp, d);
            return;
        }
        if (clicked != null && !clicked.isEmpty() && !clicked.isPassable()) miss(seeker, gp);
    }

    private void hit(Player seeker, GamePlayer sgp, Disguise d) {
        Location c = d.center();
        if (d.decoy()) {
            disguises.remove(d.owner());
            if (c != null) c.getWorld().spawnParticle(Particle.POOF, c, 25, 0.3, 0.3, 0.3, 0.05);
            seeker.playSound(seeker.getLocation(), Sound.ENTITY_CHICKEN_EGG, 1f, 0.6f);
            Msg.bar(seeker, "<acc>Nur ein Köder!");
            Player owner = d.decoyOwner() == null ? null : Bukkit.getPlayer(d.decoyOwner());
            if (owner != null) Msg.bar(owner, "<ok>Dein Köder hat " + Msg.esc(seeker.getName()) + " reingelegt!");
            return;
        }
        GamePlayer hider = players.get(d.owner());
        if (hider == null || !hider.hider()) return;
        if (d.solid()) {
            // Solider Block: 1. Treffer enttarnt, 2. Treffer findet
            disguises.unsolid(d);
            seeker.playSound(seeker.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.6f);
            if (c != null) c.getWorld().spawnParticle(Particle.CRIT, c, 20, 0.3, 0.3, 0.3, 0.1);
            Player hp = Bukkit.getPlayer(hider.id);
            if (hp != null) {
                title(hp, "", "<bad>Getroffen! <mut>Lauf!");
                hp.playSound(hp.getLocation(), Sound.ENTITY_PLAYER_HURT, 1f, 1f);
            }
            Msg.bar(seeker, "<acc>Treffer! <mut>Noch einmal, um ihn zu finden");
            return;
        }
        found(hider, seeker, sgp);
    }

    private void miss(Player seeker, GamePlayer gp) {
        if (!plugin.getConfig().getBoolean("seeker.miss-penalty", true)) return;
        long now = System.currentTimeMillis();
        if (now - gp.lastMiss < 400) return;
        gp.lastMiss = now;
        double health = seeker.getHealth() - 2;
        if (health <= 0.5) {
            var max = seeker.getAttribute(Attribute.MAX_HEALTH);
            seeker.setHealth(max == null ? 20 : max.getValue());
            int secs = cfg("seeker.stun-seconds", 5);
            gp.stunnedUntil = now + secs * 1000L;
            seeker.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, secs * 20, 3, false, false, false));
            seeker.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, secs * 20, 0, false, false, false));
            title(seeker, "<bad><b>Betäubt!", "<mut>Zu viel daneben geschlagen – " + secs + " s Pause");
            seeker.playSound(seeker.getLocation(), Sound.ENTITY_PLAYER_ATTACK_NODAMAGE, 1f, 0.5f);
        } else {
            seeker.setHealth(health);
            seeker.playSound(seeker.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.6f, 1.2f);
            Msg.bar(seeker, "<bad>Daneben! <mut>−1 Herz");
        }
    }

    private void found(GamePlayer hider, Player seeker, GamePlayer sgp) {
        if (hider.found) return;
        hider.found = true;
        Disguise d = disguises.remove(hider.id);
        Location at = d != null && d.center() != null ? d.center() : null;
        recordHide(hider, d);
        if (ranked()) plugin.stats().add(hider.id, hider.name, Stat.FOUND, 1);
        if (sgp != null && seeker != null) {
            sgp.finds++;
            if (ranked()) {
                plugin.stats().add(sgp.id, sgp.name, Stat.FINDS, 1);
                plugin.rewards().give(sgp.id, sgp.name, Rewards.Kind.FIND);
            }
            if (sgp.finds >= 5) plugin.progression().award(sgp.id, de.crafterteam.hideandseek.progression.Achievement.SNIFFER);
            if (!sgp.startSeeker && sgp.finds >= 3) plugin.progression().award(sgp.id, de.crafterteam.hideandseek.progression.Achievement.EPIDEMIC);
        }
        Player hp = Bukkit.getPlayer(hider.id);
        if (at == null && hp != null) at = hp.getLocation();
        if (at != null) plugin.cosmetics().find(seeker == null ? null : seeker.getUniqueId(), at);
        if (infection) {
            hider.role = Role.SEEKER;
            if (hp != null) {
                Kits.seeker(hp, true);
                title(hp, "<see><b>Gefunden!", "<mut>Jetzt suchst du mit");
            }
        } else {
            hider.role = Role.SPECTATOR;
            if (hp != null) {
                Kits.spectator(hp);
                title(hp, "<bad><b>Gefunden!", "<mut>Du schaust jetzt zu");
                Msg.send(hp, "<mut>Spielern folgen: <txt>/hs spec");
            }
        }
        int left = WinCheck.hiders(players.values());
        broadcast((seeker != null ? "<see>" + Msg.esc(seeker.getName()) + " <mut>hat " : "") + "<hid>" + Msg.esc(hider.name)
                + (seeker != null ? " <mut>gefunden!" : " <mut>wurde gefunden!") + " <dim>(" + left + " Hider übrig)");
        Visibility.refresh(plugin);
        updateBoards();
        checkWin(false);
    }

    private void recordHide(GamePlayer gp, Disguise d) {
        if (gp.hideStart > 0) {
            if (ranked()) plugin.stats().add(gp.id, gp.name, Stat.SURVIVED, (System.currentTimeMillis() - gp.hideStart) / 1000);
            gp.hideStart = 0;
        }
        if (d != null && d.longestSolidMs() > gp.roundLongest) gp.roundLongest = d.longestSolidMs();
        if (d != null && d.longestSolidMs() > 0 && ranked()) plugin.stats().add(gp.id, gp.name, Stat.LONGEST_HIDE, d.longestSolidMs() / 1000);
    }

    /** Taunt: Geräusch & Partikel am eigenen Block. forced = automatisch in den letzten Sekunden. */
    public void taunt(Player p, boolean forced) {
        GamePlayer gp = players.get(p.getUniqueId());
        Disguise d = disguises.get(p.getUniqueId());
        if (gp == null || !gp.hider() || d == null || !state.running()) return;
        long now = System.currentTimeMillis();
        if (!forced && now < gp.tauntReady) {
            Msg.bar(p, "<bad>Taunt wieder in " + ((gp.tauntReady - now) / 1000 + 1) + " s");
            return;
        }
        Location c = d.center();
        if (c == null) return;
        plugin.cosmetics().taunt(gp.id, c, TAUNTS);
        c.getWorld().spawnParticle(Particle.NOTE, c.clone().add(0, 0.8, 0), 6, 0.3, 0.2, 0.3, 1);
        gp.lastTaunt = now;
        if (forced) {
            Msg.bar(p, "<acc>Automatischer Taunt! <mut>Taunte selbst, dann gibt es Coins.");
            return;
        }
        int cd = cfg("taunt.cooldown", 20);
        gp.tauntReady = now + cd * 1000L;
        p.setCooldown(Material.FIREWORK_STAR, cd * 20);
        gp.ready.put(de.crafterteam.hideandseek.ability.Ability.TAUNT, gp.tauntReady);
        if (state == ArenaState.SEEKING) {
            gp.taunts++;
            if (!ranked()) return;
            plugin.stats().add(gp.id, gp.name, Stat.TAUNTS, 1);
            plugin.rewards().give(gp.id, gp.name, Rewards.Kind.TAUNT);
            Msg.bar(p, "<acc>Taunt! <mut>+" + plugin.getConfig().getInt("rewards.taunt.coins", 5) + " Coins");
        }
    }

    private void forcedTaunts() {
        int window = cfg("taunt.forced-last-seconds", 60);
        if (window <= 0 || timer > window) return;
        long now = System.currentTimeMillis(), interval = cfg("taunt.forced-interval", 15) * 1000L;
        if (!tauntWindow) {
            tauntWindow = true;
            for (GamePlayer gp : players.values()) if (gp.hider()) gp.lastTaunt = Math.max(gp.lastTaunt, now);
            broadcast("<acc>Letzte " + window + " Sekunden: <mut>Hider müssen alle " + interval / 1000 + " s taunten!");
            return;
        }
        for (GamePlayer gp : players.values()) {
            if (!gp.hider() || gp.offline) continue;
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null) continue;
            if (now - gp.lastTaunt >= interval) taunt(p, true);
        }
    }

    private static boolean won(Role winner, GamePlayer gp) {
        return winner == Role.HIDER ? gp.hider() : gp.seeker();
    }

    // ── Endspiel-Hilfe & Anti-Camping ────────────────────────────

    /** Nur noch wenige Hider und wenig Zeit: ihre Blöcke funkeln kurz auf. */
    private void endgameHints() {
        if (!plugin.getConfig().getBoolean("endgame.enabled", true)) return;
        int maxHiders = cfg("endgame.max-hiders", 2), last = cfg("endgame.last-seconds", 60), every = Math.max(5, cfg("endgame.interval", 20));
        if (timer > last || timer <= 0 || timer % every != 0 || WinCheck.hiders(players.values()) > maxHiders) return;
        int shown = 0;
        for (Disguise d : disguises.all()) {
            if (d.decoy()) continue;
            Location c = d.center();
            if (c == null) continue;
            c.getWorld().spawnParticle(Particle.END_ROD, c.clone().add(0, 0.6, 0), 30, 0.3, 0.6, 0.3, 0.02);
            c.getWorld().playSound(c, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 1.4f);
            shown++;
        }
        if (shown > 0) for (GamePlayer gp : players.values()) {
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null) continue;
            if (gp.seeker()) Msg.bar(p, "<see>Endspiel! <mut>Die letzten Hider funkeln – schau dich um!");
            else if (gp.hider()) Msg.bar(p, "<acc>Endspiel! <mut>Dein Block hat gerade gefunkelt.");
        }
    }

    /** Wer zu lange im selben Bereich bleibt, muss öfter taunten. */
    private void antiCamping() {
        if (!plugin.getConfig().getBoolean("camping.enabled", true)) return;
        double radius = plugin.getConfig().getDouble("camping.radius", 4);
        long limit = cfg("camping.seconds", 120) * 1000L, every = Math.max(5, cfg("camping.interval", 20)) * 1000L;
        long now = System.currentTimeMillis();
        for (GamePlayer gp : players.values()) {
            if (!gp.hider() || gp.offline) continue;
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null) continue;
            Location l = p.getLocation();
            if (gp.campAnchor == null || !gp.campAnchor.getWorld().equals(l.getWorld()) || gp.campAnchor.distanceSquared(l) > radius * radius) {
                gp.campAnchor = l;
                gp.campSince = now;
                continue;
            }
            if (now - gp.campSince < limit) continue;
            if (gp.campWarned == 0) {
                gp.campWarned = now;
                title(p, "", "<acc>Du campst! <mut>Such dir ein neues Versteck");
                continue;
            }
            if (now - gp.campWarned >= every) {
                gp.campWarned = now;
                taunt(p, true);
                Msg.bar(p, "<acc>Camping-Taunt! <mut>Bewege dich mindestens " + (int) radius + " Blöcke weit.");
            }
        }
        for (GamePlayer gp : players.values()) if (gp.campAnchor != null && now - gp.campSince < limit) gp.campWarned = 0;
    }

    // ── Rundenrückblick & Map-Bewertung ──────────────────────────

    private void recap() {
        GamePlayer hide = null, finder = null, taunter = null;
        for (GamePlayer gp : players.values()) {
            if (gp.roundLongest > 0 && (hide == null || gp.roundLongest > hide.roundLongest)) hide = gp;
            if (gp.finds > 0 && (finder == null || gp.finds > finder.finds)) finder = gp;
            if (gp.taunts > 0 && (taunter == null || gp.taunts > taunter.taunts)) taunter = gp;
        }
        if (hide == null && finder == null && taunter == null) return;
        List<String> lines = new ArrayList<>();
        lines.add("<dim>────── <pri><b>Rückblick</b> <dim>──────");
        if (hide != null) lines.add("<hid>🧱 Längstes Versteck <dim>» <txt>" + Msg.esc(hide.name) + " <dim>(" + hide.roundLongest / 1000 + " s)");
        if (finder != null) lines.add("<see>🔍 Meiste Funde <dim>» <txt>" + Msg.esc(finder.name) + " <dim>(" + finder.finds + ")");
        if (taunter != null) lines.add("<acc>🔔 Frechster Taunter <dim>» <txt>" + Msg.esc(taunter.name) + " <dim>(" + taunter.taunts + ")");
        for (Player p : online()) for (String l : lines) p.sendMessage(Msg.mm(l));
    }

    private void askRating() {
        if (map == null || !plugin.getConfig().getBoolean("map-rating", true)) return;
        String id = map.id();
        var msg = Msg.mm("<mut>Wie fandest du <txt>" + Msg.esc(map.name()) + "<mut>? ")
                .append(Msg.mm("<ok><b>[👍]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/hs rate " + id + " up"))
                        .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Msg.mm("<ok>Gute Map"))))
                .append(Msg.mm(" "))
                .append(Msg.mm("<bad><b>[👎]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/hs rate " + id + " down"))
                        .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Msg.mm("<bad>Nicht so gut"))));
        for (Player p : online()) {
            plugin.arenas().allowRating(p.getUniqueId(), id);
            p.sendMessage(msg);
        }
    }

    // ── Zuschauer ────────────────────────────────────────────────

    /** Zuschauer-Menü: einem Spieler folgen (Hider: zu ihrem Block teleportieren). */
    public void openSpectate(Player p) {
        GamePlayer me = players.get(p.getUniqueId());
        if (me == null || p.getGameMode() != GameMode.SPECTATOR || world == null) {
            Msg.send(p, "<bad>Nur als Zuschauer in einer laufenden Runde.");
            return;
        }
        Gui gui = new Gui(3, "<dark_gray>Zuschauen");
        int slot = 0;
        for (GamePlayer gp : players.values()) {
            if (slot >= 27 || gp.offline || gp.id.equals(p.getUniqueId()) || !(gp.hider() || gp.seeker())) continue;
            Player t = Bukkit.getPlayer(gp.id);
            if (t == null) continue;
            org.bukkit.inventory.ItemStack head = new org.bukkit.inventory.ItemStack(Material.PLAYER_HEAD);
            head.editMeta(org.bukkit.inventory.meta.SkullMeta.class, m -> {
                m.setOwningPlayer(t);
                m.displayName(Msg.item(gp.role.label() + " <txt>" + Msg.esc(gp.name)));
                Disguise d = disguises.get(gp.id);
                m.lore(List.of(Msg.item(d != null ? "<mut>Block: <txt>" + Msg.pretty(d.material()) : "<mut>Seeker"),
                        Msg.item("<acc>Klicke zum Folgen")));
            });
            gui.set(slot++, head, pl -> {
                Player target = Bukkit.getPlayer(gp.id);
                if (target == null || pl.getGameMode() != GameMode.SPECTATOR) return;
                pl.closeInventory();
                Disguise d = disguises.get(gp.id);
                if (d != null && d.center() != null) {
                    pl.setSpectatorTarget(null);
                    pl.teleport(d.center().clone().add(0, 1.5, -2).setDirection(new org.bukkit.util.Vector(0, -0.5, 1)));
                    Msg.bar(pl, "<mut>Du schaust <hid>" + Msg.esc(gp.name) + " <mut>zu");
                } else {
                    pl.teleport(target.getLocation());
                    pl.setSpectatorTarget(target);
                    Msg.bar(pl, "<mut>Du folgst <see>" + Msg.esc(gp.name) + " <dim>(Schleichen = loslassen)");
                }
            });
        }
        gui.fill().open(p);
    }

    // ── Fähigkeiten ──────────────────────────────────────────────

    public void ability(Player p, de.crafterteam.hideandseek.ability.Ability a) {
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null || !state.running()) return;
        if (a.role == Role.HIDER ? !gp.hider() : !gp.seeker()) return;
        switch (a) {
            case TAUNT -> {
                taunt(p, false);
                return;
            }
            case BLOCKSWAP -> {
                if (state == ArenaState.HIDING || !gp.swapUsed) BlockMenu.open(this, p);
                else Msg.send(p, "<bad>Blockwechsel schon benutzt.");
                return;
            }
            default -> {
            }
        }
        if (a.role == Role.SEEKER && state != ArenaState.SEEKING) {
            Msg.bar(p, "<bad>Erst in der Suchphase");
            return;
        }
        long now = System.currentTimeMillis();
        Long ready = gp.ready.get(a);
        if (ready != null && now < ready) {
            Msg.bar(p, "<bad>" + Msg.pretty(a.name()) + " wieder in " + ((ready - now) / 1000 + 1) + " s");
            return;
        }
        boolean ok = switch (a) {
            case DECOY -> decoy(p);
            case SPRINT -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1, false, false, true));
                p.playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.7f, 1.3f);
                yield true;
            }
            case SONAR -> sonar(p);
            case SCANNER -> scanner(p);
            case FLARE -> flare(p);
            default -> false;
        };
        if (!ok) return;
        gp.ready.put(a, now + a.cooldown * 1000L);
        p.setCooldown(a.icon, a.cooldown * 20);
    }

    private boolean decoy(Player p) {
        Disguise d = disguises.get(p.getUniqueId());
        Material m = d != null ? d.material() : randomBlock();
        Block feet = p.getLocation().getBlock();
        org.bukkit.block.BlockFace[] faces = {org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.EAST,
                org.bukkit.block.BlockFace.SOUTH, org.bukkit.block.BlockFace.WEST};
        BoundingBox border = map.border();
        for (org.bukkit.block.BlockFace f : faces) {
            Block b = feet.getRelative(f);
            if (border != null && !border.contains(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5)) continue;
            if (!b.getRelative(org.bukkit.block.BlockFace.DOWN).getType().isSolid()) continue;
            if (b.getLocation().add(0.5, 0, 0.5).distanceSquared(p.getLocation()) < 0.5) continue;
            if (disguises.addDecoy(p, m, b, 20_000L)) {
                p.playSound(p.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.4f);
                Msg.bar(p, "<ok>Köder steht für 20 s");
                return true;
            }
        }
        Msg.bar(p, "<bad>Kein Platz für einen Köder neben dir");
        return false;
    }

    private boolean sonar(Player p) {
        double best = Double.MAX_VALUE;
        for (Disguise d : disguises.all()) {
            if (d.decoy()) continue;
            Location c = d.center();
            if (c == null || !c.getWorld().equals(p.getWorld())) continue;
            best = Math.min(best, c.distance(p.getLocation()));
        }
        if (best == Double.MAX_VALUE) {
            Msg.bar(p, "<mut>Sonar: kein Hider in Reichweite");
            return true;
        }
        int m = (int) Math.round(best);
        Msg.bar(p, "<see>Sonar: <txt>nächster Hider ~" + m + " m");
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BIT, 1f, (float) Math.max(0.5, 2.0 - best / 20));
        return true;
    }

    private boolean scanner(Player p) {
        int found = 0;
        for (Disguise d : disguises.all()) {
            if (d.decoy()) continue;
            Location c = d.center();
            if (c == null || !c.getWorld().equals(p.getWorld()) || c.distanceSquared(p.getLocation()) > 64) continue;
            found++;
            Location at = d.solid() ? d.solidBlock().getLocation() : c.clone().add(-0.5, -0.5, -0.5);
            at.setYaw(0);
            at.setPitch(0);
            org.bukkit.entity.BlockDisplay glow = p.getWorld().spawn(at, org.bukkit.entity.BlockDisplay.class, e -> {
                e.setBlock(d.material().createBlockData());
                e.setGlowing(true);
                e.setGlowColorOverride(org.bukkit.Color.ORANGE);
                e.setPersistent(false);
            });
            for (Player o : p.getWorld().getPlayers()) if (!o.equals(p)) o.hideEntity(plugin, glow);
            Bukkit.getScheduler().runTaskLater(plugin, glow::remove, 40L);
        }
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, 1.6f);
        Msg.bar(p, found == 0 ? "<mut>Scanner: nichts im Umkreis von 8 Blöcken" : "<see>Scanner: <txt>" + found + " Hider in der Nähe!");
        return true;
    }

    private boolean flare(Player p) {
        for (Disguise d : disguises.all()) {
            if (d.decoy()) continue;
            Location c = d.center();
            if (c == null) continue;
            c.getWorld().spawnParticle(Particle.FIREWORK, c.clone().add(0, 0.7, 0), 25, 0.3, 0.5, 0.3, 0.08);
            c.getWorld().playSound(c, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.8f, 1.2f);
        }
        broadcast("<see>" + Msg.esc(p.getName()) + " <mut>hat ein Feuerwerk gezündet – haltet Ausschau!");
        return true;
    }

    // ── Bewegung (Grenze, Seeker-Käfig, Teleport-Platten) ────────

    /** @return Zielort (ggf. korrigiert) oder null = unverändert */
    public Location move(Player p, Location from, Location to) {
        if (!state.running() || world == null || !world.equals(to.getWorld())) return null;
        GamePlayer gp = players.get(p.getUniqueId());
        if (gp == null || gp.role == Role.SPECTATOR) return null;
        if (state == ArenaState.HIDING && gp.seeker()) {
            Location cage = map.seekerSpawn().in(world);
            if (cage.distanceSquared(to) > 0.36) {
                cage.setYaw(to.getYaw());
                cage.setPitch(to.getPitch());
                return cage;
            }
            return null;
        }
        BoundingBox border = map.border();
        if (border != null && !inside(border, to, 0.3)) {
            Msg.bar(p, "<bad>Hier ist die Grenze der Map!");
            // from mit demselben Rand prüfen – sonst landet man am Rand fälschlich am Spawn
            if (inside(border, from, 0.3)) return from;
            Location back = (gp.seeker() ? map.seekerSpawn() : map.hiderSpawn()).in(world);
            back.setYaw(to.getYaw());
            back.setPitch(to.getPitch());
            return back;
        }
        if (from.getBlockX() != to.getBlockX() || from.getBlockY() != to.getBlockY() || from.getBlockZ() != to.getBlockZ()) {
            Loc.Point pad = map.pads().get(to.clone().subtract(0, 0.1, 0).getBlock().getType());
            if (pad != null && !map.pads().isEmpty()) {
                Location dest = pad.in(world);
                dest.setYaw(to.getYaw());
                dest.setPitch(to.getPitch());
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
                return dest;
            }
        }
        return null;
    }

    private static boolean inside(BoundingBox b, Location l, double pad) {
        double x = l.getX(), y = l.getY(), z = l.getZ();
        return x >= b.getMinX() - pad && x <= b.getMaxX() + pad && y >= b.getMinY() - pad && y <= b.getMaxY() + pad
                && z >= b.getMinZ() - pad && z <= b.getMaxZ() + pad;
    }

    /** Knopf mit Teleport-Ziel (aus der Map-Datei). */
    public boolean button(Player p, Block b) {
        if (!state.running() || world == null || !world.equals(b.getWorld())) return false;
        Loc.Point to = map.buttons().get(Loc.block(b.getX(), b.getY(), b.getZ()));
        if (to == null) return false;
        Location dest = to.in(world);
        dest.setYaw(p.getLocation().getYaw());
        dest.setPitch(p.getLocation().getPitch());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && p.getWorld().equals(world)) p.teleport(dest);
        }, 2L);
        return true;
    }

    // ── Ende ─────────────────────────────────────────────────────

    /** winner null = abgebrochen (Admin). */
    public void end(Role winner) {
        if (!state.running()) return;
        state = ArenaState.ENDING;
        timer = cfg("end-time", 10);
        phaseLength = timer;
        for (GamePlayer gp : players.values()) {
            Disguise d = disguises.remove(gp.id);
            if (gp.hider()) recordHide(gp, d);
        }
        disguises.clear();
        Visibility.refresh(plugin);
        String title = winner == Role.HIDER ? "<hid><b>Die Hider gewinnen!" : winner == Role.SEEKER ? "<see><b>Die Seeker gewinnen!" : "<mut><b>Runde beendet";
        GamePlayer top = null;
        for (GamePlayer gp : players.values()) if (gp.finds > 0 && (top == null || gp.finds > top.finds)) top = gp;
        String sub = top != null ? "<mut>Beste Spürnase: <see>" + Msg.esc(top.name) + " <dim>(" + top.finds + ")" : "";
        winners.clear();
        danceStep = 0;
        if (winner == Role.HIDER && WinCheck.hiders(players.values()) == 1)
            for (GamePlayer gp : players.values()) if (gp.hider()) plugin.progression().award(gp.id, de.crafterteam.hideandseek.progression.Achievement.LAST_ONE);
        for (GamePlayer gp : players.values()) {
            boolean participated = gp.role == Role.HIDER || gp.role == Role.SEEKER || gp.found;
            if (winner != null && participated && ranked()) {
                boolean won = winner == Role.HIDER ? gp.hider() : gp.seeker();
                Map<Stat, Long> d = new EnumMap<>(Stat.class);
                d.put(Stat.GAMES, 1L);
                if (won) {
                    d.put(Stat.WINS, 1L);
                    d.put(winner == Role.HIDER ? Stat.HIDER_WINS : Stat.SEEKER_WINS, 1L);
                }
                plugin.stats().add(gp.id, gp.name, d);
                plugin.rewards().give(gp.id, gp.name, Rewards.Kind.PARTICIPATE);
                if (won) {
                    winners.add(gp.id);
                    plugin.rewards().give(gp.id, gp.name, winner == Role.HIDER ? Rewards.Kind.SURVIVE : Rewards.Kind.SEEKER_WIN);
                }
                plugin.lobby().addStats(gp.id, gp.name, won ? 1 : 0, gp.finds, gp.found ? 1 : 0, 1);
                plugin.season().reward(gp.id, gp.name);
            } else if (winner != null && participated && won(winner, gp)) {
                winners.add(gp.id);
            }
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null || gp.offline) continue;
            Kits.reset(p, GameMode.ADVENTURE);
            p.setAllowFlight(true);
            title(p, title, sub);
            if (winners.contains(gp.id)) plugin.pack().playTo(p, p.getLocation(), "game.win", Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
            else p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 0.9f);
        }
        broadcast(title + (sub.isEmpty() ? "" : " <dim>· " + sub));
        recap();
        askRating();
        updateBoards();
        // Turnier-System: Sieger Platz 1, Verlierer Platz 2, Funde als Kills, überlebte Hider als Ziel
        if (winner != null && de.crafterteam.hideandseek.bridge.TurnierHook.active()) {
            de.crafterteam.hideandseek.bridge.TurnierHook.Result report = de.crafterteam.hideandseek.bridge.TurnierHook.result("hideandseek");
            for (GamePlayer gp : players.values()) {
                if (gp.role != Role.HIDER && gp.role != Role.SEEKER && !gp.found) continue;
                boolean won = winner == Role.HIDER ? gp.hider() : gp.seeker();
                report.add(gp.id, gp.name, won ? 1 : 2, gp.finds, gp.hider() ? 1 : 0);
            }
            report.send();
        }
    }

    /** Zurück in den Wartebereich, Map-Kopie löschen, neue Runde vorbereiten. */
    private void finish() {
        String after = plugin.getConfig().getString("after-game", "choose").toLowerCase(java.util.Locale.ROOT);
        List<Player> list = online();
        for (Player p : list) {
            plugin.arenas().unindex(p.getUniqueId());
            p.hideBossBar(bar);
            Board.remove(p);
        }
        players.clear();
        winners.clear();
        disguises.clear();
        World old = world;
        world = null;
        for (Player p : list) plugin.arenas().home(p);
        MapCopier.discard(plugin, old);
        lastMap = map;
        map = null;
        state = ArenaState.WAITING;
        forced = false;
        pickMap();
        Visibility.refresh(plugin);
        if (priv != null) {
            // Private Runde: alle zurück in dieselbe Gruppe
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (Player p : list) if (p.isOnline() && plugin.arenas().arena(p) == null) join(p);
                if (players.isEmpty()) plugin.arenas().closePrivate(this);
                else Msg.send(Bukkit.getPlayer(priv.owner) == null ? list.getFirst() : Bukkit.getPlayer(priv.owner),
                        "<mut>Nächste private Runde: <txt>/hs private start");
            }, 10L);
            return;
        }
        for (Player p : list) {
            if (de.crafterteam.hideandseek.bridge.TurnierHook.shared()) continue;   // gemeinsamer Server: alle sind schon zurück in der Turnier-Lobby
            switch (after) {
                case "requeue" -> Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (p.isOnline() && plugin.arenas().arena(p) == null) plugin.arenas().quickJoin(p, null);
                }, 40L);
                case "lobby" -> {
                    if (!plugin.bungee().toLobby(p)) Msg.send(p, "<mut>Klicke auf <ok>Nochmal<mut> für die nächste Runde.");
                }
                default -> Msg.send(p, "<mut>Klicke auf <ok>Nochmal<mut> für die nächste Runde oder <bad>Zur Lobby<mut>.");
            }
        }
        plugin.arenas().pullQueue(this);
    }

    /** Admin-Stopp: laufende Runde ohne Sieger beenden. */
    public void stop() {
        if (state.running()) end(null);
        else if (state == ArenaState.COUNTDOWN) {
            forced = false;
            cancelCountdown();
        }
    }

    /** Plugin wird deaktiviert. */
    public void shutdown() {
        Bukkit.getScheduler().cancelTask(taskId);
        disguises.clear();
        Location lobby = plugin.arenas().waitingLobby();
        for (Player p : online()) {
            p.hideBossBar(bar);
            Board.remove(p);
            if (world != null && p.getWorld().equals(world)) p.teleport(lobby);
        }
        players.clear();
        MapCopier.discard(plugin, world);
        world = null;
    }

    // ── Anzeige ──────────────────────────────────────────────────

    private void updateBar() {
        String name;
        float progress = phaseLength <= 0 ? 1f : Math.max(0f, Math.min(1f, timer / (float) phaseLength));
        BossBar.Color color;
        switch (state) {
            case WAITING -> {
                name = !hasMap() ? "<bad>Keine Map spielbar" : "<mut>Warte auf Spieler <txt>" + players.size() + "/" + minPlayers();
                progress = Math.min(1f, players.size() / (float) minPlayers());
                color = BossBar.Color.BLUE;
            }
            case COUNTDOWN -> {
                name = "<ok>Start in <txt>" + Math.max(0, timer) + " s <dim>· <mut>" + (map == null ? "Map-Abstimmung" : Msg.esc(map.name()));
                color = BossBar.Color.GREEN;
            }
            case HIDING -> {
                name = "<hid>Verstecken <txt>" + Msg.time(timer);
                color = BossBar.Color.GREEN;
            }
            case SEEKING -> {
                name = "<see>Suche <txt>" + Msg.time(timer) + " <dim>· <hid>" + WinCheck.hiders(players.values()) + " Hider übrig";
                color = timer <= 60 ? BossBar.Color.RED : BossBar.Color.YELLOW;
            }
            default -> {
                name = "<mut>Runde vorbei";
                color = BossBar.Color.WHITE;
            }
        }
        bar.name(Msg.mm(name));
        bar.progress(progress);
        bar.color(color);
    }

    public void updateBoards() {
        List<Player> list = online();
        if (list.isEmpty()) return;
        List<String> names = new ArrayList<>();
        for (Player p : list) names.add(p.getName());
        boolean hideTags = state.running();
        boolean round = state.running() || state == ArenaState.ENDING;
        // pro Durchlauf einmal zählen statt pro Spieler
        String counts = round ? "<hid>Hider <txt>" + WinCheck.hiders(players.values()) + " <dim>· <see>Seeker <txt>" + WinCheck.seekers(players.values()) : null;
        String mapLine = "<mut>Map <txt>" + (map != null ? Msg.esc(map.name()) : candidates.size() > 1 ? "<acc>Abstimmung" : "–");
        String stateLine = "<mut>Status " + state.label() + (state == ArenaState.WAITING ? "" : " <txt>" + Msg.time(timer));
        for (Player p : list) {
            GamePlayer gp = players.get(p.getUniqueId());
            List<String> l = new ArrayList<>();
            l.add("<dim>─────────────────");
            l.add(mapLine);
            l.add("<mut>Arena <txt>#" + id);
            l.add(stateLine);
            l.add(" ");
            if (round) {
                l.add("<mut>Rolle " + (gp == null ? Role.NONE.label() : gp.role.label()));
                Disguise d = disguises.get(p.getUniqueId());
                if (d != null) l.add("<mut>Block <txt>" + Msg.pretty(d.material()) + (d.solid() ? " <ok>■" : ""));
                l.add(counts);
                l.add("<mut>Modus <txt>" + (infection ? "Infektion" : "Klassisch"));
                if (gp != null && gp.finds > 0) l.add("<mut>Funde <txt>" + gp.finds);
            } else {
                l.add("<mut>Spieler <txt>" + players.size() + "<dim>/" + maxPlayers());
                l.add("<mut>Level <txt>" + plugin.progression().level(p.getUniqueId()));
                if (gp != null && gp.voteInfection != null) l.add("<mut>Stimme <txt>" + (gp.voteInfection ? "Infektion" : "Klassisch"));
            }
            l.add("<dim>─────────────────");
            l.add("<gradient:#22D3EE:#A78BFA>CrafterTeam</gradient>");
            Board.show(p, l, names, hideTags);
        }
    }
}
