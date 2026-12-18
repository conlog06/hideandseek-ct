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

    public int minPlayers() {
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
        if (map == null) pickMap();
        GamePlayer gp = new GamePlayer(p);
        players.put(p.getUniqueId(), gp);
        plugin.arenas().index(p, this);
        p.teleport(plugin.arenas().waitingLobby());
        Kits.waiting(p, plugin.getConfig().getBoolean("mode-vote", true));
        p.showBossBar(bar);
        broadcast("<ok>+ <txt>" + Msg.esc(p.getName()) + " <dim>(" + players.size() + "/" + maxPlayers() + ")");
        if (map == null) Msg.send(p, "<bad>Es ist noch keine Map spielbar. <mut>Ein Admin muss eine einrichten (/hs maps).");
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
        Msg.send(p, "<mut>Du schaust Arena <txt>#" + id + "<mut> zu – in der nächsten Runde spielst du mit.");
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
            Kits.hider(p);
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
                if (map == null && !players.isEmpty()) pickMap();
                if (map != null && players.size() >= minPlayers()) startCountdown(cfg("countdown", 30));
            }
            case COUNTDOWN -> {
                if (map == null) {
                    // Keine spielbare Map mehr (z. B. Laden fehlgeschlagen)
                    state = ArenaState.WAITING;
                    broadcast("<bad>Keine spielbare Map – Countdown abgebrochen.");
                    break;
                }
                if (!players.isEmpty() && players.size() >= maxPlayers()) timer = Math.min(timer, cfg("countdown-full", 10));
                timer--;
                if (timer <= 0) {
                    if (world == null) {
                        timer = 1;
                        if (!loading) loadWorld();
                        for (Player p : online()) Msg.bar(p, "<acc>Map wird geladen …");
                    } else startHiding();
                } else if (timer <= 5 || timer == 10) {
                    for (Player p : online()) {
                        title(p, "<pri>" + timer, "<mut>Map: <txt>" + Msg.esc(map.name()));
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
                plugin.stats().add(gp.id, gp.name, Stat.FOUND, 1);
                broadcast("<hid>" + Msg.esc(gp.name) + " <mut>ist nicht zurückgekommen und zählt als gefunden.");
            }
        }
        if (!gone.isEmpty()) afterLeave();
    }

    private void pickMap() {
        map = plugin.maps().random(lastMap);
    }

    private void startCountdown(int seconds) {
        state = ArenaState.COUNTDOWN;
        timer = seconds;
        phaseLength = seconds;
        loadWorld();
        broadcast("<ok>Genug Spieler! <mut>Die Runde startet in <txt>" + seconds + " s<mut> auf <txt>" + Msg.esc(map.name()) + "<mut>.");
    }

    private void cancelCountdown() {
        state = ArenaState.WAITING;
        broadcast("<bad>Zu wenige Spieler – Countdown abgebrochen.");
    }

    /** Admin: sofort starten (ab 2 Spielern). */
    public boolean forceStart() {
        if (!state.joinable() || players.size() < 2) return false;
        if (map == null) pickMap();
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
            if (map == null) return;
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
        timer = cfg("hide-time", 30);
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
                Kits.hider(p);
                Material m = gp.block != null && map.blocks().contains(gp.block) ? gp.block : randomBlock();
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
        timer = cfg("seek-time", 300);
        phaseLength = timer;
        seekStart = System.currentTimeMillis();
        for (int[] b : map.openOnSeek()) world.getBlockAt(b[0], b[1], b[2]).setType(Material.AIR, false);
        for (GamePlayer gp : players.values()) {
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null || gp.offline) continue;
            if (gp.seeker()) {
                Kits.seeker(p, true);
                title(p, "<see><b>Los geht's!", "<mut>Finde alle Hider-Blöcke");
            } else if (gp.hider()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof Gui) p.closeInventory();
                title(p, "", "<see>Die Seeker sind los!");
            }
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.4f);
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
        if (gp == null || !gp.hider() || !map.blocks().contains(m)) return;
        if (state != ArenaState.HIDING) {
            Msg.send(p, "<bad>Den Block kannst du nur in der Versteckphase wählen.");
            return;
        }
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
        GamePlayer hider = players.get(d.owner());
        if (hider == null || !hider.hider()) return;
        long now = System.currentTimeMillis();
        Location c = d.center();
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
        plugin.stats().add(hider.id, hider.name, Stat.FOUND, 1);
        if (sgp != null && seeker != null) {
            sgp.finds++;
            plugin.stats().add(sgp.id, sgp.name, Stat.FINDS, 1);
            plugin.rewards().give(sgp.id, sgp.name, Rewards.Kind.FIND);
        }
        Player hp = Bukkit.getPlayer(hider.id);
        if (at == null && hp != null) at = hp.getLocation();
        if (at != null) {
            at.getWorld().spawnParticle(Particle.FIREWORK, at, 40, 0.4, 0.6, 0.4, 0.05);
            at.getWorld().playSound(at, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1.2f);
        }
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
            plugin.stats().add(gp.id, gp.name, Stat.SURVIVED, (System.currentTimeMillis() - gp.hideStart) / 1000);
            gp.hideStart = 0;
        }
        if (d != null && d.longestSolidMs() > 0) plugin.stats().add(gp.id, gp.name, Stat.LONGEST_HIDE, d.longestSolidMs() / 1000);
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
        Sound s = TAUNTS[ThreadLocalRandom.current().nextInt(TAUNTS.length)];
        c.getWorld().playSound(c, s, 1.6f, 0.8f + ThreadLocalRandom.current().nextFloat() * 0.6f);
        c.getWorld().spawnParticle(Particle.NOTE, c.clone().add(0, 0.8, 0), 6, 0.3, 0.2, 0.3, 1);
        gp.lastTaunt = now;
        if (forced) {
            Msg.bar(p, "<acc>Automatischer Taunt! <mut>Taunte selbst, dann gibt es Coins.");
            return;
        }
        int cd = cfg("taunt.cooldown", 20);
        gp.tauntReady = now + cd * 1000L;
        p.setCooldown(Material.FIREWORK_STAR, cd * 20);
        if (state == ArenaState.SEEKING) {
            gp.taunts++;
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
            broadcast("<acc>Letzte " + window + " Sekunden: <mut>Hider müssen alle " + interval / 1000 + " s tauntten!");
            return;
        }
        for (GamePlayer gp : players.values()) {
            if (!gp.hider() || gp.offline) continue;
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null) continue;
            if (now - gp.lastTaunt >= interval) taunt(p, true);
        }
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
        if (border != null && !border.clone().expand(0.3).contains(to.toVector())) {
            Msg.bar(p, "<bad>Hier ist die Grenze der Map!");
            if (border.contains(from.toVector())) return from;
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
        for (GamePlayer gp : players.values()) {
            boolean participated = gp.role == Role.HIDER || gp.role == Role.SEEKER || gp.found;
            if (winner != null && participated) {
                boolean won = winner == Role.HIDER ? gp.hider() : gp.seeker();
                Map<Stat, Long> d = new EnumMap<>(Stat.class);
                d.put(Stat.GAMES, 1L);
                if (won) {
                    d.put(Stat.WINS, 1L);
                    d.put(winner == Role.HIDER ? Stat.HIDER_WINS : Stat.SEEKER_WINS, 1L);
                }
                plugin.stats().add(gp.id, gp.name, d);
                plugin.rewards().give(gp.id, gp.name, Rewards.Kind.PARTICIPATE);
                if (won) plugin.rewards().give(gp.id, gp.name, winner == Role.HIDER ? Rewards.Kind.SURVIVE : Rewards.Kind.SEEKER_WIN);
                plugin.lobby().addStats(gp.id, gp.name, won ? 1 : 0, gp.finds, gp.found ? 1 : 0, 1);
            }
            Player p = Bukkit.getPlayer(gp.id);
            if (p == null || gp.offline) continue;
            Kits.reset(p, GameMode.ADVENTURE);
            p.setAllowFlight(true);
            title(p, title, sub);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1f);
        }
        broadcast(title + (sub.isEmpty() ? "" : " <dim>· " + sub));
        updateBoards();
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
        disguises.clear();
        World old = world;
        world = null;
        Location lobby = plugin.arenas().waitingLobby();
        for (Player p : list) {
            p.teleport(lobby);
            Kits.afterGame(p);
        }
        MapCopier.discard(plugin, old);
        lastMap = map;
        map = null;
        state = ArenaState.WAITING;
        forced = false;
        pickMap();
        Visibility.refresh(plugin);
        for (Player p : list) {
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
                name = map == null ? "<bad>Keine Map spielbar" : "<mut>Warte auf Spieler <txt>" + players.size() + "/" + minPlayers();
                progress = Math.min(1f, players.size() / (float) minPlayers());
                color = BossBar.Color.BLUE;
            }
            case COUNTDOWN -> {
                name = "<ok>Start in <txt>" + Math.max(0, timer) + " s <dim>· <mut>" + Msg.esc(map == null ? "?" : map.name());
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
        for (Player p : list) {
            GamePlayer gp = players.get(p.getUniqueId());
            List<String> l = new ArrayList<>();
            l.add("<dim>─────────────────");
            l.add("<mut>Map <txt>" + (map == null ? "–" : Msg.esc(map.name())));
            l.add("<mut>Arena <txt>#" + id);
            l.add("<mut>Status " + state.label() + (state == ArenaState.WAITING ? "" : " <txt>" + Msg.time(timer)));
            l.add(" ");
            if (state.running() || state == ArenaState.ENDING) {
                l.add("<mut>Rolle " + (gp == null ? Role.NONE.label() : gp.role.label()));
                Disguise d = disguises.get(p.getUniqueId());
                if (d != null) l.add("<mut>Block <txt>" + Msg.pretty(d.material()) + (d.solid() ? " <ok>■" : ""));
                l.add("<hid>Hider <txt>" + WinCheck.hiders(players.values()) + " <dim>· <see>Seeker <txt>" + WinCheck.seekers(players.values()));
                l.add("<mut>Modus <txt>" + (infection ? "Infektion" : "Klassisch"));
                if (gp != null && gp.finds > 0) l.add("<mut>Funde <txt>" + gp.finds);
            } else {
                l.add("<mut>Spieler <txt>" + players.size() + "<dim>/" + maxPlayers());
                if (gp != null && gp.voteInfection != null) l.add("<mut>Stimme <txt>" + (gp.voteInfection ? "Infektion" : "Klassisch"));
            }
            l.add("<dim>─────────────────");
            l.add("<gradient:#22D3EE:#A78BFA>CrafterTeam</gradient>");
            Board.show(p, l, names, hideTags);
        }
    }
}
