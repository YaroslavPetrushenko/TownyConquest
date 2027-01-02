package ru.townyconquest;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.TownyEconomyHandler;
import com.palmergames.bukkit.towny.TownyUniverse;
import com.palmergames.bukkit.towny.event.DeleteTownEvent;
import com.palmergames.bukkit.towny.object.Nation;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.TownBlockType;
import com.palmergames.bukkit.towny.object.WorldCoord;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import ru.townyconquest.model.ChunkState;
import ru.townyconquest.model.PendingDecision;
import ru.townyconquest.model.Puppet;
import ru.townyconquest.model.Side;
import ru.townyconquest.model.War;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** Вся логика войн: объявление, захват чанков, итоги, марионетки, сохранение. */
public final class WarManager {

    public enum EndReason { EXPIRED, ALL_CAPTURED, HOME_CAPTURED, SURRENDER, ABANDON, ADMIN_CANCEL, TOWN_GONE }

    private static final int CHUNK = 16;

    private final TownyConquest plugin;
    private final Map<UUID, War> wars = new LinkedHashMap<>();
    private final Map<UUID, War> warByTown = new HashMap<>();
    private final Map<WorldCoord, War> chunkIndex = new HashMap<>();
    private final Map<UUID, Long> immunity = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final Map<UUID, Puppet> puppets = new LinkedHashMap<>();
    private final Map<UUID, PendingDecision> decisions = new LinkedHashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();

    private BukkitTask task;
    private long lastTick;
    private long lastPay;
    private long lastSave;
    private boolean dirty;

    public WarManager(TownyConquest plugin) {
        this.plugin = plugin;
    }

    private Settings S() { return plugin.settings(); }

    private static long now() { return System.currentTimeMillis(); }

    private static Town town(UUID id) { return id == null ? null : TownyAPI.getInstance().getTown(id); }

    // ------------------------------------------------------------------ lifecycle

    public void start() {
        load();
        lastTick = now();
        if (lastPay == 0) lastPay = now();
        restartTask();
    }

