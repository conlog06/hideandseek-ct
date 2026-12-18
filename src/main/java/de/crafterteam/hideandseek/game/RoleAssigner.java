package de.crafterteam.hideandseek.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Etwa jeder n-te Spieler startet als Seeker (mindestens 1, höchstens alle bis auf einen). */
public final class RoleAssigner {

    private RoleAssigner() {
    }

    public static int seekerCount(int players, int ratio) {
        if (players <= 1) return players;
        int n = (int) Math.round(players / (double) Math.max(2, ratio));
        return Math.max(1, Math.min(players - 1, n));
    }

    public static void assign(List<GamePlayer> players, int ratio) {
        List<GamePlayer> l = new ArrayList<>(players);
        Collections.shuffle(l);
        int seekers = seekerCount(l.size(), ratio);
        for (int i = 0; i < l.size(); i++) {
            GamePlayer gp = l.get(i);
            gp.role = i < seekers ? Role.SEEKER : Role.HIDER;
            gp.startSeeker = i < seekers;
        }
    }
}
