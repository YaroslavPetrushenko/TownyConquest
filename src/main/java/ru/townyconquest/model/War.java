package ru.townyconquest.model;

import com.palmergames.bukkit.towny.object.WorldCoord;
import org.bukkit.Material;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class War {
    public enum Phase { PREPARATION, ACTIVE }

    public final UUID id;
    public final UUID attacker;
    public final UUID defender;
    public String attackerName;
    public String defenderName;
    /** Кто объявил (может быть null для админской войны). */
    public UUID declarer;

    public long declaredAt;
    public long activeAt;
    public long endsAt;
    public Phase phase = Phase.PREPARATION;

    /** Чанки обоих городов на момент объявления. */
    public final Map<WorldCoord, ChunkState> chunks = new LinkedHashMap<>();
    /** Центры городов (чанки со спавном). */
    public WorldCoord homeAtt;
    public WorldCoord homeDef;
    /** Проигравшая сторона (заполняется при окончании войны). */
    public Side loser = Side.NONE;

    /** Блоки, поставленные одной стороной на территории другой (ключ -> материал, в памяти). */
    public final transient Map<String, Material> placed = new ConcurrentHashMap<>();

    public War(UUID id, UUID attacker, UUID defender) {
        this.id = id;
        this.attacker = attacker;
        this.defender = defender;
    }

    public boolean isActive() { return phase == Phase.ACTIVE; }

    /** Сколько чанков захвачено всего (у обоих городов). */
    public int heldCount() {
        int n = 0;
        for (ChunkState c : chunks.values()) if (c.captured) n++;
        return n;
    }

    public int capturedOf(boolean ownerAttacker) {
        int n = 0;
        for (ChunkState c : chunks.values()) if (c.ownerAttacker == ownerAttacker && c.captured) n++;
        return n;
    }

    public int totalOf(boolean ownerAttacker) {
        int n = 0;
        for (ChunkState c : chunks.values()) if (c.ownerAttacker == ownerAttacker) n++;
        return n;
    }

    /** Центр города этой стороны захвачен противником. */
    public boolean homeCaptured(boolean ownerAttacker) {
        WorldCoord h = ownerAttacker ? homeAtt : homeDef;
        if (h == null) return false;
        ChunkState c = chunks.get(h);
        return c != null && c.captured;
    }

    public static String blockKey(String world, int x, int y, int z) {
        return world + ';' + x + ';' + y + ';' + z;
    }
}
