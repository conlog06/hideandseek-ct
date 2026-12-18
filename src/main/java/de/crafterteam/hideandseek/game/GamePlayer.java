package de.crafterteam.hideandseek.game;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.UUID;

/** Zustand eines Spielers in einer Arena. */
public final class GamePlayer {

    public final UUID id;
    public String name;
    public Role role = Role.NONE;
    /** Seit Rundenbeginn Seeker (nicht infiziert) */
    public boolean startSeeker;
    /** Gewünschter Block (Blockwahl in der Versteckphase) */
    public Material block;
    /** Modus-Stimme im Wartebereich: true = Infektion, false = Klassisch, null = keine */
    public Boolean voteInfection;
    /** Map-Abstimmung: ID der gewählten Map */
    public String voteMap;
    /** Rollen-Pass: HIDER / SEEKER / null */
    public Role prefer;
    /** Abklingzeiten der Fähigkeiten (Zeitpunkt, ab dem wieder nutzbar) */
    public final java.util.Map<de.crafterteam.hideandseek.ability.Ability, Long> ready = new java.util.EnumMap<>(de.crafterteam.hideandseek.ability.Ability.class);
    public boolean swapUsed;
    public long tauntReady, lastTaunt, stunnedUntil, lastSwing, lastMiss, hideStart;
    public int finds, taunts;
    public boolean found;
    // Rejoin
    public boolean offline;
    public long offlineSince;
    public Location lastLocation;

    public GamePlayer(Player p) {
        this.id = p.getUniqueId();
        this.name = p.getName();
    }

    public boolean hider() {
        return role == Role.HIDER;
    }

    public boolean seeker() {
        return role == Role.SEEKER;
    }

    public void resetRound() {
        role = Role.NONE;
        startSeeker = false;
        tauntReady = lastTaunt = stunnedUntil = lastSwing = lastMiss = hideStart = 0;
        finds = taunts = 0;
        ready.clear();
        swapUsed = false;
        found = false;
        offline = false;
        lastLocation = null;
    }
}
