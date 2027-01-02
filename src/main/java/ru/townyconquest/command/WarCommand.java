package ru.townyconquest.command;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import ru.townyconquest.ConquestException;
import ru.townyconquest.Msg;
import ru.townyconquest.Settings;
import ru.townyconquest.TownyConquest;
import ru.townyconquest.WarManager;
import ru.townyconquest.model.PendingDecision;
import ru.townyconquest.model.Puppet;
import ru.townyconquest.model.War;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** /war declare | status | list | surrender | abandon | decide | release */
public final class WarCommand implements TabExecutor {

    private final TownyConquest plugin;

    public WarCommand(TownyConquest plugin) {
        this.plugin = plugin;
    }

    private WarManager wm() { return plugin.wars(); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        try {
            run(sender, args);
        } catch (ConquestException ex) {
            sender.sendMessage(Msg.prefix() + ex.getMessage());
        } catch (Throwable t) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Ошибка команды /war", t);
            Msg.send(sender, "err.internal", "error", String.valueOf(t.getMessage()));
        }
        return true;
    }

    private void run(CommandSender sender, String[] args) throws ConquestException {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            Msg.sendRaw(sender, "cmd.help");
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "declare": declare(sender, args); break;
            case "status": case "info": status(sender, args); break;
            case "list": list(sender); break;
            case "surrender": wm().surrender(player(sender)); Msg.send(sender, "cmd.surrendered"); break;
            case "abandon": wm().abandon(player(sender)); Msg.send(sender, "cmd.abandoned"); break;
            case "decide": decide(sender, args); break;
            case "release": release(sender, args); break;
            default: throw ConquestException.of("err.unknown-sub");
        }
    }

    private Player player(CommandSender s) throws ConquestException {
        if (s instanceof Player) return (Player) s;
        throw ConquestException.of("err.player-only");
    }

    private Town townArg(String name) throws ConquestException {
        Town t = TownyAPI.getInstance().getTown(name);
        if (t == null) throw ConquestException.of("err.unknown-town", "town", name);
        return t;
    }

    // ------------------------------------------------------------------ declare

    private void declare(CommandSender sender, String[] args) throws ConquestException {
        Player p = player(sender);
        if (!p.hasPermission("townyconquest.declare")) throw ConquestException.of("err.no-permission");
        if (args.length < 2) throw ConquestException.of("err.usage", "usage", "/war declare <город>");
        Town def = townArg(args[1]);
        Settings s = plugin.settings();
        boolean confirmed = args.length >= 3 && args[2].equalsIgnoreCase("confirm");
        if (s.requireConfirm && !confirmed) {
            wm().validateDeclare(p, def);
            Msg.send(p, "declare.confirm", "town", def.getName(), "prep", Msg.duration(s.prepMillis),
                    "duration", Msg.duration(s.durationMillis));
            return;
        }
        wm().declare(p, def);
    }

    // ------------------------------------------------------------------ status / list

    private void status(CommandSender sender, String[] args) throws ConquestException {
        Town t;
        if (args.length >= 2) {
            t = townArg(args[1]);
        } else {
            Player p = player(sender);
            Resident r = TownyAPI.getInstance().getResident(p);
            t = r == null ? null : r.getTownOrNull();
            if (t == null) throw ConquestException.of("err.no-town");
        }
        War w = wm().warOfTown(t);
        long now = System.currentTimeMillis();
        if (w == null) {
            if (args.length >= 2) Msg.send(sender, "cmd.status-none-town", "town", t.getName());
            else Msg.send(sender, "cmd.status-none");
        } else {
            Msg.sendRaw(sender, "cmd.status-header", "attacker", w.attackerName, "defender", w.defenderName);
            if (w.isActive()) Msg.sendRaw(sender, "cmd.status-phase-active", "time", Msg.duration(w.endsAt - now));
            else Msg.sendRaw(sender, "cmd.status-phase-prep", "time", Msg.duration(w.activeAt - now));
            Msg.sendRaw(sender, "cmd.status-chunks", "attacker", w.attackerName, "defender", w.defenderName,
                    "a_held", w.capturedOf(true), "a_total", w.totalOf(true),
                    "d_held", w.capturedOf(false), "d_total", w.totalOf(false));
            Msg.sendRaw(sender, "cmd.status-homes", "attacker", w.attackerName, "defender", w.defenderName,
                    "a_home", Msg.get(w.homeCaptured(true) ? "cmd.status-home-held" : "cmd.status-home-safe"),
                    "d_home", Msg.get(w.homeCaptured(false) ? "cmd.status-home-held" : "cmd.status-home-safe"));
        }
        Long imm = wm().immunityUntil(t.getUUID());
        if (imm != null && imm > now) Msg.sendRaw(sender, "cmd.status-immunity", "time", Msg.duration(imm - now));
        Long cd = wm().cooldownUntil(t.getUUID());
        if (cd != null && cd > now) Msg.sendRaw(sender, "cmd.status-cooldown", "time", Msg.duration(cd - now));
        Puppet pup = wm().puppetOf(t);
        if (pup != null) {
            Town o = TownyAPI.getInstance().getTown(pup.overlord);
            Msg.sendRaw(sender, "cmd.status-puppet", "overlord", o == null ? "?" : o.getName());
        }
        List<Puppet> mine = wm().puppetsOf(t);
        if (!mine.isEmpty()) {
            String names = mine.stream().map(x -> {
                Town v = TownyAPI.getInstance().getTown(x.vassal);
                return v == null ? "?" : v.getName();
            }).collect(Collectors.joining(", "));
            Msg.sendRaw(sender, "cmd.status-overlord", "list", names);
        }
    }

    private void list(CommandSender sender) {
        if (wm().allWars().isEmpty()) {
            Msg.send(sender, "cmd.list-empty");
            return;
        }
        Msg.sendRaw(sender, "cmd.list-header");
        for (War w : wm().allWars()) {
            Msg.sendRaw(sender, "cmd.list-entry", "attacker", w.attackerName, "defender", w.defenderName,
                    "phase", w.isActive() ? "бой" : "подготовка", "held", w.heldCount(), "total", w.chunks.size());
        }
    }

    // ------------------------------------------------------------------ decide / release

    private void decide(CommandSender sender, String[] args) throws ConquestException {
        Player p = player(sender);
        if (args.length < 2) throw ConquestException.of("err.usage", "usage", "/war decide <puppet|annex> [город]");
        Settings.DecisionAction action;
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "puppet": action = Settings.DecisionAction.PUPPET; break;
            case "annex": action = Settings.DecisionAction.ANNEX; break;
            default: throw ConquestException.of("err.bad-action");
        }
        PendingDecision d = wm().findDecision(p.getUniqueId(), args.length >= 3 ? args[2] : null);
        wm().resolveDecision(d, action);
        Msg.send(p, "cmd.decided");
    }

    private void release(CommandSender sender, String[] args) throws ConquestException {
        Player p = player(sender);
        if (args.length < 2) throw ConquestException.of("err.usage", "usage", "/war release <город>");
        Resident r = TownyAPI.getInstance().getResident(p);
        Town mine = r == null ? null : r.getTownOrNull();
        if (mine == null) throw ConquestException.of("err.no-town");
        if (!wm().canLead(r, mine)) throw ConquestException.of("err.not-leader");
        wm().releasePuppet(townArg(args[1]), mine);
        Msg.send(p, "cmd.released");
    }

    // ------------------------------------------------------------------ tab

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length <= 1) {
            for (String s : new String[]{"declare", "status", "list", "surrender", "abandon", "decide", "release", "help"}) out.add(s);
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("declare") || sub.equals("status") || sub.equals("info")) {
                for (Town t : TownyAPI.getInstance().getTowns()) out.add(t.getName());
            } else if (sub.equals("decide")) {
                out.add("puppet");
                out.add("annex");
            } else if (sub.equals("release")) {
                for (Puppet p : wm().puppets().values()) {
                    Town v = TownyAPI.getInstance().getTown(p.vassal);
                    if (v != null) out.add(v.getName());
                }
            }
        } else if (args.length == 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("declare")) out.add("confirm");
            else if (sub.equals("decide") && sender instanceof Player) {
                for (PendingDecision d : wm().decisionsFor(((Player) sender).getUniqueId())) out.add(d.defenderName);
            }
        }
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).sorted().collect(Collectors.toList());
    }
}
