package ru.townyconquest;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Тексты из messages.yml. Плейсхолдеры: {name}. */
public final class Msg {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");
    private static YamlConfiguration cfg = new YamlConfiguration();
    private static String prefix = "";

    private Msg() { }

    public static void load(TownyConquest plugin) {
        File f = new File(plugin.getDataFolder(), "messages.yml");
        if (!f.exists()) plugin.saveResource("messages.yml", false);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        try (InputStreamReader r = new InputStreamReader(plugin.getResource("messages.yml"), StandardCharsets.UTF_8)) {
            y.setDefaults(YamlConfiguration.loadConfiguration(r));
        } catch (Exception ignored) { }
        cfg = y;
        prefix = color(cfg.getString("prefix", ""));
    }

    public static String color(String s) {
        return s == null ? "" : ChatColor.translateAlternateColorCodes('&', s);
    }

    private static String format(String s, Object... kv) {
        s = s.replace("\\n", "\n");
        if (kv == null || kv.length < 2) return s;
        Map<String, String> values = new HashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            values.put(String.valueOf(kv[i]), String.valueOf(kv[i + 1]));
        }
        Matcher m = PLACEHOLDER.matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = values.get(m.group(1));
            if (value == null) m.appendReplacement(out, Matcher.quoteReplacement(m.group()));
            else m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Текст без префикса. kv - пары "ключ", значение. */
    public static String get(String key, Object... kv) {
        String s = cfg.getString(key);
        if (s == null) s = "<" + key + ">";
        return color(format(s, kv));
    }

    /** Текст без цветового перевода (для HTML-разметки Dynmap и т.п.). */
    public static String getRaw(String key, Object... kv) {
        String s = cfg.getString(key);
        if (s == null) s = "<" + key + ">";
        return format(s, kv);
    }

    public static void send(CommandSender to, String key, Object... kv) {
        for (String line : get(key, kv).split("\n")) to.sendMessage(prefix + line);
    }

    /** Сообщение без префикса (списки, справка). */
    public static void sendRaw(CommandSender to, String key, Object... kv) {
        for (String line : get(key, kv).split("\n")) to.sendMessage(line);
    }

    public static void broadcast(String key, Object... kv) {
        String text = get(key, kv);
        for (String line : text.split("\n")) Bukkit.broadcastMessage(prefix + line);
    }

    public static void broadcastTo(java.util.Collection<? extends org.bukkit.entity.Player> players, String key, Object... kv) {
        if (players.isEmpty()) return;
        String[] lines = get(key, kv).split("\n");
        for (org.bukkit.entity.Player p : players) for (String line : lines) p.sendMessage(prefix + line);
    }

    public static String prefix() { return prefix; }

    /** 1д 2ч 3м 4с (максимум две единицы). */
    public static String duration(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        long d = s / 86400; s %= 86400;
        long h = s / 3600; s %= 3600;
        long m = s / 60; s %= 60;
        StringBuilder sb = new StringBuilder();
        int parts = 0;
        if (d > 0) { sb.append(d).append(unit("d")).append(' '); parts++; }
        if (h > 0 && parts < 2) { sb.append(h).append(unit("h")).append(' '); parts++; }
        if (m > 0 && parts < 2) { sb.append(m).append(unit("m")).append(' '); parts++; }
        if ((s > 0 || parts == 0) && parts < 2) { sb.append(s).append(unit("s")).append(' '); }
        return sb.toString().trim();
    }

    private static String unit(String k) {
        return cfg.getString("time." + k, k.toLowerCase(Locale.ROOT));
    }
}
