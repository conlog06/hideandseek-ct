# 🧱 HideAndSeek – CrafterTeam (Paper 26.3)

Block-Verstecken für das CrafterTeam-Netzwerk: **Hider** verwandeln sich in Blöcke der Map, **Seeker** müssen sie finden, bevor die Zeit abläuft.
Kurze Runden (4–24 Spieler, 30 s Verstecken + 5 Min. Suche), mehrere Arenen pro Server, Anbindung an LobbySystem und BungeeSystem.

**Download:** [Releases → latest](https://github.com/conlog06/hideandseek-ct/releases/latest) (wird bei jedem Push auf `main` gebaut)

## Installation
1. `HideAndSeek-x.jar` in `plugins/` des HideAndSeek-Servers legen (Java 21+, Paper 26.3).
2. Server starten – die **vier mitgelieferten Maps** werden beim ersten Start automatisch importiert:
   | Map | Quelle | Blöcke |
   |---|---|---|
   | Hello Neighbor | Welt (Hello Neighbor PRE-1) | Cyan Wool, Oak/Spruce Planks, Moss, Beehive, Bricks, Anvil, Loom, Grass, Birch Leaves |
   | HAS Haus | Welt (HAS remake) inkl. Geheimgänge, Teleport-Knöpfe & Sucher-Raum | Bricks, Planks, Concrete, Chiseled Bookshelf, Iron Block, Barrel … |
   | Sägewerk | `big-sawmill.schem` | automatisch |
   | Gewächshaus | `greenhouse.schem` | automatisch |
3. Wartebereich setzen: an die gewünschte Stelle stellen, `/hs setlobby`.
4. Optional `mysql` (gleiche Datenbank wie LobbySystem/BungeeSystem) und `network.server-name` in der `config.yml` eintragen.

## So läuft eine Runde
1. **Wartebereich** – Auto-Join in die vollste wartende Arena. Kompass = Modus wählen (Infektion / Klassisch).
2. **Countdown** (30 s, voll: 10 s) – die Map wird als frische Kopie geladen, das Original bleibt unberührt.
3. **Versteckphase** (30 s) – Hider wählen ihren Block (GUI mit 6–10 Blöcken der Map), Seeker warten blind im Käfig.
4. **Suchphase** (5 Min.) – Seeker schlagen auf verdächtige Blöcke.
5. **Ende** – Ergebnis, Coins & XP, dann „Nochmal“ oder „Zur Lobby“.

## Verwandlung
- Hider sind für alle anderen unsichtbar; ein **BlockDisplay** folgt ihnen.
- **4 s still stehen** → Einrasten im Blockraster: alle anderen sehen einen echten Block (Fake-Block per `sendBlockChange`), eine **Interaction** ist die Trefferfläche. Ton + Actionbar „■ Solide“.
- Bewegen → der Fake-Block verschwindet, das Display folgt wieder.
- **Treffer:** bewegter Block = 1 Treffer, solider Block = 2 Treffer (der erste enttarnt).
- **Daneben:** Schlag auf einen echten Block kostet den Seeker 1 Herz, bei 0 Herzen 5 s Betäubung.
- **Infektion:** Gefundene werden Seeker. **Klassisch:** Gefundene schauen zu.
- **Taunt** (20 s Cooldown, +5 Coins). In den letzten 60 s muss jeder Hider alle 15 s tauntten, sonst passiert es automatisch.

## Netzwerk
| System | Was HideAndSeek nutzt |
|---|---|
| **LobbySystem** (Modus `game`) | GameAPI: Status WAITING/INGAME (Navigator, Spielmodus-NPC), Stats in `ls_game_stats` (`hideandseek_wins` …), Lobby-XP · CoinAPI: Coins |
| **Lobby-Auswahl** | `ls_game_lobbies` (Arena, Map, Spieler, Status) + `ls_game_joins` – Navigator-Ziel `lobbies:hideandseek:HideAndSeek` |
| **BungeeSystem** | Servername per `crafterteam:bungee`, Clantag in der Tab-Liste, Party zieht gemeinsam in dieselbe Arena (`ls_party_members`), Ban/Mute über den Proxy |
| **LuckPerms** | Präfixe in Chat & Tab, Nametags in der Runde ausgeblendet |
| **MySQL** | `hs_stats` (Siege, Funde, Überlebenszeit, längstes Versteck …), ohne MySQL lokal in `stats.yml` |

Ohne LobbySystem auf dem Server schreibt HideAndSeek den Heartbeat (`ls_servers`) und Coins (`ls_players`) selbst, wenn MySQL aktiv ist.

## Befehle
| Befehl | Recht | Zweck |
|---|---|---|
| `/hs join [arena]` | – | Arena betreten |
| `/hs leave` | – | zurück in die Lobby |
| `/hs stats [spieler]` | – | Statistiken |
| `/hs maps` | `hideandseek.admin` | Maps & Status |
| `/hs setup <map>` | `hideandseek.admin` | Map einrichten (Werkzeuge: Hider-Spawn, Seeker-Käfig, Grenze, Blockliste, Vorschlag, Speichern) |
| `/hs import <datei\|ordner> <id> [Name]` | `hideandseek.admin` | Welt-Ordner, `.zip` oder `.schem` aus `plugins/HideAndSeek/import/` |
| `/hs map <id> name\|time\|enable\|disable\|reimport\|delete` | `hideandseek.admin` | Map verwalten |
| `/hs setlobby` | `hideandseek.admin` | Wartebereich |
| `/hs start [arena]` / `/hs stop [arena]` | `hideandseek.admin` | Runde erzwingen / beenden |
| `/hs arenas` · `/hs reload` | `hideandseek.admin` | Übersicht / Config neu laden |

## Map-Datei (`plugins/HideAndSeek/maps/<id>.yml`)
```yaml
name: HAS Haus
hider-spawn: 0.5 4 -9.5 180 0
seeker-spawn: -7.5 16 -4.5 90 0
border: {min: -45 -17 -46, max: 38 34 34}
blocks: [BRICKS, BARREL, CHISELED_BOOKSHELF]
open-on-seek: ['-11 17 -6']          # wird zur Suchphase entfernt (Tür des Sucher-Raums)
pads: {CAMPFIRE: -2.5 16 -5.5}       # draufstellen = Teleport
buttons: {'2 3 -6': -2.5 12 -17.5}   # Knopf drücken = Teleport
```

## Roadmap
- [x] **1.0 – Kern:** Phasen, Rollen, Verwandlung inkl. Solid-Block, Taunt, Maps, Setup-Wizard, lokale Stats
- [x] **1.1 – Netzwerk:** LobbySystem- und BungeeSystem-Bridge, MySQL, Coins, Party-Join, Modus ohne Infektion
- [ ] 1.2 – Fähigkeiten: Köder, Sprint, Sonar, Scanner, Feuerwerk, Blockwechsel; Map-Vote
- [ ] 1.3 – Progression: Level, Erfolge, Daily Quests, Leaderboards, PlaceholderAPI
- [ ] 1.4 – Kosmetik: Shop, Crates- und Season-Pass-Belohnungen, Rang-Pässe
- [ ] 1.5 – Inhalte: weitere Maps, Auto-Updater, Balancing
