package de.crafterteam.hideandseek.arena;

import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Einstellungen einer privaten Runde (Party, YouTuber): Einladungen, Zeiten, Modus, feste Map. */
public final class PrivateRound {

    public final UUID owner;
    public final String ownerName;
    public final Set<UUID> invited = new HashSet<>();
    /** 0 = Standard aus der Config */
    public int hideTime, seekTime;
    /** null = Abstimmung */
    public Boolean infection;
    /** null = Abstimmung */
    public String mapId;
    /** Jeder mit dem Befehl darf beitreten (ohne Einladung) */
    public boolean open;

    public PrivateRound(Player owner) {
        this.owner = owner.getUniqueId();
        this.ownerName = owner.getName();
    }

    public boolean mayJoin(Player p) {
        return open || p.getUniqueId().equals(owner) || invited.contains(p.getUniqueId()) || p.hasPermission("hideandseek.admin");
    }
}
