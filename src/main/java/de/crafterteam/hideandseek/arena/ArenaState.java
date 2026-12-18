package de.crafterteam.hideandseek.arena;

/** Ablauf einer Runde. Für das LobbySystem: WAITING/COUNTDOWN = „Wartet“, HIDING/SEEKING = „Läuft“, ENDING = „Ende“. */
public enum ArenaState {
    WAITING("<ok>Wartet", "WAITING"),
    COUNTDOWN("<acc>Startet", "COUNTDOWN"),
    HIDING("<hid>Verstecken", "INGAME"),
    SEEKING("<see>Suche", "INGAME"),
    ENDING("<mut>Ende", "ENDING");

    private final String label;
    private final String network;

    ArenaState(String label, String network) {
        this.label = label;
        this.network = network;
    }

    public String label() {
        return label;
    }

    /** Status in ls_game_lobbies */
    public String network() {
        return network;
    }

    public boolean joinable() {
        return this == WAITING || this == COUNTDOWN;
    }

    public boolean running() {
        return this == HIDING || this == SEEKING;
    }
}
