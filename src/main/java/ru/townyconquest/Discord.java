package ru.townyconquest;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.object.Nation;
import com.palmergames.bukkit.towny.object.Town;
import org.bukkit.ChatColor;
import ru.townyconquest.model.Side;
import ru.townyconquest.model.War;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;

/** Одно сообщение в Discord через вебхук: объявлена война (кто, с кем, когда, подробности). */
public final class Discord {

    private final TownyConquest plugin;
    private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TownyConquest-Discord");
        t.setDaemon(true);
        return t;
    });

    public Discord(TownyConquest plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        pool.shutdown();
    }

    private boolean off(Settings s) {
        return !s.discordEnabled || s.discordUrl.isBlank();
    }

    private static String plain(String key, Object... kv) {
        return ChatColor.stripColor(Msg.get(key, kv));
    }

    private String side(Town t) {
        Nation n = t.getNationOrNull();
        String mayor = t.getMayor() == null ? "-" : t.getMayor().getName();
        return plain("discord.side", "nation", n == null ? "-" : n.getName(), "mayor", mayor,
                "residents", t.getNumResidents(),
                "online", TownyAPI.getInstance().getOnlinePlayersInTown(t).size(),
                "chunks", t.getNumTownBlocks());
    }

    /** Вызывается при объявлении войны. */
    public void warDeclared(War w, Town att, Town def) {
        Settings s = plugin.settings();
        if (off(s)) return;
        long start = w.activeAt / 1000;
        long end = w.endsAt / 1000;
        Object[] kv = {"attacker", w.attackerName, "defender", w.defenderName,
                "prep", Msg.duration(s.prepMillis), "duration", Msg.duration(s.durationMillis),
                "start", start, "end", end, "grace", Msg.duration(s.homeGraceMillis)};

        StringBuilder emb = new StringBuilder("{");
        emb.append("\"title\":").append(q(plain("discord.title", kv))).append(',');
        emb.append("\"description\":").append(q(plain("discord.rules", kv))).append(',');
        emb.append("\"color\":").append(0xE74C3C).append(',');
        emb.append("\"fields\":[");
        emb.append(field(plain("discord.attacker", kv), side(att), true)).append(',');
        emb.append(field(plain("discord.defender", kv), side(def), true)).append(',');
        emb.append(field(plain("discord.times-title", kv), plain("discord.times", kv), false));
        emb.append("]}");
        send(s, emb.toString(), true);
    }

    /** Война закончилась: кто победил, как, сколько чанков взято и что будет дальше. */
    public void warEnded(War w, WarManager.EndReason reason) {
        Settings s = plugin.settings();
        if (off(s)) return;
        int takenByAtt = 0;
        int takenByDef = 0;
        for (ru.townyconquest.model.ChunkState c : w.chunks.values()) {
            if (!c.captured) continue;
            if (c.ownerAttacker) takenByDef++;
            else takenByAtt++;
        }
        int attTotal = w.totalOf(true);
        int defTotal = w.totalOf(false);

        // Победитель и тип победы
        Side loser = w.loser;
        String winner = null;
        String type;
        switch (reason) {
            case HOME_CAPTURED: type = "discord.type-home"; break;
            case ALL_CAPTURED: type = "discord.type-all"; break;
            case SURRENDER: type = "discord.type-surrender"; break;
            case ABANDON: type = "discord.type-abandon"; break;
            default: type = loser != Side.NONE ? "discord.type-expired-home" : "discord.type-expired";
        }
        if (loser != Side.NONE) {
            winner = loser == Side.ATTACKER ? w.defenderName : w.attackerName;
        } else if (reason == WarManager.EndReason.ABANDON) {
            winner = w.defenderName;
        } else if (reason == WarManager.EndReason.SURRENDER) {
            winner = w.attackerName;
        } else if (takenByAtt > takenByDef) {
            winner = w.attackerName;
        } else if (takenByDef > takenByAtt) {
            winner = w.defenderName;
        }
        String loserName = loser == Side.ATTACKER ? w.attackerName : w.defenderName;

        Object[] kv = {"attacker", w.attackerName, "defender", w.defenderName,
                "winner", winner == null ? "-" : winner, "loser", loserName,
                "a_taken", takenByAtt, "d_taken", takenByDef, "a_total", attTotal, "d_total", defTotal,
                "grace", Msg.duration(s.homeGraceMillis)};

        String fate;
        boolean keep = reason != WarManager.EndReason.ABANDON || s.abandonKeepChunks;
        if (loser != Side.NONE) {
            fate = plain("discord.fate-pending", kv);
        } else if (keep && s.noHomeTransfer && (takenByAtt + takenByDef) > 0) {
            fate = plain("discord.fate-chunks", kv);
        } else {
            fate = plain("discord.fate-nothing", kv);
        }

        StringBuilder emb = new StringBuilder("{");
        emb.append("\"title\":").append(q(plain(winner == null ? "discord.end-title-draw" : "discord.end-title", kv))).append(',');
        emb.append("\"color\":").append(winner == null ? 0x95A5A6 : 0x2ECC71).append(',');
        emb.append("\"fields\":[");
        emb.append(field(plain("discord.end-winner"), winner == null ? plain("discord.draw") : winner, true)).append(',');
        emb.append(field(plain("discord.end-type"), plain(type, kv), true)).append(',');
        emb.append(field(plain("discord.end-chunks"), plain("discord.end-chunks-text", kv), false)).append(',');
        emb.append(field(plain("discord.end-fate"), fate, false));
        emb.append("]}");
        send(s, emb.toString(), false);
    }

    /** Судьба проигравшего города после выбора победителя: kind = puppet | annex | none. */
    public void fate(String kind, String winner, String loser, Object... extra) {
        Settings s = plugin.settings();
        if (off(s)) return;
        Object[] kv = new Object[extra.length + 4];
        kv[0] = "winner";
        kv[1] = winner;
        kv[2] = "loser";
        kv[3] = loser;
        System.arraycopy(extra, 0, kv, 4, extra.length);
        String k = kind;
        if (kind.equals("annex")) {
            boolean deleted = true;
            for (int i = 0; i + 1 < extra.length; i += 2) {
                if ("deleted".equals(extra[i])) deleted = Boolean.TRUE.equals(extra[i + 1]);
            }
            if (!deleted) k = "annex-partial";
        }
        String json = "{\"title\":" + q(plain("discord.fate-" + k + "-title", kv))
                + ",\"description\":" + q(plain("discord.fate-" + k + "-text", kv))
                + ",\"color\":" + 0x9B59B6 + "}";
        send(s, json, false);
    }

    /** Пробное сообщение (команда /waradmin discord). */
    public boolean test() {
        Settings s = plugin.settings();
        if (off(s)) return false;
        send(s, "{\"description\":" + q(plain("discord.test")) + ",\"color\":" + 0x2ECC71 + "}", false);
        return true;
    }

    private static String field(String name, String value, boolean inline) {
        return "{\"name\":" + q(name) + ",\"value\":" + q(value) + ",\"inline\":" + inline + "}";
    }

    private void send(Settings s, String embedJson, boolean mention) {
        final String url = s.discordUrl;
        StringBuilder json = new StringBuilder("{");
        if (!s.discordUsername.isBlank()) json.append("\"username\":").append(q(s.discordUsername)).append(',');
        if (!s.discordAvatar.isBlank()) json.append("\"avatar_url\":").append(q(s.discordAvatar)).append(',');
        if (mention && !s.discordMention.isBlank()) json.append("\"content\":").append(q(s.discordMention)).append(',');
        json.append("\"embeds\":[").append(embedJson).append("]}");
        final byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);

        pool.execute(() -> {
            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
                    c.setRequestMethod("POST");
                    c.setConnectTimeout(5000);
                    c.setReadTimeout(5000);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    c.setRequestProperty("User-Agent", "TownyConquest");
                    try (OutputStream os = c.getOutputStream()) {
                        os.write(body);
                    }
                    int code = c.getResponseCode();
                    c.disconnect();
                    if (code == 429) {
                        Thread.sleep(2000);
                        continue;
                    }
                    if (code >= 400) plugin.getLogger().warning("Discord вебхук вернул код " + code);
                    return;
                } catch (InterruptedException ie) {
                    return;
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Не удалось отправить в Discord: " + ex.getMessage());
                    return;
                }
            }
        });
    }

    private static String q(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
                    else sb.append(ch);
            }
        }
        return sb.append('"').toString();
    }
}
