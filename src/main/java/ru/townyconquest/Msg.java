package ru.townyconquest;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Тексты из messages.yml. Плейсхолдеры: {name}. */
public final class Msg {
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
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    /** Текст без префикса. kv - пары "ключ", значение. */
    public static String get(String key, Object... kv) {
        String s = cfg.getString(key);
        if (s == null) s = "<" + key + ">";
        s = s.replace("\\n", "\n");
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
        }
        return color(s);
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
