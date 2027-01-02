package ru.townyconquest;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Типизированный снимок config.yml. Пересоздаётся при /waradmin reload. */
public final class Settings {

    public enum AdvantageMode { NO_ENEMIES, MORE_THAN_ENEMIES }
    public enum DecisionAction { PUPPET, ANNEX, NONE }
    public enum PaymentMode { NEW_DAY, INTERVAL }

    /**
     * Список шаблонов блоков. Форматы:
     *  create:*, *_door, minecraft:tnt, TNT - по имени/моду (с *);
     *  #minecraft:doors - тег Minecraft/мода;
     *  @containers, @doors, @redstone - готовые группы.
     */
    public static final class BlockPatterns {
        private static final java.util.Map<String, List<String>> GROUPS = new java.util.HashMap<>();
        static {
            GROUPS.put("containers", List.of("*chest*", "barrel", "*shulker_box", "*furnace", "*smoker", "hopper",
                    "dropper", "dispenser", "brewing_stand", "lectern", "chiseled_bookshelf", "decorated_pot"));
            GROUPS.put("doors", List.of("*_door", "*_trapdoor", "*_fence_gate"));
            GROUPS.put("redstone", List.of("*_button", "lever", "*_pressure_plate", "repeater", "comparator",
                    "observer", "*piston*", "daylight_detector", "tripwire*", "redstone_*", "target"));
            GROUPS.put("beds", List.of("*_bed", "respawn_anchor"));
            GROUPS.put("explosives", List.of("tnt", "*tnt*", "end_crystal"));
        }

        private final List<Pattern> patterns = new ArrayList<>();
        private final List<org.bukkit.Tag<Material>> tags = new ArrayList<>();

        BlockPatterns(List<String> raw) {
            for (String s : raw) {
                if (s == null || s.isBlank()) continue;
                String p = s.trim().toLowerCase(Locale.ROOT);
                if (p.startsWith("@")) {
                    List<String> g = GROUPS.get(p.substring(1));
                    if (g != null) for (String x : g) addPattern(x);
                } else if (p.startsWith("#")) {
                    org.bukkit.NamespacedKey k = org.bukkit.NamespacedKey.fromString(p.substring(1));
                    if (k == null) continue;
                    org.bukkit.Tag<Material> t = org.bukkit.Bukkit.getTag(org.bukkit.Tag.REGISTRY_BLOCKS, k, Material.class);
                    if (t == null) t = org.bukkit.Bukkit.getTag(org.bukkit.Tag.REGISTRY_ITEMS, k, Material.class);
                    if (t != null) tags.add(t);
                } else {
                    addPattern(p);
                }
            }
        }

        private void addPattern(String p) {
            // Гибриды (Arclight и др.) называют модовые блоки MODID_NAME: create:* -> create_*
            if (p.contains(":") && !p.startsWith("minecraft:")) addRaw(p.replace(':', '_'));
            addRaw(p);
        }

        private void addRaw(String p) {
            StringBuilder rx = new StringBuilder();
            for (char c : p.toCharArray()) {
                if (c == '*') rx.append(".*");
                else rx.append(Pattern.quote(String.valueOf(c)));
            }
            patterns.add(Pattern.compile(rx.toString()));
        }

        public boolean isEmpty() { return patterns.isEmpty() && tags.isEmpty(); }

        public boolean matches(Material m) {
            if (m == null || isEmpty()) return false;
            for (org.bukkit.Tag<Material> t : tags) if (t.isTagged(m)) return true;
            String name = m.name().toLowerCase(Locale.ROOT);
            String key = null;
            try {
                key = m.getKey().toString().toLowerCase(Locale.ROOT);
            } catch (Throwable ignored) { }
            String path = key != null && key.indexOf(':') >= 0 ? key.substring(key.indexOf(':') + 1) : name;
            for (Pattern p : patterns) {
                if (p.matcher(name).matches()) return true;
                if (key != null && p.matcher(key).matches()) return true;
                if (p.matcher(path).matches()) return true;
            }
            return false;
        }
    }

    public final Set<String> disabledWorlds;
    public final int autosaveMinutes;

    // declare
    public final boolean allowMayor, allowKing;
    public final List<String> allowedTownRanks, allowedNationRanks;
    public final boolean requireConfirm;
    public final double declareCost;
    public final int minOnlineAttackers, minOnlineDefenders, minDefenderChunks;
    public final double maxDistance;
    public final boolean requireSameWorld, allowSameNation, respectNeutral;
    public final double newTownProtectionHours;

