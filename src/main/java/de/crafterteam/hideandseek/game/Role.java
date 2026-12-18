package de.crafterteam.hideandseek.game;

public enum Role {
    NONE("<mut>–"),
    HIDER("<hid>Hider"),
    SEEKER("<see>Seeker"),
    SPECTATOR("<mut>Zuschauer");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
