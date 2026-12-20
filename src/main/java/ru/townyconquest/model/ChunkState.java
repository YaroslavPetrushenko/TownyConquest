package ru.townyconquest.model;

/** Состояние одного чанка города-участника войны (любой из двух сторон). */
public class ChunkState {
    public enum Status { IDLE, CAPTURING, CONTESTED, NO_PATH }

    /** Чанк является центром города (чанк со спавном /t spawn). */
    public boolean home;
    /** true - чанк изначально принадлежит городу-атакующему, false - защитнику. */
    public boolean ownerAttacker;
    /** true - чанк сейчас захвачен противником владельца. */
    public boolean captured;
    /** Прогресс 0..1 в сторону смены статуса. */
    public double progress;
    /** Когда захвачен центр (мс), нужен для таймера на отбивание. */
    public long capturedAt;

    // Только для босс-бара/диагностики, не сохраняется
    public transient Status status = Status.IDLE;
    public transient int attackers;
    public transient int defenders;
}