    // war
    public final long prepMillis, durationMillis;
    public final boolean nationMembersParticipate, endWhenAllCaptured,
            blockClaimChanges, blockTownDelete;

    // immunity
    public final long defenderImmunityMillis, attackerCooldownMillis;

    // protection
    public final boolean attCanPlace, attCanUse, attCanBreak, attBreakOwnPlaced;
    public final BlockPatterns attPlaceBlacklist, attUseBlacklist, attBreakWhitelist;
    public final boolean explosionsEnabled, explosionsDamageEntities, pvp, allowBurn;
    public final BlockPatterns explosionImmune;

    // capture
    public final double chunkSeconds, homeMultiplier;
    public final AdvantageMode advantageMode;
    public final int minPlayers;
    public final double extraPlayerBonus, maxSpeed, decaySeconds;
    public final boolean freezeWhenContested, recapture;
    public final Set<GameMode> countGameModes;
    public final int tickInterval;
    public final long homeGraceMillis;
    public final double homeRecaptureSeconds;
    public final boolean pathBorderOpen, pathDiagonal, homeRequiresCapturedNeighbor;

    // resolution
    public final boolean noHomeTransfer, abandonKeepChunks, surrenderCountsAsHome;
    public final boolean nationLeaderDecides;
    public final List<String> decisionTownRanks, decisionNationRanks;
    public final long decisionTimeoutMillis, decisionReminderMillis;
    public final DecisionAction defaultAction;
    public final boolean annexTakeAll;
    public final double annexBankPercent;
    public final double puppetPercent, puppetMin, puppetMax;
    public final PaymentMode paymentMode;
    public final long paymentIntervalMillis, puppetDurationMillis;
    public final boolean puppetTransferChunks, overlordCanAttack, puppetJoinNation;

    // discord
    public final boolean discordEnabled;
    public final String discordUrl, discordUsername, discordAvatar, discordMention;

    // dynmap
    public final boolean dynmapEnabled, dynmapHideByDefault, dynmapShowWarZone, dynmapShowProgress, dynmapShowCenters;
    public final int dynmapUpdateSeconds, dynmapPriority, dynmapAttackerColor, dynmapDefenderColor, dynmapProgressColor;
    public final double dynmapCapturedOpacity, dynmapZoneOpacity;
    public final String dynmapCenterIcon;

    // misc
    public final boolean bossbar, bossbarTimer;
    public final boolean bcDeclare, bcWarEnd, bcChunkGlobal, bcDecision;

