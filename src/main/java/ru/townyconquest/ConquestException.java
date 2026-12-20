package ru.townyconquest;

/** Ошибка пользовательского действия; message - уже готовый цветной текст. */
public class ConquestException extends Exception {
    public ConquestException(String message) {
        super(message);
    }

    public static ConquestException of(String key, Object... kv) {
        return new ConquestException(Msg.get(key, kv));
    }
}
