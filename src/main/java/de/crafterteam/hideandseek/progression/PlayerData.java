package de.crafterteam.hideandseek.progression;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.crafterteam.hideandseek.stats.StatsRepository.Stat;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Alles Persönliche eines Spielers: Statistik-Summen (Cache), Kosmetik, Erfolge, Tagesquests, Pässe-Einstellungen. */
public final class PlayerData {

    public final UUID id;
    public String name;
    public final Map<Stat, Long> stats = new EnumMap<>(Stat.class);
    public final Set<String> cosmetics = new LinkedHashSet<>();
    /** Kategorie → ausgewählte Kosmetik-ID */
    public final Map<String, String> selected = new HashMap<>();
    public final Set<String> achievements = new LinkedHashSet<>();
    /** Tag (yyyy-MM-dd) der aktuellen Quests */
    public String questDay = "";
    /** Quest-ID → Fortschritt */
    public final Map<String, Integer> quests = new LinkedHashMap<>();
    public final Set<String> questsDone = new LinkedHashSet<>();
    /** Coins ohne Netzwerk (kein LobbySystem, keine Datenbank) */
    public long wallet;
    /** Rang-Pässe: Lieblingsblock und bevorzugte Rolle (HIDER/SEEKER) */
    public String favoriteBlock, preferredRole;
    public boolean tutorialDone;
    volatile boolean dirty;
    /** Laden fehlgeschlagen: nur Standardwerte – darf nie gespeichert werden (sonst wären die echten Daten weg) */
    volatile boolean incomplete;

    public PlayerData(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public long stat(Stat s) {
        return stats.getOrDefault(s, 0L);
    }

    public void markDirty() {
        dirty = true;
    }

    public String toJson() {
        JsonObject o = new JsonObject();
        o.add("cosmetics", array(cosmetics));
        JsonObject sel = new JsonObject();
        selected.forEach(sel::addProperty);
        o.add("selected", sel);
        o.add("achievements", array(achievements));
        o.addProperty("questDay", questDay);
        JsonObject q = new JsonObject();
        quests.forEach(q::addProperty);
        o.add("quests", q);
        o.add("questsDone", array(questsDone));
        o.addProperty("wallet", wallet);
        if (favoriteBlock != null) o.addProperty("favoriteBlock", favoriteBlock);
        if (preferredRole != null) o.addProperty("preferredRole", preferredRole);
        o.addProperty("tutorialDone", tutorialDone);
        return o.toString();
    }

    public void fromJson(String json) {
        if (json == null || json.isBlank()) return;
        JsonObject o;
        try {
            o = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        read(o, "cosmetics", cosmetics);
        if (o.has("selected")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("selected").entrySet())
            selected.put(e.getKey(), e.getValue().getAsString());
        read(o, "achievements", achievements);
        questDay = o.has("questDay") ? o.get("questDay").getAsString() : "";
        if (o.has("quests")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("quests").entrySet())
            quests.put(e.getKey(), e.getValue().getAsInt());
        read(o, "questsDone", questsDone);
        wallet = o.has("wallet") ? o.get("wallet").getAsLong() : 0;
        favoriteBlock = o.has("favoriteBlock") ? o.get("favoriteBlock").getAsString() : null;
        preferredRole = o.has("preferredRole") ? o.get("preferredRole").getAsString() : null;
        tutorialDone = o.has("tutorialDone") && o.get("tutorialDone").getAsBoolean();
    }

    private static JsonArray array(Set<String> s) {
        JsonArray a = new JsonArray();
        s.forEach(a::add);
        return a;
    }

    private static void read(JsonObject o, String key, Set<String> into) {
        if (!o.has(key) || !o.get(key).isJsonArray()) return;
        for (JsonElement e : o.getAsJsonArray(key)) into.add(e.getAsString());
    }
}
