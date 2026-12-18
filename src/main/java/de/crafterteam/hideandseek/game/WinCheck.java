package de.crafterteam.hideandseek.game;

import java.util.Collection;

/** Wer hat gewonnen? Offline-Spieler mit gehaltenem Platz (Rejoin) zählen noch mit. */
public final class WinCheck {

    private WinCheck() {
    }

    public static int hiders(Collection<GamePlayer> players) {
        int n = 0;
        for (GamePlayer gp : players) if (gp.hider()) n++;
        return n;
    }

    public static int seekers(Collection<GamePlayer> players) {
        int n = 0;
        for (GamePlayer gp : players) if (gp.seeker()) n++;
        return n;
    }

    /** null = Runde läuft weiter */
    public static Role check(Collection<GamePlayer> players, boolean timeUp) {
        if (hiders(players) == 0) return Role.SEEKER;
        if (seekers(players) == 0 || timeUp) return Role.HIDER;
        return null;
    }
}
