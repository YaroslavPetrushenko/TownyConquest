package ru.townyconquest.model;

import java.util.UUID;

/** Зависимость города-марионетки от города-хозяина. */
public class Puppet {
    public final UUID vassal;
    public final UUID overlord;
    public final long since;
    /** 0 = бессрочно. */
    public final long expiresAt;

    public Puppet(UUID vassal, UUID overlord, long since, long expiresAt) {
        this.vassal = vassal;
        this.overlord = overlord;
        this.since = since;
        this.expiresAt = expiresAt;
    }
}