    public void restartTask() {
        if (task != null) task.cancel();
        pruneDisabledWorldChunks();
        lastTick = now();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, S().tickInterval);
    }

    /** Убирает из активных войн чанки миров, где войны отключены (например, после reload). */
    private void pruneDisabledWorldChunks() {
        boolean changed = false;
        for (War w : wars.values()) {
            boolean removed = w.chunks.keySet().removeIf(wc -> S().isWorldDisabled(wc.getWorldName()));
            if (removed) changed = true;
            if (w.homeAtt != null && !w.chunks.containsKey(w.homeAtt)) w.homeAtt = null;
            if (w.homeDef != null && !w.chunks.containsKey(w.homeDef)) w.homeDef = null;
        }
        chunkIndex.clear();
        for (War w : wars.values()) if (w.isActive()) indexChunks(w);
        if (changed) dirty = true;
    }

    public void stop() {
        if (task != null) task.cancel();
        for (BossBar b : bars.values()) b.removeAll();
        bars.clear();
        save();
    }

    // ------------------------------------------------------------------ queries

    public Collection<War> allWars() { return Collections.unmodifiableCollection(wars.values()); }

    public Collection<PendingDecision> allDecisions() { return Collections.unmodifiableCollection(decisions.values()); }

    public Map<UUID, Puppet> puppets() { return Collections.unmodifiableMap(puppets); }

    public War warOfTown(Town t) { return t == null ? null : warByTown.get(t.getUUID()); }

    /** Активная (боевая) война, чья территория включает этот чанк. */
    public War activeWarAt(WorldCoord wc) {
        War w = chunkIndex.get(wc);
        return w != null && w.isActive() && wars.get(w.id) == w ? w : null;
    }

    public War activeWarAt(Location l) {
        if (l == null || l.getWorld() == null) return null;
        if (chunkIndex.isEmpty()) return null;
        return chunkIndex.get(WorldCoord.parseWorldCoord(l));
    }

    /** Чей это чанк по происхождению (город-атакующий или защитник); NONE если чанка нет в войне. */
    public Side ownerSide(War w, WorldCoord wc) {
        ChunkState cs = w.chunks.get(wc);
        if (cs == null) return Side.NONE;
        return cs.ownerAttacker ? Side.ATTACKER : Side.DEFENDER;
    }

    /** Центр города: чанк со спавном (/t spawn), иначе чанк домашнего блока. */
    private WorldCoord centerOf(Town t) {
        try {
            Location sp = t.getSpawnOrNull();
            if (sp != null && sp.getWorld() != null) {
                WorldCoord wc = WorldCoord.parseWorldCoord(sp);
                TownBlock tb = wc.getTownBlockOrNull();
                if (tb != null && tb.hasTown() && t.getUUID().equals(tb.getTownOrNull().getUUID())) return wc;
            }
        } catch (Throwable ignored) { }
        TownBlock hb = t.getHomeBlockOrNull();
        return hb == null ? null : hb.getWorldCoord();
    }

    public Long immunityUntil(UUID town) { return immunity.get(town); }

    public Long cooldownUntil(UUID town) { return cooldown.get(town); }

    public Puppet puppetOf(Town vassal) { return vassal == null ? null : puppets.get(vassal.getUUID()); }

    public boolean hasPendingDecision(Town t) {
        if (t == null) return false;
        for (PendingDecision d : decisions.values()) {
            if (d.attacker.equals(t.getUUID()) || d.defender.equals(t.getUUID())) return true;
        }
        return false;
    }

    public List<Puppet> puppetsOf(Town overlord) {
        List<Puppet> out = new ArrayList<>();
        if (overlord == null) return out;
        for (Puppet p : puppets.values()) if (p.overlord.equals(overlord.getUUID())) out.add(p);
        return out;
    }

    /** Решения, которые сейчас может принять этот игрок (он - старший по званию в сети у победителя). */
    public List<PendingDecision> decisionsFor(UUID player) {
        List<PendingDecision> out = new ArrayList<>();
        for (PendingDecision d : decisions.values()) {
            Player top = topDecider(d);
            if (top != null && top.getUniqueId().equals(player)) out.add(d);
        }
        return out;
    }

    // ------------------------------------------------------------------ sides

    public Side sideOfTown(War w, Town t) {
        if (t == null) return Side.NONE;
        UUID id = t.getUUID();
        if (id.equals(w.attacker)) return Side.ATTACKER;
        if (id.equals(w.defender)) return Side.DEFENDER;
        if (S().nationMembersParticipate) {
            Nation n = t.getNationOrNull();
            if (n != null) {
                Town a = town(w.attacker);
                Nation an = a == null ? null : a.getNationOrNull();
                if (an != null && an.getUUID().equals(n.getUUID())) return Side.ATTACKER;
                Town d = town(w.defender);
                Nation dn = d == null ? null : d.getNationOrNull();
                if (dn != null && dn.getUUID().equals(n.getUUID())) return Side.DEFENDER;
            }
        }
        return Side.NONE;
    }

    public Side sideOf(War w, Player p) {
        Resident r = TownyAPI.getInstance().getResident(p);
        if (r == null) return Side.NONE;
        return sideOfTown(w, r.getTownOrNull());
    }

    public War warOfPlayer(Player p) {
        for (War w : wars.values()) if (sideOf(w, p) != Side.NONE) return w;
        return null;
    }

    /** Может ли игрок объявлять войну от имени города (настройки declare). */
    public boolean canDeclare(Resident r, Town t) {
        Settings s = S();
        if (r == null || t == null) return false;
        Town rt = r.getTownOrNull();
        if (rt == null || !rt.getUUID().equals(t.getUUID())) return false;
        if (s.allowMayor && r.isMayor()) return true;
        if (s.allowKing && r.isKing()) return true;
        for (String rank : s.allowedTownRanks) if (r.hasTownRank(rank)) return true;
        for (String rank : s.allowedNationRanks) if (r.hasNationRank(rank)) return true;
        return false;
    }

    /**
     * Может ли игрок управлять городом в уже идущей войне (сдаться, выйти, освободить марионетку).
     * Настройки declare.allow-mayor/allow-king ограничивают только объявление войны.
     */
    public boolean canLead(Resident r, Town t) {
        Settings s = S();
        if (r == null || t == null) return false;
        Town rt = r.getTownOrNull();
        if (rt == null || !rt.getUUID().equals(t.getUUID())) return false;
        if (r.isMayor() || r.isKing()) return true;
        for (String rank : s.allowedTownRanks) if (r.hasTownRank(rank)) return true;
        for (String rank : s.allowedNationRanks) if (r.hasNationRank(rank)) return true;
        return false;
    }

    private int onlineOnSide(Town t, boolean includeNation) {
        Set<UUID> counted = new HashSet<>();
        for (Player p : TownyAPI.getInstance().getOnlinePlayersInTown(t)) counted.add(p.getUniqueId());
        if (includeNation) {
            Nation n = t.getNationOrNull();
            if (n != null) for (Player p : TownyAPI.getInstance().getOnlinePlayersInNation(n)) counted.add(p.getUniqueId());
        }
        return counted.size();
    }

    // ------------------------------------------------------------------ declare

    /** Все проверки объявления; возвращает город игрока. */
    public Town validateDeclare(Player p, Town def) throws ConquestException {
        Resident r = TownyAPI.getInstance().getResident(p);
        Town att = r == null ? null : r.getTownOrNull();
        if (att == null) throw ConquestException.of("err.no-town");
        if (!canDeclare(r, att)) throw ConquestException.of("err.not-leader");
        checkDeclare(att, def);
        return att;
    }

    public War declare(Player p, Town def) throws ConquestException {
        Town att = validateDeclare(p, def);
        chargeDeclare(att);
        return createWar(att, def, p.getUniqueId(), true);
    }

    /** Админский старт без проверок объявления (но город не может быть в двух войнах). */
    public War adminStart(Town att, Town def, boolean skipPrep) throws ConquestException {
        if (att.getUUID().equals(def.getUUID())) throw ConquestException.of("err.same-town");
        if (warByTown.containsKey(att.getUUID())) throw ConquestException.of("err.attacker-in-war");
        if (warByTown.containsKey(def.getUUID())) throw ConquestException.of("err.defender-in-war", "town", def.getName());
        War w = createWar(att, def, null, false);
        if (skipPrep) skipPreparation(w);
        return w;
    }

    public void checkDeclare(Town att, Town def) throws ConquestException {
        Settings s = S();
        if (def == null) throw ConquestException.of("err.unknown-town", "town", "?");
        if (att.getUUID().equals(def.getUUID())) throw ConquestException.of("err.same-town");
        if (att.isRuined() || def.isRuined()) throw ConquestException.of("err.ruined");

        TownBlock ah = att.getHomeBlockOrNull();
        TownBlock dh = def.getHomeBlockOrNull();
        if ((ah != null && S().isWorldDisabled(ah.getWorldCoord().getWorldName()))
                || (dh != null && S().isWorldDisabled(dh.getWorldCoord().getWorldName()))
                || !hasEnabledClaims(att) || !hasEnabledClaims(def)) {
            throw ConquestException.of("err.world-disabled");
        }
        if (dh != null) {
            String dw = dh.getWorldCoord().getWorldName();
            if (ah != null) {
                String aw = ah.getWorldCoord().getWorldName();
                if (s.requireSameWorld && !aw.equals(dw)) throw ConquestException.of("err.different-world");
                if (s.maxDistance > 0 && aw.equals(dw)) {
                    double dx = (ah.getX() - dh.getX()) * (double) CHUNK;
                    double dz = (ah.getZ() - dh.getZ()) * (double) CHUNK;
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist > s.maxDistance) {
                        throw ConquestException.of("err.too-far", "max", (int) s.maxDistance, "dist", (int) dist);
                    }
                }
            }
        }

        Nation an = att.getNationOrNull();
        Nation dn = def.getNationOrNull();
        if (!s.allowSameNation && an != null && dn != null && an.getUUID().equals(dn.getUUID())) {
            throw ConquestException.of("err.same-nation");
        }
        if (s.respectNeutral && def.isNeutral()) throw ConquestException.of("err.neutral", "town", def.getName());

        if (warByTown.containsKey(att.getUUID())) throw ConquestException.of("err.attacker-in-war");
        if (warByTown.containsKey(def.getUUID())) throw ConquestException.of("err.defender-in-war", "town", def.getName());
        for (PendingDecision d : decisions.values()) {
            if (d.attacker.equals(att.getUUID()) || d.defender.equals(att.getUUID())
                    || d.attacker.equals(def.getUUID()) || d.defender.equals(def.getUUID())) {
                throw ConquestException.of("err.pending-decision");
            }
        }
        Puppet pp = puppets.get(def.getUUID());
        if (!s.overlordCanAttack && pp != null && pp.overlord.equals(att.getUUID())) throw ConquestException.of("err.overlord");

        long now = now();
        Long imm = immunity.get(def.getUUID());
        if (imm != null && imm > now) throw ConquestException.of("err.immune", "town", def.getName(), "time", Msg.duration(imm - now));
        Long cd = cooldown.get(att.getUUID());
        if (cd != null && cd > now) throw ConquestException.of("err.cooldown", "time", Msg.duration(cd - now));
        if (s.newTownProtectionHours > 0) {
            long left = def.getRegistered() + (long) (s.newTownProtectionHours * 3_600_000L) - now;
            if (left > 0) throw ConquestException.of("err.new-town", "town", def.getName(), "time", Msg.duration(left));
        }

        int na = onlineOnSide(att, s.nationMembersParticipate);
        if (na < s.minOnlineAttackers) throw ConquestException.of("err.online-attackers", "min", s.minOnlineAttackers, "now", na);
        int nd = onlineOnSide(def, s.nationMembersParticipate);
        if (nd < s.minOnlineDefenders) {
            throw ConquestException.of("err.online-defenders", "town", def.getName(), "min", s.minOnlineDefenders, "now", nd);
        }
        if (def.getNumTownBlocks() < s.minDefenderChunks) throw ConquestException.of("err.few-chunks", "min", s.minDefenderChunks);
        if (s.declareCost > 0 && TownyEconomyHandler.isActive() && !att.getAccount().canPayFromHoldings(s.declareCost)) {
            throw ConquestException.of("err.no-money", "cost", TownyEconomyHandler.getFormattedBalance(s.declareCost));
        }
    }

    private boolean hasEnabledClaims(Town t) {
        if (t == null) return false;
        for (TownBlock tb : t.getTownBlocks()) {
            if (!S().isWorldDisabled(tb.getWorldCoord().getWorldName())) return true;
        }
        return false;
    }

    /** Списывает стоимость объявления; если оплата не прошла (например, ошибка экономики) - война не начинается. */
    private void chargeDeclare(Town att) throws ConquestException {
        double cost = S().declareCost;
        if (cost > 0 && TownyEconomyHandler.isActive()) {
            if (!att.getAccount().withdraw(cost, "Объявление войны")) {
                throw ConquestException.of("err.no-money", "cost", TownyEconomyHandler.getFormattedBalance(cost));
            }
        }
    }

    /** Создаёт войну без проверок (проверки - в declare / админ-команде). */
    public War createWar(Town att, Town def, UUID declarer, boolean applyCooldown) {
        Settings s = S();
        long now = now();
        War w = new War(UUID.randomUUID(), att.getUUID(), def.getUUID());
        w.attackerName = att.getName();
        w.defenderName = def.getName();
        w.declarer = declarer;
        w.declaredAt = now;
        w.activeAt = now + s.prepMillis;
        w.endsAt = w.activeAt + s.durationMillis;
        w.phase = s.prepMillis > 0 ? War.Phase.PREPARATION : War.Phase.ACTIVE;

        w.homeAtt = centerOf(att);
        w.homeDef = centerOf(def);
        for (TownBlock tb : new ArrayList<>(att.getTownBlocks())) addChunk(w, tb.getWorldCoord(), true, w.homeAtt);
        for (TownBlock tb : new ArrayList<>(def.getTownBlocks())) addChunk(w, tb.getWorldCoord(), false, w.homeDef);
        if (w.homeAtt != null && !w.chunks.containsKey(w.homeAtt)) w.homeAtt = null;
        if (w.homeDef != null && !w.chunks.containsKey(w.homeDef)) w.homeDef = null;
        register(w);
        if (applyCooldown) cooldown.put(att.getUUID(), now + s.attackerCooldownMillis);

        Object[] kv = {"attacker", w.attackerName, "defender", w.defenderName, "prep", Msg.duration(s.prepMillis),
                "duration", Msg.duration(s.durationMillis)};
        if (s.bcDeclare) Msg.broadcast("declare.broadcast", kv);
        else broadcastWar(w, "declare.broadcast", kv);
        messageTown(def, "declare.target-warning", kv);
        try {
            plugin.discord().warDeclared(w, att, def);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Не удалось подготовить объявление войны для Discord", t);
        }
        if (w.phase == War.Phase.ACTIVE) announceStart(w);
        dirty = true;
        save();
        return w;
    }

    private void addChunk(War w, WorldCoord wc, boolean ownerAttacker, WorldCoord home) {
        if (w.chunks.containsKey(wc)) return;
        if (S().isWorldDisabled(wc.getWorldName())) return;
        ChunkState cs = new ChunkState();
        cs.ownerAttacker = ownerAttacker;
        cs.home = wc.equals(home);
        w.chunks.put(wc, cs);
    }

    private void register(War w) {
        wars.put(w.id, w);
        warByTown.put(w.attacker, w);
        warByTown.put(w.defender, w);
        if (w.isActive()) indexChunks(w);
    }

    private void indexChunks(War w) {
        for (WorldCoord wc : w.chunks.keySet()) chunkIndex.put(wc, w);
    }

    private void activate(War w) {
        w.phase = War.Phase.ACTIVE;
        indexChunks(w);
        announceStart(w);
        dirty = true;
    }

    private void announceStart(War w) {
        Object[] kv = {"attacker", w.attackerName, "defender", w.defenderName,
                "duration", Msg.duration(Math.max(0, w.endsAt - now()))};
        broadcastWar(w, "war.started", kv);
        broadcastWar(w, "war.started-hint", kv);
    }

    public void skipPreparation(War w) {
        if (w.phase == War.Phase.PREPARATION) {
            w.activeAt = now();
            w.endsAt = w.activeAt + S().durationMillis;
            activate(w);
        }
    }

    // ------------------------------------------------------------------ tick

    private void tick() {
        try {
            doTick();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Ошибка в тике войн", t);
        }
    }

    private void doTick() {
        long now = now();
        double dt = Math.min(5.0, Math.max(0, (now - lastTick) / 1000.0));
        lastTick = now;

        for (War w : new ArrayList<>(wars.values())) {
            if (town(w.attacker) == null || town(w.defender) == null) {
                endWar(w, EndReason.TOWN_GONE);
                continue;
            }
            if (w.phase == War.Phase.PREPARATION && now >= w.activeAt) activate(w);
            if (w.isActive() && now >= w.endsAt) endWar(w, EndReason.EXPIRED);
        }

        Map<UUID, Presence> presence = new HashMap<>();
        if (!chunkIndex.isEmpty()) updateCapture(dt, presence);
        updateBars(presence);
        upkeep(now);

        long every = dirty ? 10_000L : S().autosaveMinutes * 60_000L;
        if (now - lastSave > every) save();
    }

    private static final class Presence {
        final War war;
        final WorldCoord coord;
        final Side side;

        Presence(War war, WorldCoord coord, Side side) {
            this.war = war;
            this.coord = coord;
            this.side = side;
        }
    }

    private void updateCapture(double dt, Map<UUID, Presence> presence) {
        Settings s = S();
        Map<WorldCoord, int[]> counts = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead() || !s.countGameModes.contains(p.getGameMode())) continue;
            WorldCoord wc = WorldCoord.parseWorldCoord(p.getLocation());
            War w = activeWarAt(wc);
            if (w == null) continue;
            Side side = sideOf(w, p);
            if (side == Side.NONE) continue;
            counts.computeIfAbsent(wc, k -> new int[2])[side == Side.ATTACKER ? 0 : 1]++;
            presence.put(p.getUniqueId(), new Presence(w, wc, side));
        }

        long now = now();
        for (War w : new ArrayList<>(wars.values())) {
            if (!w.isActive()) continue;
            boolean changed = false;
            for (Map.Entry<WorldCoord, ChunkState> e : w.chunks.entrySet()) {
                WorldCoord wc = e.getKey();
                ChunkState cs = e.getValue();
                int[] c = counts.get(wc);
                cs.attackers = c == null ? 0 : c[0];
                cs.defenders = c == null ? 0 : c[1];
                if (stepChunk(w, wc, cs, dt, now)) changed = true;
            }
            if (changed) dirty = true;

            // Центр удерживается врагом дольше времени на отбивание - его владелец проигрывает
            Side homeLoser = expiredHomeLoser(w, now);
            if (homeLoser != Side.NONE) {
                w.loser = homeLoser;
                endWar(w, EndReason.HOME_CAPTURED);
                continue;
            }
            if (!s.endWhenAllCaptured || !wars.containsKey(w.id)) continue;
            Side allLoser = allCapturedLoser(w);
            if (allLoser != Side.NONE) {
                w.loser = allLoser;
                endWar(w, EndReason.ALL_CAPTURED);
            }
        }
    }

    /** Один шаг захвата чанка. Возвращает true, если чанк сменил статус (захвачен / отбит). */
    private boolean stepChunk(War w, WorldCoord wc, ChunkState cs, double dt, long timestamp) {
        Settings s = S();
        if (s.isWorldDisabled(wc.getWorldName())) {
            cs.status = ChunkState.Status.IDLE;
            return false;
        }
        // Захватывает противник владельца чанка; когда чанк захвачен - отбивает владелец
        int ownerCount = cs.ownerAttacker ? cs.attackers : cs.defenders;
        int enemyCount = cs.ownerAttacker ? cs.defenders : cs.attackers;
        int pushers;
        int opposers;
        if (!cs.captured) {
            pushers = enemyCount;
            opposers = ownerCount;
        } else {
            if (!s.recapture) { cs.status = ChunkState.Status.IDLE; return false; }
            pushers = ownerCount;
            opposers = enemyCount;
        }

        boolean advantage = pushers >= s.minPlayers
                && (s.advantageMode == Settings.AdvantageMode.NO_ENEMIES ? opposers == 0 : pushers > opposers);
        boolean pathOk = cs.captured || pathOpen(w, wc, cs);
        // Отбивание центра защитниками идёт по своему времени, обычный захват - chunk-seconds (центр - с множителем)
        double need = cs.home && cs.captured ? s.homeRecaptureSeconds : s.chunkSeconds * (cs.home ? s.homeMultiplier : 1.0);

        if (advantage && pathOk) {
            double mult = Math.min(s.maxSpeed, 1.0 + s.extraPlayerBonus * (pushers - 1));
            cs.progress += dt / need * mult;
            cs.status = ChunkState.Status.CAPTURING;
        } else {
            boolean contested = pushers > 0 && opposers > 0;
            if (pushers > 0 && advantage && !pathOk) cs.status = ChunkState.Status.NO_PATH;
            else if (contested) cs.status = ChunkState.Status.CONTESTED;
            else if (pushers > 0 && !pathOk) cs.status = ChunkState.Status.NO_PATH;
            else cs.status = ChunkState.Status.IDLE;

            if (cs.progress > 0 && !(contested && s.freezeWhenContested)) {
                if (s.decaySeconds <= 0) cs.progress = 0;
                else cs.progress = Math.max(0, cs.progress - dt / s.decaySeconds);
            }
        }

        if (cs.progress >= 1.0) {
            cs.progress = 0;
            cs.captured = !cs.captured;
            cs.capturedAt = cs.captured ? timestamp : 0;
            cs.status = ChunkState.Status.IDLE;
            announceFlip(w, wc, cs);
            return true;
        }
        return false;
    }

    /** Кто проигрывает по истёкшему времени удержания центра (если оба — у кого центр захвачен раньше). */
    private Side expiredHomeLoser(War w, long now) {
        long grace = S().homeGraceMillis;
        ChunkState a = w.homeAtt == null ? null : w.chunks.get(w.homeAtt);
        ChunkState d = w.homeDef == null ? null : w.chunks.get(w.homeDef);
        boolean ac = a != null && a.captured && now - a.capturedAt >= grace;
        boolean dc = d != null && d.captured && now - d.capturedAt >= grace;
        if (ac && dc) return a.capturedAt <= d.capturedAt ? Side.ATTACKER : Side.DEFENDER;
        if (ac) return Side.ATTACKER;
        if (dc) return Side.DEFENDER;
        return Side.NONE;
    }

    /** Кто проигрывает, если у него захвачены все чанки. */
    private Side allCapturedLoser(War w) {
        boolean attAll = w.totalOf(true) > 0 && w.capturedOf(true) == w.totalOf(true);
        boolean defAll = w.totalOf(false) > 0 && w.capturedOf(false) == w.totalOf(false);
        if (attAll && defAll) {
            Side byHome = earliestCapturedHomeLoser(w);
            return byHome != Side.NONE ? byHome : Side.DEFENDER;
        }
        if (attAll) return Side.ATTACKER;
        if (defAll) return Side.DEFENDER;
        return Side.NONE;
    }

    /**
     * Чанк можно захватить, только если рядом есть "открытая" сторона (путь): уже захваченный чанк
     * того же города, собственная земля захватчика (если города соседствуют) или граница территории.
     */
    private boolean pathOpen(War w, WorldCoord wc, ChunkState cs) {
        Settings s = S();
        int[][] dirs = s.pathDiagonal
                ? new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}
                : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        boolean sameOwnerNeighbor = false;
        boolean sameOwnerCaptured = false;
        boolean enemyControlled = false;
        boolean outsideNeighbor = false;
        for (int[] d : dirs) {
            ChunkState ns = w.chunks.get(wc.add(d[0], d[1]));
            if (ns == null) {
                outsideNeighbor = true;
            } else if (ns.ownerAttacker == cs.ownerAttacker) {
                sameOwnerNeighbor = true;
                if (ns.captured) {
                    sameOwnerCaptured = true;
                    enemyControlled = true;
                }
            } else if (!ns.captured) {
                enemyControlled = true;
            }
        }

        if (cs.home && s.homeRequiresCapturedNeighbor && sameOwnerNeighbor) return sameOwnerCaptured;
        if (enemyControlled) return true;
        return s.pathBorderOpen && outsideNeighbor;
    }

    private void announceFlip(War w, WorldCoord wc, ChunkState cs) {
        Settings s = S();
        String owner = cs.ownerAttacker ? w.attackerName : w.defenderName;
        String captor = cs.ownerAttacker ? w.defenderName : w.attackerName;
        Object[] kv = {"attacker", captor, "defender", owner, "x", wc.getX() * CHUNK, "z", wc.getZ() * CHUNK,
                "held", w.capturedOf(cs.ownerAttacker), "total", w.totalOf(cs.ownerAttacker),
                "grace", Msg.duration(s.homeGraceMillis)};
        String key;
        if (cs.captured) key = cs.home ? "capture.home-captured" : "capture.chunk-captured";
        else key = cs.home ? "capture.home-retaken" : "capture.chunk-retaken";
        if (s.bcChunkGlobal || cs.home) Msg.broadcast(key, kv);
        else broadcastWar(w, key, kv);
    }

    // ------------------------------------------------------------------ boss bars

    private void updateBars(Map<UUID, Presence> presence) {
        Settings s = S();
        if (!s.bossbar) {
            if (!bars.isEmpty()) {
                for (BossBar b : bars.values()) b.removeAll();
                bars.clear();
            }
            return;
        }
        long now = now();
        for (Player p : Bukkit.getOnlinePlayers()) {
            String title = null;
            double progress = 0;
            BarColor color = BarColor.WHITE;

            Presence pr = presence.get(p.getUniqueId());
            if (pr != null) {
                War w = pr.war;
                ChunkState cs = w.chunks.get(pr.coord);
                if (cs != null) {
                    String key;
                    if (cs.captured) {
                        key = cs.status == ChunkState.Status.CAPTURING ? "bossbar.capturing-held" : "bossbar.idle-held";
                    } else {
                        switch (cs.status) {
                            case CAPTURING: key = "bossbar.capturing"; break;
                            case CONTESTED: key = "bossbar.contested"; break;
                            case NO_PATH: key = "bossbar.no-path"; break;
                            default: key = "bossbar.idle";
                        }
                    }
                    title = Msg.get(key, "x", pr.coord.getX() * CHUNK, "z", pr.coord.getZ() * CHUNK,
                            "percent", (int) Math.round(cs.progress * 100), "attackers", cs.attackers,
                            "defenders", cs.defenders, "defender", cs.ownerAttacker ? w.attackerName : w.defenderName,
                            "home", cs.home ? Msg.get("bossbar.home-tag") : "");
                    progress = cs.captured && cs.status != ChunkState.Status.CAPTURING ? 1.0 : cs.progress;
                    color = cs.captured ? BarColor.GREEN : (cs.status == ChunkState.Status.NO_PATH ? BarColor.YELLOW : BarColor.RED);
                    if (cs.captured && cs.status != ChunkState.Status.CAPTURING) color = BarColor.RED;
                }
            } else if (s.bossbarTimer) {
                War w = warOfPlayer(p);
                if (w != null) {
                    long homeLeft = homeCountdown(w, now);
                    if (w.isActive() && homeLeft >= 0) {
                        title = Msg.get("bossbar.home-countdown", "attacker", w.attackerName, "defender", w.defenderName,
                                "time", Msg.duration(homeLeft));
                        progress = Math.min(1.0, (double) homeLeft / Math.max(1, s.homeGraceMillis));
                        color = BarColor.RED;
                    } else if (w.isActive()) {
                        long total = Math.max(1, w.endsAt - w.activeAt);
                        title = Msg.get("bossbar.timer", "attacker", w.attackerName, "defender", w.defenderName,
                                "time", Msg.duration(w.endsAt - now), "held", w.heldCount(), "total", w.chunks.size());
                        progress = (double) (w.endsAt - now) / total;
                        color = BarColor.PURPLE;
                    } else {
                        long total = Math.max(1, w.activeAt - w.declaredAt);
                        title = Msg.get("bossbar.prep", "attacker", w.attackerName, "defender", w.defenderName,
                                "time", Msg.duration(w.activeAt - now));
                        progress = 1.0 - (double) (w.activeAt - now) / total;
                        color = BarColor.YELLOW;
                    }
                }
            }

            BossBar bar = bars.get(p.getUniqueId());
            if (title == null) {
                if (bar != null) {
                    bar.removeAll();
                    bars.remove(p.getUniqueId());
                }
                continue;
            }
            if (bar == null) {
                bar = Bukkit.createBossBar("", color, BarStyle.SEGMENTED_10);
                bar.addPlayer(p);
                bars.put(p.getUniqueId(), bar);
            }
            bar.setTitle(title);
            bar.setColor(color);
            bar.setProgress(Math.max(0, Math.min(1, progress)));
        }
        bars.entrySet().removeIf(e -> {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null || !p.isOnline()) {
                e.getValue().removeAll();
                return true;
            }
            return false;
        });
    }

    /** Сколько мс осталось до поражения из-за захваченного центра; -1 если центры не захвачены. */
    private long homeCountdown(War w, long now) {
        long best = -1;
        for (WorldCoord h : new WorldCoord[]{w.homeAtt, w.homeDef}) {
            ChunkState c = h == null ? null : w.chunks.get(h);
            if (c == null || !c.captured) continue;
            long left = Math.max(0, c.capturedAt + S().homeGraceMillis - now);
            if (best < 0 || left < best) best = left;
        }
        return best;
    }

    public void removeBar(UUID id) {
        BossBar b = bars.remove(id);
        if (b != null) b.removeAll();
    }

    // ------------------------------------------------------------------ end of war

    public void endWar(War w, EndReason reason) {
        if (wars.remove(w.id) == null) return;
        warByTown.remove(w.attacker, w);
        warByTown.remove(w.defender, w);
        for (WorldCoord k : w.chunks.keySet()) chunkIndex.remove(k, w);

        Settings s = S();
        Town att = town(w.attacker);
        Town def = town(w.defender);
        boolean silent = reason == EndReason.ADMIN_CANCEL || reason == EndReason.TOWN_GONE;

        // Кто проиграл (центр которого захвачен)
        Side loser = Side.NONE;
        switch (reason) {
            case EXPIRED:
                loser = expiryLoser(w);
                break;
            case ALL_CAPTURED:
            case HOME_CAPTURED:
                loser = w.loser;
                break;
            case SURRENDER:
                loser = s.surrenderCountsAsHome || w.homeCaptured(false) ? Side.DEFENDER : Side.NONE;
                break;
            default:
                break;
        }
        w.loser = loser;

        if (!silent) {
            immunity.put(w.defender, now() + s.defenderImmunityMillis);
        }

        String key;
        switch (reason) {
            case ALL_CAPTURED: key = "war.ended-all"; break;
            case HOME_CAPTURED: key = "war.ended-home"; break;
            case SURRENDER: key = "war.ended-surrender"; break;
            case ABANDON: key = "war.ended-abandon"; break;
            case ADMIN_CANCEL: key = "war.ended-cancel"; break;
            case TOWN_GONE: key = "war.ended-gone"; break;
            default: key = "war.ended-time";
        }
        String loserName = loser == Side.ATTACKER ? w.attackerName : w.defenderName;
        String winnerName = loser == Side.ATTACKER ? w.defenderName : w.attackerName;
        Object[] kv = {"attacker", w.attackerName, "defender", w.defenderName, "loser", loserName,
                "winner", winnerName, "grace", Msg.duration(s.homeGraceMillis)};
        if (s.bcWarEnd && !silent) Msg.broadcast(key, kv);
        else broadcastWar(w, key, kv);

        if (!silent) {
            try {
                plugin.discord().warEnded(w, reason);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Не удалось подготовить итог войны для Discord", t);
            }
        }

        if (att != null && def != null) {
            try {
                switch (reason) {
                    case EXPIRED:
                    case ALL_CAPTURED:
                    case HOME_CAPTURED:
                    case SURRENDER:
                        resolve(w, att, def, loser);
                        break;
                    case ABANDON:
                        if (s.abandonKeepChunks) resolve(w, att, def, Side.NONE);
                        break;
                    default:
                        break;
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "Ошибка при подведении итогов войны", t);
            }
        }
        dirty = true;
        save();
    }

    /** По истечению времени проигрывает тот, чей центр захвачен (если оба - тот, чей захвачен раньше). */
    private Side expiryLoser(War w) {
        return earliestCapturedHomeLoser(w);
    }

    private Side earliestCapturedHomeLoser(War w) {
        ChunkState a = w.homeAtt == null ? null : w.chunks.get(w.homeAtt);
        ChunkState d = w.homeDef == null ? null : w.chunks.get(w.homeDef);
        boolean ac = a != null && a.captured;
        boolean dc = d != null && d.captured;
        if (ac && dc) return a.capturedAt <= d.capturedAt ? Side.ATTACKER : Side.DEFENDER;
        if (ac) return Side.ATTACKER;
        if (dc) return Side.DEFENDER;
        return Side.NONE;
    }

    private List<WorldCoord> capturedChunks(War w, boolean ownerAttacker) {
        List<WorldCoord> out = new ArrayList<>();
        for (Map.Entry<WorldCoord, ChunkState> e : w.chunks.entrySet()) {
            if (e.getValue().ownerAttacker == ownerAttacker && e.getValue().captured) out.add(e.getKey());
        }
        return out;
    }

    private void resolve(War w, Town att, Town def, Side loser) {
        Settings s = S();
        List<WorldCoord> capDef = capturedChunks(w, false); // чанки защитника, захваченные нападающими
        List<WorldCoord> capAtt = capturedChunks(w, true);  // чанки нападающего, захваченные защитниками

        if (loser == Side.NONE) {
            // Центр не потерян: все захваченные чанки уходят захватившему городу
            Object[] kv = {"attacker", w.attackerName, "defender", w.defenderName, "count", capDef.size() + capAtt.size()};
            if (capDef.isEmpty() && capAtt.isEmpty()) {
                broadcastWar(w, "war.nothing", kv);
                return;
            }
            if (!s.noHomeTransfer) {
                broadcastWar(w, "war.chunks-none", kv);
                return;
            }
            int toAtt = transfer(capDef, att, def);
            int toDef = transfer(capAtt, def, att);
            fixHome(def, w.homeDef);
            fixHome(att, w.homeAtt);
            if (toAtt > 0) {
                Msg.broadcastTo(participants(w), "war.chunks-gained", "attacker", w.attackerName,
                        "defender", w.defenderName, "count", toAtt);
            }
            if (toDef > 0) {
                Msg.broadcastTo(participants(w), "war.chunks-gained", "attacker", w.defenderName,
                        "defender", w.attackerName, "count", toDef);
            }
            return;
        }

        // Центр потерян: победитель выбирает судьбу проигравшего города
        Town winner = loser == Side.DEFENDER ? att : def;
        Town lost = loser == Side.DEFENDER ? def : att;
        List<WorldCoord> captured = loser == Side.DEFENDER ? capDef : capAtt;
        WorldCoord lostHome = loser == Side.DEFENDER ? w.homeDef : w.homeAtt;
        if (lostHome != null && !captured.contains(lostHome)) captured.add(lostHome);
        createDecision(w, winner, lost, captured, lostHome);
    }

    // ------------------------------------------------------------------ decisions

    /** Вес звания для выбора: король > мэр > ранги из конфига. 0 = не имеет права решать. */
    private int decideScore(Player p, Town winner) {
        Settings s = S();
        Resident r = TownyAPI.getInstance().getResident(p);
        if (r == null) return 0;
        Town rt = r.getTownOrNull();
        if (rt == null) return 0;
        boolean inWinner = rt.getUUID().equals(winner.getUUID());
        Nation wn = winner.getNationOrNull();
        Nation rn = rt.getNationOrNull();
        boolean sameNation = wn != null && rn != null && wn.getUUID().equals(rn.getUUID());
        if (r.isKing() && s.nationLeaderDecides && sameNation) return 100;
        if (inWinner && r.isMayor()) return 90;
        // Нация-победительница участвует в войне целиком, поэтому её ранги могут решать
        // из любого города той же нации; городские ранги — только из города-победителя.
        if (sameNation) for (String rank : s.decisionNationRanks) if (r.hasNationRank(rank)) return 50;
        if (!inWinner) return 0;
        for (String rank : s.decisionTownRanks) if (r.hasTownRank(rank)) return 40;
        return 0;
    }

    /** Старший по званию игрок победившей стороны, который сейчас в сети; null если никого нет. */
    public Player topDecider(PendingDecision d) {
        Town winner = town(d.attacker);
        if (winner == null) return null;
        Player best = null;
        int bestScore = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            int sc = decideScore(p, winner);
            if (sc > bestScore) {
                bestScore = sc;
                best = p;
            }
        }
        return best;
    }

    private void createDecision(War w, Town att, Town def, List<WorldCoord> captured, WorldCoord lostHome) {
        Settings s = S();
        long now = now();
        PendingDecision d = new PendingDecision(UUID.randomUUID(), att.getUUID(), def.getUUID(), now, now + s.decisionTimeoutMillis);
        d.attackerName = att.getName();
        d.defenderName = def.getName();
        d.captured.addAll(captured);
        d.home = lostHome;
        decisions.put(d.id, d);
        Player top = topDecider(d);
        d.decider = top == null ? null : top.getUniqueId();

        Object[] kv = {"attacker", d.attackerName, "defender", d.defenderName,
                "decider", top == null ? "?" : top.getName()};
        if (s.bcDecision) Msg.broadcast("decision.broadcast", kv);
        else {
            messageTown(att, "decision.broadcast", kv);
            messageTown(def, "decision.broadcast", kv);
        }
        messageTown(def, "decision.waiting", kv);
        if (top != null) sendDecisionPrompt(top, d);
        d.lastReminder = now;
        dirty = true;
    }

    public void sendDecisionPrompt(Player p, PendingDecision d) {
        Settings s = S();
        Object[] kv = {"defender", d.defenderName, "attacker", d.attackerName,
                "time", Msg.duration(d.expiresAt - now()),
                "percent", trim(s.puppetPercent),
                "annex-extra", Msg.get(s.annexTakeAll ? "decision.annex-all" : "decision.annex-captured")};
        Msg.send(p, "decision.prompt", kv);

        if (hasSpigotButtons(p)) {
            try {
                SpigotButtons.sendDecisionButtons(p,
                        Msg.get("decision.btn-puppet"),
                        Msg.get("decision.btn-hover-puppet", "percent", trim(s.puppetPercent)),
                        "/war decide puppet " + d.defenderName,
                        Msg.get("decision.btn-annex"),
                        Msg.get("decision.btn-hover-annex"),
                        "/war decide annex " + d.defenderName);
                return;
            } catch (Throwable ignored) {
                // Fall back to plain text if a server core does not provide Spigot chat components.
            }
        }
        Msg.sendRaw(p, "decision.fallback", "defender", d.defenderName);
    }

    private static boolean hasSpigotButtons(Player p) {
        try {
            p.getClass().getMethod("spigot");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public PendingDecision findDecision(UUID decider, String defenderName) throws ConquestException {
        PendingDecision found = null;
        for (PendingDecision d : decisions.values()) {
            Player top = topDecider(d);
            if (top == null || !top.getUniqueId().equals(decider)) continue;
            if (defenderName != null && !d.defenderName.equalsIgnoreCase(defenderName)) continue;
            found = d;
            break;
        }
        if (found == null) throw ConquestException.of("err.no-decision");
        return found;
    }

    public void resolveDecision(PendingDecision d, Settings.DecisionAction action) {
        if (decisions.remove(d.id) == null) return;
        Town att = town(d.attacker);
        Town def = town(d.defender);
        dirty = true;
        if (att == null || def == null) {
            save();
            return;
        }
        try {
            switch (action) {
                case ANNEX: annex(d, att, def); break;
                case PUPPET: puppet(d, att, def); break;
                default: captureOnly(d, att, def); break;
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Ошибка применения решения", t);
        }
        save();
    }

    private void annex(PendingDecision d, Town att, Town def) {
        Settings s = S();
        List<WorldCoord> coords;
        if (s.annexTakeAll) {
            coords = new ArrayList<>();
            for (TownBlock tb : new ArrayList<>(def.getTownBlocks())) coords.add(tb.getWorldCoord());
        } else {
            coords = d.captured;
        }
        if (TownyEconomyHandler.isActive() && s.annexBankPercent > 0) {
            double bal = def.getAccount().getHoldingBalance();
            double amt = bal * s.annexBankPercent / 100.0;
            if (amt > 0 && def.getAccount().withdraw(amt, "Аннексия города " + att.getName())) {
                if (!att.getAccount().deposit(amt, "Аннексия города " + def.getName())) {
                    def.getAccount().deposit(amt, "Возврат: аннексия не завершена"); // не теряем деньги
                }
            }
        }
        int n = transfer(coords, att, def);
        boolean deleted = s.annexTakeAll
                ? deleteTown(def)
                : fixHome(def, d.home != null ? d.home : centerOf(def));
        notifyFate("annex", d, "count", n, "deleted", deleted);
        announceResult("decision.annex-done", d, "count", n);
        if (deleted) announceResult("decision.annex-deleted", d);
    }

    private void puppet(PendingDecision d, Town att, Town def) {
        Settings s = S();
        WorldCoord center = d.home != null ? d.home : centerOf(def);
        if (s.puppetTransferChunks) {
            List<WorldCoord> list = new ArrayList<>(d.captured);
            list.remove(center);
            int n = transfer(list, att, def);
            if (n > 0) announceResult("decision.puppet-chunks", d, "count", n);
        }
        long now = now();
        long exp = s.puppetDurationMillis > 0 ? now + s.puppetDurationMillis : 0;
        breakPuppetCycleForWar(def, att);
        puppets.put(def.getUUID(), new Puppet(def.getUUID(), att.getUUID(), now, exp));
        syncNation(def, att);
        notifyFate("puppet", d, "percent", trim(s.puppetPercent));
        announceResult("decision.puppet", d, "percent", trim(s.puppetPercent));
    }

    /**
     * Марионетка получает нацию хозяина. Если у хозяина нации нет - марионетка выходит из своей нации
     * и остаётся без нации (нация хозяина "копируется" как есть).
     */
    private void syncNation(Town vassal, Town overlord) {
        if (!S().puppetJoinNation) return;
        try {
            Nation target = overlord.getNationOrNull();
            Nation current = vassal.getNationOrNull();
            if (target == null && current == null) return;
            if (target != null && current != null && target.getUUID().equals(current.getUUID())) return;
            String oldName = current == null ? "-" : current.getName();
            if (current != null) vassal.removeNation();
            if (target != null) {
                vassal.setNation(target);
                target.save();
            }
            vassal.save();
            if (target == null) {
                messageTown(vassal, "puppet.nation-left", "vassal", vassal.getName(), "nation", oldName);
            } else {
                messageTown(vassal, "puppet.nation-joined", "vassal", vassal.getName(), "nation", target.getName());
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Не удалось сменить нацию марионетки " + vassal.getName(), t);
        }
    }

    private void captureOnly(PendingDecision d, Town att, Town def) {
        List<WorldCoord> list = new ArrayList<>(d.captured);
        list.remove(d.home != null ? d.home : centerOf(def));
        int n = transfer(list, att, def);
        notifyFate("none", d, "count", n);
        announceResult("decision.none", d, "count", n);
    }

    private void notifyFate(String kind, PendingDecision d, Object... extra) {
        try {
            plugin.discord().fate(kind, d.attackerName, d.defenderName, extra);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Не удалось подготовить итог решения для Discord", t);
        }
    }

    private void announceResult(String key, PendingDecision d, Object... extra) {
        Object[] kv = new Object[extra.length + 4];
        kv[0] = "attacker";
        kv[1] = d.attackerName;
        kv[2] = "defender";
        kv[3] = d.defenderName;
        System.arraycopy(extra, 0, kv, 4, extra.length);
        if (S().bcDecision) Msg.broadcast(key, kv);
        else {
            messageTown(town(d.attacker), key, kv);
            messageTown(town(d.defender), key, kv);
        }
    }

    // ------------------------------------------------------------------ Towny operations

    /** Передаёт чанки городу-победителю. Возвращает число реально переданных. */
    private int transfer(Collection<WorldCoord> coords, Town to, Town from) {
        if (coords == null || to == null || from == null || to.getUUID().equals(from.getUUID())) return 0;
        int n = 0;
        for (WorldCoord wc : new ArrayList<>(coords)) {
            TownBlock tb = wc.getTownBlockOrNull();
            if (tb == null) continue;
            Town owner = tb.getTownOrNull();
            if (owner == null || !owner.getUUID().equals(from.getUUID())) continue;
            try {
                // Как при перезахвате Towny: снимаем владельца участка без сторонних отмен,
                // затем переносим участок и сбрасываем настройки/тип под нового хозяина.
                if (tb.hasResident()) tb.setResident(null, false);
                tb.setPlotPrice(-1);
                tb.setTown(to);
                if (tb.getTownOrNull() == null || !to.getUUID().equals(tb.getTownOrNull().getUUID())
                        || !to.hasTownBlock(tb)) {
                    plugin.getLogger().warning("Не удалось закрепить чанк " + wc + " за городом " + to.getName());
                    continue;
                }
                tb.setTrustedResidents(null);
                tb.setPermissionOverrides(null);
                tb.setType(TownBlockType.RESIDENTIAL);
                tb.save();
                n++;
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Не удалось передать чанк " + wc, t);
            }
        }
        to.save();
        from.save();
        return n;
    }

    /**
     * Если у города пропал центр, назначает новый ближайший чанк (предпочитая мир старого центра);
     * если чанков нет - удаляет город. Возвращает true, если город был удалён.
     */
    private boolean fixHome(Town t, WorldCoord oldHome) {
        if (t == null) return false;
        if (t.getNumTownBlocks() == 0) {
            return deleteTown(t);
        }
        TownBlock current = t.getHomeBlockOrNull();
        if (current != null && t.hasTownBlock(current)
                && current.getTownOrNull() != null && t.getUUID().equals(current.getTownOrNull().getUUID())) {
            // Дом есть; чиним только устаревший спавн, если он остался в уже чужом чанке.
            Location sp = t.getSpawnOrNull();
            boolean spawnOk = false;
            if (sp != null && sp.getWorld() != null) {
                TownBlock spawnBlock = WorldCoord.parseWorldCoord(sp).getTownBlockOrNull();
                spawnOk = spawnBlock != null && spawnBlock.getTownOrNull() != null
                        && t.getUUID().equals(spawnBlock.getTownOrNull().getUUID());
            }
            if (!spawnOk) {
                try {
                    placeSpawn(t, current);
                    t.save();
                } catch (Throwable ex) {
                    plugin.getLogger().log(Level.WARNING, "Не удалось восстановить спавн города " + t.getName(), ex);
                }
            }
            return false;
        }
        TownBlock best = null;
        double bestD = Double.MAX_VALUE;
        for (TownBlock tb : t.getTownBlocks()) {
            if (oldHome != null && !tb.getWorldCoord().getWorldName().equals(oldHome.getWorldName())) continue;
            double dx = oldHome == null ? 0 : tb.getX() - oldHome.getX();
            double dz = oldHome == null ? 0 : tb.getZ() - oldHome.getZ();
            double d = dx * dx + dz * dz;
            if (best == null || d < bestD) {
                bestD = d;
                best = tb;
            }
        }
        if (best == null && oldHome != null) {
            for (TownBlock tb : t.getTownBlocks()) {
                best = tb;
                break;
            }
        }
        if (best == null) return false;
        try {
            t.setHomeBlock(best);
            placeSpawn(t, best);
            t.save();
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "Не удалось переназначить центр города " + t.getName(), ex);
        }
        return false;
    }

    private void placeSpawn(Town t, TownBlock block) {
        World world = block.getWorldCoord().getBukkitWorld();
        if (world == null) return;
        int x = block.getX() * CHUNK + CHUNK / 2;
        int z = block.getZ() * CHUNK + CHUNK / 2;
        int y = world.getHighestBlockYAt(x, z) + 1;
        t.setSpawn(new Location(world, x + 0.5, y, z + 0.5));
    }

    private boolean deleteTown(Town t) {
        if (t == null) return false;
        boolean deleted = false;
        try {
            deleted = TownyUniverse.getInstance().getDataSource().removeTown(t, DeleteTownEvent.Cause.UNKNOWN);
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "Не удалось удалить город " + t.getName(), ex);
        }
        if (!deleted) {
            plugin.getLogger().warning("Город " + t.getName() + " не был удалён (операция отменена или не выполнена).");
            return false;
        }
        UUID id = t.getUUID();
        puppets.remove(id);
        puppets.values().removeIf(p -> p.overlord.equals(id));
        decisions.values().removeIf(d -> d.attacker.equals(id) || d.defender.equals(id));
        immunity.remove(id);
        cooldown.remove(id);
        dirty = true;
        return true;
    }

    // ------------------------------------------------------------------ commands: surrender / abandon / puppets

    public void surrender(Player p) throws ConquestException {
        Resident r = TownyAPI.getInstance().getResident(p);
        Town t = r == null ? null : r.getTownOrNull();
        if (t == null) throw ConquestException.of("err.no-town");
        War w = warByTown.get(t.getUUID());
        if (w == null) throw ConquestException.of("err.not-in-war");
        if (!w.defender.equals(t.getUUID())) throw ConquestException.of("err.not-defender");
        if (!canLead(r, t)) throw ConquestException.of("err.not-leader");
        endWar(w, EndReason.SURRENDER);
    }

    public void abandon(Player p) throws ConquestException {
        Resident r = TownyAPI.getInstance().getResident(p);
        Town t = r == null ? null : r.getTownOrNull();
        if (t == null) throw ConquestException.of("err.no-town");
        War w = warByTown.get(t.getUUID());
        if (w == null) throw ConquestException.of("err.not-in-war");
        if (!w.attacker.equals(t.getUUID())) throw ConquestException.of("err.not-attacker");
        if (!canLead(r, t)) throw ConquestException.of("err.not-leader");
        endWar(w, EndReason.ABANDON);
    }

    public void releasePuppet(Town vassal, Town byOverlord) throws ConquestException {
        Puppet p = puppets.get(vassal.getUUID());
        if (p == null) throw ConquestException.of("err.not-puppet", "town", vassal.getName());
        if (byOverlord != null && !p.overlord.equals(byOverlord.getUUID())) throw ConquestException.of("err.not-your-puppet");
        puppets.remove(vassal.getUUID());
        Town o = town(p.overlord);
        Object[] kv = {"vassal", vassal.getName(), "overlord", o == null ? "?" : o.getName()};
        messageTown(vassal, "puppet.released", kv);
        messageTown(o, "puppet.released", kv);
        dirty = true;
        save();
    }

    public void setPuppet(Town vassal, Town overlord) throws ConquestException {
        if (vassal.getUUID().equals(overlord.getUUID())) throw ConquestException.of("err.puppet-self");
        if (createsPuppetCycle(vassal.getUUID(), overlord.getUUID())) {
            throw ConquestException.of("err.puppet-cycle");
        }
        long now = now();
        long exp = S().puppetDurationMillis > 0 ? now + S().puppetDurationMillis : 0;
        puppets.put(vassal.getUUID(), new Puppet(vassal.getUUID(), overlord.getUUID(), now, exp));
        syncNation(vassal, overlord);
        dirty = true;
        save();
    }

    /** Создаст ли зависимость vassal -> overlord цикл в существующих связях марионеток. */
    private boolean createsPuppetCycle(UUID vassal, UUID overlord) {
        Set<UUID> seen = new HashSet<>();
        UUID cur = overlord;
        while (cur != null) {
            if (cur.equals(vassal)) return true;
            if (!seen.add(cur)) return true;
            Puppet p = puppets.get(cur);
            cur = p == null ? null : p.overlord;
        }
        return false;
    }

    /** Победитель не может стать марионеткой собственного вассала: разрываем старую связь. */
    private void breakPuppetCycleForWar(Town vassal, Town overlord) {
        if (!createsPuppetCycle(vassal.getUUID(), overlord.getUUID())) return;
        Puppet removed = puppets.remove(overlord.getUUID());
        if (removed != null) {
            Town oldOverlord = town(removed.overlord);
            plugin.getLogger().info("Связь марионетки " + overlord.getName() + " -> "
                    + (oldOverlord == null ? removed.overlord : oldOverlord.getName())
                    + " разорвана, чтобы избежать цикла при новой зависимости.");
        }
    }

    public void setCooldown(UUID town, Long until) {
        if (until == null) cooldown.remove(town);
        else cooldown.put(town, until);
        dirty = true;
        save();
    }

    public void setImmunity(UUID town, Long until) {
        if (until == null) immunity.remove(town);
        else immunity.put(town, until);
        dirty = true;
        save();
    }

    // ------------------------------------------------------------------ upkeep: payments, expiry, decisions

    private void upkeep(long now) {
        Settings s = S();

        // Решения: напоминания и таймаут
        for (PendingDecision d : new ArrayList<>(decisions.values())) {
            if (town(d.attacker) == null || town(d.defender) == null) {
                decisions.remove(d.id);
                dirty = true;
                continue;
            }
            if (now >= d.expiresAt) {
                Settings.DecisionAction a = s.defaultAction;
                Object[] kv = {"attacker", d.attackerName, "defender", d.defenderName, "action", a.name()};
                messageTown(town(d.attacker), "decision.timeout", kv);
                resolveDecision(d, a);
                continue;
            }
            if (now - d.lastReminder >= s.decisionReminderMillis) {
                d.lastReminder = now;
                Player online = topDecider(d);
                if (online != null) {
                    Msg.send(online, "decision.reminder", "defender", d.defenderName,
                            "time", Msg.duration(d.expiresAt - now));
                }
            }
        }

        // Марионетки: сроки и пропавшие города
        for (Puppet p : new ArrayList<>(puppets.values())) {
            Town v = town(p.vassal);
            Town o = town(p.overlord);
            if (v == null || o == null) {
                puppets.remove(p.vassal);
                dirty = true;
            } else if (p.expiresAt > 0 && now >= p.expiresAt) {
                puppets.remove(p.vassal);
                Object[] kv = {"vassal", v.getName(), "overlord", o.getName()};
                messageTown(v, "puppet.expired", kv);
                messageTown(o, "puppet.expired", kv);
                dirty = true;
            }
        }

        boolean cleaned = immunity.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= now);
        cleaned |= cooldown.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= now);
        if (cleaned) dirty = true;

        if (s.paymentMode == Settings.PaymentMode.INTERVAL && now - lastPay >= s.paymentIntervalMillis) {
            lastPay = now;
            payPuppets();
        }
    }

    public void onNewDay() {
        if (S().paymentMode == Settings.PaymentMode.NEW_DAY) {
            payPuppets();
            lastPay = now();
        }
    }

    private void payPuppets() {
        Settings s = S();
        if (!TownyEconomyHandler.isActive()) return;
        for (Puppet p : new ArrayList<>(puppets.values())) {
            Town v = town(p.vassal);
            Town o = town(p.overlord);
            if (v == null || o == null) continue;
            try {
                double bal = v.getAccount().getHoldingBalance();
                double amt = bal * s.puppetPercent / 100.0;
                if (amt < s.puppetMin) amt = s.puppetMin;
                if (s.puppetMax > 0 && amt > s.puppetMax) amt = s.puppetMax;
                if (amt > bal) amt = bal;
                if (amt <= 0) continue;
                String reason = "Дань города " + v.getName() + " -> " + o.getName();
                if (v.getAccount().withdraw(amt, reason)) {
                    if (!o.getAccount().deposit(amt, reason)) {
                        v.getAccount().deposit(amt, "Возврат: " + reason);
                        continue;
                    }
                    String fmt = TownyEconomyHandler.getFormattedBalance(amt);
                    messageTown(v, "puppet.payment", "vassal", v.getName(), "overlord", o.getName(), "amount", fmt);
                    messageTown(o, "puppet.payment-received", "vassal", v.getName(), "overlord", o.getName(), "amount", fmt);
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Ошибка выплаты марионетки " + v.getName(), t);
            }
        }
        dirty = true;
    }

    // ------------------------------------------------------------------ messaging helpers

    public List<Player> participants(War w) {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (sideOf(w, p) != Side.NONE) out.add(p);
        return out;
    }

    public void broadcastWar(War w, String key, Object... kv) {
        Msg.broadcastTo(participants(w), key, kv);
    }

    public void messageTown(Town t, String key, Object... kv) {
        if (t == null) return;
        Msg.broadcastTo(TownyAPI.getInstance().getOnlinePlayersInTown(t), key, kv);
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    // ------------------------------------------------------------------ persistence

    private File dataFile() { return new File(plugin.getDataFolder(), "data.yml"); }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("last-pay", lastPay);

        for (War w : wars.values()) {
            String b = "wars." + w.id + ".";
            y.set(b + "attacker", w.attacker.toString());
            y.set(b + "defender", w.defender.toString());
            y.set(b + "attacker-name", w.attackerName);
            y.set(b + "defender-name", w.defenderName);
            if (w.declarer != null) y.set(b + "declarer", w.declarer.toString());
            y.set(b + "declared", w.declaredAt);
            y.set(b + "active-at", w.activeAt);
            y.set(b + "ends-at", w.endsAt);
            y.set(b + "phase", w.phase.name());
            if (w.homeAtt != null) y.set(b + "home-att", encode(w.homeAtt));
            if (w.homeDef != null) y.set(b + "home-def", encode(w.homeDef));
            List<String> cl = new ArrayList<>();
            for (Map.Entry<WorldCoord, ChunkState> e : w.chunks.entrySet()) {
                ChunkState c = e.getValue();
                cl.add(encode(e.getKey()) + ";" + (c.home ? 1 : 0) + ";" + (c.captured ? 1 : 0) + ";" + c.progress
                        + ";" + (c.ownerAttacker ? 1 : 0) + ";" + c.capturedAt);
            }
            y.set(b + "chunks", cl);
        }
        for (Map.Entry<UUID, Long> e : immunity.entrySet()) {
            if (e.getValue() > now()) y.set("immunity." + e.getKey(), e.getValue());
        }
        for (Map.Entry<UUID, Long> e : cooldown.entrySet()) {
            if (e.getValue() > now()) y.set("cooldown." + e.getKey(), e.getValue());
        }
        for (Puppet p : puppets.values()) {
            String b = "puppets." + p.vassal + ".";
            y.set(b + "overlord", p.overlord.toString());
            y.set(b + "since", p.since);
            y.set(b + "expires", p.expiresAt);
        }
        for (PendingDecision d : decisions.values()) {
            String b = "decisions." + d.id + ".";
            y.set(b + "attacker", d.attacker.toString());
            y.set(b + "defender", d.defender.toString());
            y.set(b + "attacker-name", d.attackerName);
            y.set(b + "defender-name", d.defenderName);
            if (d.decider != null) y.set(b + "decider", d.decider.toString());
            y.set(b + "created", d.createdAt);
            y.set(b + "expires", d.expiresAt);
            if (d.home != null) y.set(b + "home", encode(d.home));
            List<String> cl = new ArrayList<>();
            for (WorldCoord wc : d.captured) cl.add(encode(wc));
            y.set(b + "captured", cl);
        }
        try {
            plugin.getDataFolder().mkdirs();
            File tmp = new File(plugin.getDataFolder(), "data.yml.tmp");
            y.save(tmp);
            try {
                java.nio.file.Files.move(tmp.toPath(), dataFile().toPath(),
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                java.nio.file.Files.move(tmp.toPath(), dataFile().toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            lastSave = now();
            dirty = false;
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Не удалось сохранить data.yml", ex);
        }
    }

    private void load() {
        File f = dataFile();
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        lastPay = y.getLong("last-pay", 0);

        ConfigurationSection ws = y.getConfigurationSection("wars");
        if (ws != null) {
            for (String id : ws.getKeys(false)) {
                try {
                    ConfigurationSection c = ws.getConfigurationSection(id);
                    if (c == null) continue;
                    War w = new War(UUID.fromString(id), UUID.fromString(c.getString("attacker")),
                            UUID.fromString(c.getString("defender")));
                    if (town(w.attacker) == null || town(w.defender) == null) {
                        plugin.getLogger().warning("Война " + id + " пропущена: один из городов не найден.");
                        continue;
                    }
                    if (w.attacker.equals(w.defender)
                            || warByTown.containsKey(w.attacker) || warByTown.containsKey(w.defender)) {
                        plugin.getLogger().warning("Война " + id + " пропущена: город уже участвует в другой войне.");
                        continue;
                    }
                    w.attackerName = c.getString("attacker-name", "?");
                    w.defenderName = c.getString("defender-name", "?");
                    String dec = c.getString("declarer");
                    if (dec != null) w.declarer = UUID.fromString(dec);
                    w.declaredAt = c.getLong("declared");
                    w.activeAt = c.getLong("active-at");
                    w.endsAt = c.getLong("ends-at");
                    w.phase = War.Phase.valueOf(c.getString("phase", "ACTIVE"));
                    if (c.getString("home-att") != null) w.homeAtt = decode(c.getString("home-att"));
                    if (c.getString("home-def") != null) w.homeDef = decode(c.getString("home-def"));
                    else if (c.getString("home") != null) w.homeDef = decode(c.getString("home"));
                    for (String line : c.getStringList("chunks")) {
                        String[] p = line.split(";");
                        if (p.length < 6) continue;
                        if (S().isWorldDisabled(p[0])) continue;
                        WorldCoord wc = new WorldCoord(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                        ChunkState cs = new ChunkState();
                        cs.home = "1".equals(p[3]);
                        cs.captured = "1".equals(p[4]);
                        cs.progress = Double.parseDouble(p[5]);
                        cs.ownerAttacker = p.length > 6 && "1".equals(p[6]);
                        cs.capturedAt = p.length > 7 ? Long.parseLong(p[7]) : (cs.captured ? now() : 0);
                        w.chunks.put(wc, cs);
                    }
                    if (w.homeAtt != null && !w.chunks.containsKey(w.homeAtt)) w.homeAtt = null;
                    if (w.homeDef != null && !w.chunks.containsKey(w.homeDef)) w.homeDef = null;
                    register(w);
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Не удалось загрузить войну " + id, ex);
                }
            }
        }
        loadTimes(y, "immunity", immunity);
        loadTimes(y, "cooldown", cooldown);

        ConfigurationSection ps = y.getConfigurationSection("puppets");
        if (ps != null) {
            for (String id : ps.getKeys(false)) {
                try {
                    ConfigurationSection c = ps.getConfigurationSection(id);
                    if (c == null) continue;
                    UUID v = UUID.fromString(id);
                    UUID overlord = UUID.fromString(c.getString("overlord"));
                    if (v.equals(overlord)) continue;
                    puppets.put(v, new Puppet(v, overlord, c.getLong("since"), c.getLong("expires")));
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Не удалось загрузить марионетку " + id, ex);
                }
            }
        }
        breakLoadedPuppetCycles();
        ConfigurationSection ds = y.getConfigurationSection("decisions");
        if (ds != null) {
            for (String id : ds.getKeys(false)) {
                try {
                    ConfigurationSection c = ds.getConfigurationSection(id);
                    if (c == null) continue;
                    PendingDecision d = new PendingDecision(UUID.fromString(id), UUID.fromString(c.getString("attacker")),
                            UUID.fromString(c.getString("defender")), c.getLong("created"), c.getLong("expires"));
                    d.attackerName = c.getString("attacker-name", "?");
                    d.defenderName = c.getString("defender-name", "?");
                    String dec = c.getString("decider");
                    if (dec != null) d.decider = UUID.fromString(dec);
                    if (c.getString("home") != null) d.home = decode(c.getString("home"));
                    for (String s : c.getStringList("captured")) d.captured.add(decode(s));
                    decisions.put(d.id, d);
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Не удалось загрузить решение " + id, ex);
                }
            }
        }
        plugin.getLogger().info("Загружено: войн " + wars.size() + ", марионеток " + puppets.size()
                + ", отложенных решений " + decisions.size());
    }

    private static void loadTimes(YamlConfiguration y, String path, Map<UUID, Long> into) {
        ConfigurationSection cs = y.getConfigurationSection(path);
        if (cs == null) return;
        for (String k : cs.getKeys(false)) {
            try {
                into.put(UUID.fromString(k), cs.getLong(k));
            } catch (IllegalArgumentException ignored) { }
        }
    }

    private void breakLoadedPuppetCycles() {
        for (UUID start : new ArrayList<>(puppets.keySet())) {
            Set<UUID> path = new HashSet<>();
            UUID cur = start;
            while (cur != null) {
                if (!path.add(cur)) {
                    Puppet removed = puppets.remove(cur);
                    if (removed != null) {
                        plugin.getLogger().warning("Загружен цикл марионеток; связь " + cur
                                + " -> " + removed.overlord + " разорвана.");
                    }
                    break;
                }
                Puppet p = puppets.get(cur);
                cur = p == null ? null : p.overlord;
            }
        }
    }

    private static String encode(WorldCoord wc) {
        return wc.getWorldName() + ";" + wc.getX() + ";" + wc.getZ();
    }

    private static WorldCoord decode(String s) {
        String[] p = s.split(";");
        return new WorldCoord(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]));
    }
}
