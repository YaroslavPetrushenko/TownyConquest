package ru.townyconquest.command;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.object.Town;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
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

/** /waradmin reload | list | start | end | skipprep | immunity | puppet | decisions | decide */
public final class WarAdminCommand implements TabExecutor {

    private final TownyConquest plugin;

    public WarAdminCommand(TownyConquest plugin) {
        this.plugin = plugin;
    }

    private WarManager wm() { return plugin.wars(); }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("townyconquest.admin")) {
            Msg.send(sender, "err.no-permission");
            return true;
        }
        try {
            run(sender, args);
        } catch (ConquestException ex) {
            sender.sendMessage(Msg.prefix() + ex.getMessage());
        } catch (Throwable t) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Ошибка команды /waradmin", t);
            Msg.send(sender, "err.internal", "error", String.valueOf(t.getMessage()));
        }
        return true;
    }

    private Town town(String name) throws ConquestException {
        Town t = TownyAPI.getInstance().getTown(name);
        if (t == null) throw ConquestException.of("err.unknown-town", "town", name);
        return t;
    }

    private void need(String[] args, int n, String usage) throws ConquestException {
        if (args.length < n) throw ConquestException.of("err.usage", "usage", usage);
    }

    private void run(CommandSender sender, String[] args) throws ConquestException {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            Msg.sendRaw(sender, "cmd.admin-help");
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload":
                plugin.reload();
                Msg.send(sender, "cmd.reloaded");
                break;
            case "list":
                if (wm().allWars().isEmpty()) Msg.send(sender, "cmd.list-empty");
                for (War w : wm().allWars()) {
                    Msg.sendRaw(sender, "cmd.list-entry", "attacker", w.attackerName, "defender", w.defenderName,
                            "phase", w.isActive() ? "бой" : "подготовка", "held", w.heldCount(), "total", w.chunks.size());
                }
                break;
            case "start": {
                need(args, 3, "/waradmin start <атакующий> <защитник> [now]");
                wm().adminStart(town(args[1]), town(args[2]), args.length >= 4 && args[3].equalsIgnoreCase("now"));
                Msg.send(sender, "cmd.ok");
                break;
            }
            case "end": {
                need(args, 2, "/waradmin end <город> [cancel|finish]");
                War w = wm().warOfTown(town(args[1]));
                if (w == null) throw ConquestException.of("err.not-in-war");
                String mode = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "cancel";
                if (!mode.equals("cancel") && !mode.equals("finish")) {
                    throw ConquestException.of("err.usage", "usage", "/waradmin end <город> [cancel|finish]");
                }
                boolean finish = mode.equals("finish");
                wm().endWar(w, finish ? WarManager.EndReason.EXPIRED : WarManager.EndReason.ADMIN_CANCEL);
                Msg.send(sender, "cmd.ok");
                break;
            }
            case "skipprep": {
                need(args, 2, "/waradmin skipprep <город>");
                War w = wm().warOfTown(town(args[1]));
                if (w == null) throw ConquestException.of("err.not-in-war");
                wm().skipPreparation(w);
                Msg.send(sender, "cmd.ok");
                break;
            }
            case "immunity": {
                need(args, 3, "/waradmin immunity <город> <часы|clear>");
                Town t = town(args[1]);
                if (args[2].equalsIgnoreCase("clear")) {
                    wm().setImmunity(t.getUUID(), null);
                } else {
                    double h;
                    try {
                        h = Double.parseDouble(args[2]);
                    } catch (NumberFormatException ex) {
                        throw ConquestException.of("err.usage", "usage", "/waradmin immunity <город> <часы|clear>");
                    }
                    wm().setImmunity(t.getUUID(), System.currentTimeMillis() + (long) (h * 3_600_000L));
                }
                Msg.send(sender, "cmd.ok");
                break;
            }
            case "discord":
                Msg.send(sender, plugin.discord().test() ? "cmd.discord-sent" : "cmd.discord-off");
                break;
            case "cooldown": {
                need(args, 3, "/waradmin cooldown <город> <часы|clear>");
                Town t = town(args[1]);
                if (args[2].equalsIgnoreCase("clear")) {
                    wm().setCooldown(t.getUUID(), null);
                } else {
                    double h;
                    try {
                        h = Double.parseDouble(args[2]);
                    } catch (NumberFormatException ex) {
                        throw ConquestException.of("err.usage", "usage", "/waradmin cooldown <город> <часы|clear>");
                    }
                    wm().setCooldown(t.getUUID(), System.currentTimeMillis() + (long) (h * 3_600_000L));
                }
                Msg.send(sender, "cmd.ok");
                break;
            }
            case "puppet": {
                need(args, 3, "/waradmin puppet set <марионетка> <хозяин> | remove <марионетка>");
                String act = args[1].toLowerCase(Locale.ROOT);
                if (act.equals("set")) {
                    need(args, 4, "/waradmin puppet set <марионетка> <хозяин>");
                    wm().setPuppet(town(args[2]), town(args[3]));
                } else if (act.equals("remove")) {
                    wm().releasePuppet(town(args[2]), null);
                } else {
                    throw ConquestException.of("err.usage", "usage", "/waradmin puppet set|remove ...");
                }
                Msg.send(sender, "cmd.ok");
                break;
            }
            case "decisions": {
                if (wm().allDecisions().isEmpty()) Msg.send(sender, "cmd.list-empty");
                for (PendingDecision d : wm().allDecisions()) {
                    sender.sendMessage(Msg.color("&7- &f" + d.attackerName + " &7-> &f" + d.defenderName
                            + " &7(осталось " + Msg.duration(d.expiresAt - System.currentTimeMillis()) + ")"));
                }
                for (Puppet p : wm().puppets().values()) {
                    Town v = TownyAPI.getInstance().getTown(p.vassal);
                    Town o = TownyAPI.getInstance().getTown(p.overlord);
                    sender.sendMessage(Msg.color("&dмарионетка &f" + (v == null ? "?" : v.getName())
                            + " &7-> &f" + (o == null ? "?" : o.getName())));
                }
                break;
            }
            case "decide": {
                need(args, 3, "/waradmin decide <город-победитель> <puppet|annex>");
                Town att = town(args[1]);
                PendingDecision found = null;
                for (PendingDecision d : wm().allDecisions()) if (d.attacker.equals(att.getUUID())) { found = d; break; }
                if (found == null) throw ConquestException.of("err.no-decision");
                Settings.DecisionAction a;
                switch (args[2].toLowerCase(Locale.ROOT)) {
                    case "puppet": a = Settings.DecisionAction.PUPPET; break;
                    case "annex": a = Settings.DecisionAction.ANNEX; break;
                    default: throw ConquestException.of("err.bad-action");
                }
                wm().resolveDecision(found, a);
                Msg.send(sender, "cmd.ok");
                break;
            }
            default:
                throw ConquestException.of("err.unknown-sub");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("townyconquest.admin")) return out;
        if (args.length <= 1) {
            for (String s : new String[]{"reload", "list", "start", "end", "skipprep", "immunity", "cooldown", "discord", "puppet", "decisions", "decide"}) out.add(s);
        } else {
            String sub = args[0].toLowerCase(Locale.ROOT);
            boolean towns = (sub.equals("start") && args.length <= 3)
                    || ((sub.equals("end") || sub.equals("skipprep") || sub.equals("immunity") || sub.equals("cooldown") || sub.equals("decide")) && args.length == 2)
                    || (sub.equals("puppet") && args.length >= 3 && args.length <= 4);
            if (towns) for (Town t : TownyAPI.getInstance().getTowns()) out.add(t.getName());
            if (sub.equals("puppet") && args.length == 2) { out.add("set"); out.add("remove"); }
            if (sub.equals("end") && args.length == 3) { out.add("cancel"); out.add("finish"); }
            if (sub.equals("start") && args.length == 4) out.add("now");
            if ((sub.equals("immunity") || sub.equals("cooldown")) && args.length == 3) out.add("clear");
            if (sub.equals("decide") && args.length == 3) { out.add("puppet"); out.add("annex"); }
        }
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return out.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).sorted().collect(Collectors.toList());
    }
}
