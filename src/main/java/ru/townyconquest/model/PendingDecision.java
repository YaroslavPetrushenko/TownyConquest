package ru.townyconquest.model;

import com.palmergames.bukkit.towny.object.WorldCoord;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Отложенный выбор победителя: марионетка или аннексия. attacker = победитель, defender = проигравший (центр которого захвачен). */
public class PendingDecision {
    public final UUID id;
    public final UUID attacker;
    public final UUID defender;
    public String attackerName;
    public String defenderName;
    /** Кто решает (король/мэр), может быть null. */
    public UUID decider;
    public final long createdAt;
    public final long expiresAt;
    public final List<WorldCoord> captured = new ArrayList<>();
    /** Центр проигравшего города на момент окончания войны (не зависит от последующих /t set spawn). */
    public WorldCoord home;

    public transient long lastReminder;

    public PendingDecision(UUID id, UUID attacker, UUID defender, long createdAt, long expiresAt) {
        this.id = id;
        this.attacker = attacker;
        this.defender = defender;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }
}