    public Settings(FileConfiguration c) {
        disabledWorlds = new java.util.HashSet<>();
        for (String w : c.getStringList("disabled-worlds")) {
            if (w != null && !w.isBlank()) disabledWorlds.add(w.toLowerCase(Locale.ROOT));
        }
        autosaveMinutes = Math.max(1, c.getInt("autosave-minutes", 5));

        allowMayor = c.getBoolean("declare.allow-mayor", true);
        allowKing = c.getBoolean("declare.allow-king", true);
        allowedTownRanks = c.getStringList("declare.allowed-town-ranks");
        allowedNationRanks = c.getStringList("declare.allowed-nation-ranks");
        requireConfirm = c.getBoolean("declare.require-confirm", true);
        declareCost = Math.max(0, c.getDouble("declare.cost", 0));
        minOnlineAttackers = Math.max(0, c.getInt("declare.min-online-attackers", 1));
        minOnlineDefenders = Math.max(0, c.getInt("declare.min-online-defenders", 0));
        minDefenderChunks = Math.max(0, c.getInt("declare.min-defender-chunks", 1));
        maxDistance = Math.max(0, c.getDouble("declare.max-distance-blocks", 0));
        requireSameWorld = c.getBoolean("declare.require-same-world", true);
        allowSameNation = c.getBoolean("declare.allow-same-nation", false);
        respectNeutral = c.getBoolean("declare.respect-neutral", true);
        newTownProtectionHours = Math.max(0, c.getDouble("declare.new-town-protection-hours", 0));

        prepMillis = minutes(Math.max(0, c.getDouble("war.preparation-minutes", 10)));
        durationMillis = Math.max(60_000L, minutes(Math.max(1, c.getDouble("war.duration-minutes", 120))));
        nationMembersParticipate = c.getBoolean("war.nation-members-participate", true);
        endWhenAllCaptured = c.getBoolean("war.end-when-all-chunks-captured", true);
        blockClaimChanges = c.getBoolean("war.block-claim-changes", true);
        blockTownDelete = c.getBoolean("war.block-town-delete", true);

        defenderImmunityMillis = hours(Math.max(0, c.getDouble("immunity.defender-after-war-hours", 48)));
        attackerCooldownMillis = hours(Math.max(0, c.getDouble("immunity.attacker-cooldown-hours", 24)));

        String inv = c.isConfigurationSection("protection.invaders") ? "protection.invaders" : "protection.attackers";
        attCanPlace = c.getBoolean(inv + ".can-place", true);
        attCanUse = c.getBoolean(inv + ".can-use", true);
        attCanBreak = c.getBoolean(inv + ".can-break", false);
        attBreakOwnPlaced = c.getBoolean(inv + ".break-own-placed-blocks", true);
        attPlaceBlacklist = new BlockPatterns(c.getStringList(inv + ".place-blacklist"));
        attUseBlacklist = new BlockPatterns(c.getStringList(inv + ".use-blacklist"));
        attBreakWhitelist = new BlockPatterns(c.getStringList(inv + ".break-whitelist"));
        explosionsEnabled = c.getBoolean("protection.explosions.enabled", true);
        explosionImmune = new BlockPatterns(c.getStringList("protection.explosions.immune-blocks"));
        explosionsDamageEntities = c.getBoolean("protection.explosions.damage-entities", true);
        pvp = c.getBoolean("protection.pvp", true);
        allowBurn = c.getBoolean("protection.allow-burn", false);

        chunkSeconds = Math.max(1, c.getDouble("capture.chunk-seconds", 120));
        homeMultiplier = Math.max(1, c.getDouble("capture.home-multiplier", 5.0));
        advantageMode = parseEnum(AdvantageMode.class, c.getString("capture.advantage-mode"), AdvantageMode.MORE_THAN_ENEMIES);
        minPlayers = Math.max(1, c.getInt("capture.min-players", 1));
        extraPlayerBonus = Math.max(0, c.getDouble("capture.extra-player-speed-bonus", 0.25));
        maxSpeed = Math.max(1, c.getDouble("capture.max-speed-multiplier", 3.0));
        decaySeconds = Math.max(0, c.getDouble("capture.decay-seconds", 60));
        freezeWhenContested = c.getBoolean("capture.freeze-when-contested", true);
        recapture = c.getBoolean("capture.recapture-by-defenders", true);
        countGameModes = EnumSet.noneOf(GameMode.class);
        for (String g : c.getStringList("capture.count-gamemodes")) {
            GameMode gm = parseEnum(GameMode.class, g, null);
            if (gm != null) countGameModes.add(gm);
        }
        if (countGameModes.isEmpty()) { countGameModes.add(GameMode.SURVIVAL); countGameModes.add(GameMode.ADVENTURE); }
        tickInterval = Math.max(5, c.getInt("capture.tick-interval-ticks", 20));
        homeRecaptureSeconds = Math.max(1, c.getDouble("capture.home-recapture-seconds", 180));
        homeGraceMillis = minutes(Math.max(0, c.getDouble("capture.home-grace-minutes", 5)));
        pathBorderOpen = c.getBoolean("capture.path.border-counts-as-open", true);
        pathDiagonal = c.getBoolean("capture.path.diagonal", false);
        homeRequiresCapturedNeighbor = c.getBoolean("capture.path.home-requires-captured-neighbor", true);

        noHomeTransfer = c.getBoolean("resolution.no-home-capture.transfer-captured-chunks", true);
        abandonKeepChunks = c.getBoolean("resolution.abandon.keep-captured-chunks", true);
        surrenderCountsAsHome = c.getBoolean("resolution.surrender.counts-as-home-capture", true);
        nationLeaderDecides = c.getBoolean("resolution.decision.nation-leader-decides", true);
        decisionTownRanks = c.getStringList("resolution.decision.eligible-town-ranks");
        decisionNationRanks = c.getStringList("resolution.decision.eligible-nation-ranks");
        decisionTimeoutMillis = hours(Math.max(0, c.getDouble("resolution.decision.timeout-hours", 24)));
        decisionReminderMillis = minutes(Math.max(1, c.getDouble("resolution.decision.reminder-minutes", 10)));
        defaultAction = parseEnum(DecisionAction.class, c.getString("resolution.decision.default-action"), DecisionAction.PUPPET);
        annexTakeAll = c.getBoolean("resolution.annex.take-all-claims", true);
        annexBankPercent = clamp(c.getDouble("resolution.annex.take-bank-percent", 100), 0, 100);
        puppetPercent = clamp(c.getDouble("resolution.puppet.payment-percent", 10), 0, 100);
        puppetMin = Math.max(0, c.getDouble("resolution.puppet.min-payment", 0));
        double configuredMax = Math.max(0, c.getDouble("resolution.puppet.max-payment", 0));
        puppetMax = configuredMax > 0 && configuredMax < puppetMin ? puppetMin : configuredMax;
        paymentMode = parseEnum(PaymentMode.class, c.getString("resolution.puppet.payment-mode"), PaymentMode.NEW_DAY);
        paymentIntervalMillis = minutes(Math.max(1, c.getDouble("resolution.puppet.payment-interval-minutes", 1440)));
        puppetDurationMillis = (long) (Math.max(0, c.getDouble("resolution.puppet.duration-days", 0)) * 86_400_000L);
        puppetTransferChunks = c.getBoolean("resolution.puppet.transfer-captured-chunks", false);
        overlordCanAttack = c.getBoolean("resolution.puppet.overlord-can-attack-puppet", false);
        puppetJoinNation = c.getBoolean("resolution.puppet.join-overlord-nation", true);

        discordEnabled = c.getBoolean("discord.enabled", false);
        discordUrl = c.getString("discord.webhook-url", "").trim();
        discordUsername = c.getString("discord.username", "Войны");
        discordAvatar = c.getString("discord.avatar-url", "");
        discordMention = c.getString("discord.mention", "");

        dynmapEnabled = c.getBoolean("dynmap.enabled", true);
        dynmapUpdateSeconds = Math.max(1, c.getInt("dynmap.update-seconds", 5));
        dynmapHideByDefault = c.getBoolean("dynmap.hide-by-default", false);
        dynmapPriority = c.getInt("dynmap.layer-priority", 10);
        dynmapShowWarZone = c.getBoolean("dynmap.show-war-zone", true);
        dynmapShowProgress = c.getBoolean("dynmap.show-progress", true);
        dynmapShowCenters = c.getBoolean("dynmap.show-centers", true);
        dynmapCenterIcon = c.getString("dynmap.center-icon", "tower");
        dynmapAttackerColor = color(c.getString("dynmap.attacker-color"), 0xE74C3C);
        dynmapDefenderColor = color(c.getString("dynmap.defender-color"), 0x3498DB);
        dynmapProgressColor = color(c.getString("dynmap.progress-color"), 0xF1C40F);
        dynmapCapturedOpacity = clamp(c.getDouble("dynmap.captured-opacity", 0.55), 0, 1);
        dynmapZoneOpacity = clamp(c.getDouble("dynmap.zone-opacity", 0.12), 0, 1);

        bossbar = c.getBoolean("bossbar.enabled", true);
        bossbarTimer = c.getBoolean("bossbar.show-war-timer", true);
        bcDeclare = c.getBoolean("broadcast.declare", true);
        bcWarEnd = c.getBoolean("broadcast.war-end", true);
        bcChunkGlobal = c.getBoolean("broadcast.chunk-captured-global", false);
        bcDecision = c.getBoolean("broadcast.decision-global", true);
    }

    /** Входит ли мир в список миров, где войны отключены. */
    public boolean isWorldDisabled(String worldName) {
        return worldName != null && disabledWorlds.contains(worldName.toLowerCase(Locale.ROOT));
    }

    /** Цвет в виде "#RRGGBB" или "RRGGBB". */
    private static int color(String s, int def) {
        if (s == null) return def;
        try {
            return Integer.parseInt(s.trim().replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static long minutes(double m) { return (long) (m * 60_000L); }
    private static long hours(double h) { return (long) (h * 3_600_000L); }
    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    private static <E extends Enum<E>> E parseEnum(Class<E> cls, String s, E def) {
        if (s == null) return def;
        try {
            return Enum.valueOf(cls, s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return def;
        }
    }
}
