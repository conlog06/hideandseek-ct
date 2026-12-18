package de.crafterteam.hideandseek.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Etwa jeder n-te Spieler startet als Seeker (mindestens 1, höchstens alle bis auf einen).
 * Rollen-Pass: wer „Seeker“ bevorzugt, wird zuerst Seeker; wer „Hider“ bevorzugt, nur wenn es nicht anders geht.
 */
public final class RoleAssigner {

    private RoleAssigner() {
    }

    public static int seekerCount(int players, int ratio) {
        if (players <= 1) return players;
        int n = (int) Math.round(players / (double) Math.max(2, ratio));
        return Math.max(1, Math.min(players - 1, n));
    }

    public static void assign(List<GamePlayer> players, int ratio) {
        List<GamePlayer> want = new ArrayList<>(), neutral = new ArrayList<>(), avoid = new ArrayList<>();
        for (GamePlayer gp : players) {
            if (gp.prefer == Role.SEEKER) want.add(gp);
            else if (gp.prefer == Role.HIDER) avoid.add(gp);
            else neutral.add(gp);
        }
        Collections.shuffle(want);
        Collections.shuffle(neutral);
        Collections.shuffle(avoid);
        List<GamePlayer> order = new ArrayList<>(want);
        order.addAll(neutral);
        order.addAll(avoid);
        int seekers = seekerCount(order.size(), ratio);
        for (int i = 0; i < order.size(); i++) {
            GamePlayer gp = order.get(i);
            gp.role = i < seekers ? Role.SEEKER : Role.HIDER;
            gp.startSeeker = i < seekers;
        }
    }
}
