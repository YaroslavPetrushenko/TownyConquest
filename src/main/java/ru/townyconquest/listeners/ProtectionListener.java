package ru.townyconquest.listeners;

import com.palmergames.bukkit.towny.event.NewDayEvent;
import com.palmergames.bukkit.towny.event.PreDeleteTownEvent;
import com.palmergames.bukkit.towny.event.TownPreClaimEvent;
import com.palmergames.bukkit.towny.event.actions.TownyBuildEvent;
import com.palmergames.bukkit.towny.event.actions.TownyBurnEvent;
import com.palmergames.bukkit.towny.event.actions.TownyDestroyEvent;
import com.palmergames.bukkit.towny.event.actions.TownyExplodingBlocksEvent;
import com.palmergames.bukkit.towny.event.actions.TownyItemuseEvent;
import com.palmergames.bukkit.towny.event.actions.TownySwitchEvent;
import com.palmergames.bukkit.towny.event.damage.TownBlockExplosionTestEvent;
import com.palmergames.bukkit.towny.event.damage.TownyExplosionDamagesEntityEvent;
import com.palmergames.bukkit.towny.event.damage.TownyPlayerDamagePlayerEvent;
import com.palmergames.bukkit.towny.event.town.TownPreUnclaimEvent;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.WorldCoord;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import ru.townyconquest.Msg;
import ru.townyconquest.Settings;
import ru.townyconquest.TownyConquest;
import ru.townyconquest.WarManager;
import ru.townyconquest.model.Side;
import ru.townyconquest.model.War;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Правила на территории осаждённого города в активной фазе войны.
 * Чужая сторона (захватчики): ставить и использовать можно, ломать нельзя (если не разрешено в конфиге).
 * Хозяева территории (и нападающие у себя дома) ломают по обычным правилам Towny. Взрывы и PvP разрешены.
 */
public final class ProtectionListener implements Listener {

    private final TownyConquest plugin;

    public ProtectionListener(TownyConquest plugin) {
        this.plugin = plugin;
    }

    private WarManager wm() { return plugin.wars(); }

    private Settings S() { return plugin.settings(); }

    /**
     * Война, если игрок - участник войны на ЧУЖОЙ территории (чанк другого города-участника); иначе null.
     * На своей территории ограничения плагина не действуют - решает Towny.
     */
    private War attackerWar(Player p, TownBlock tb, Location loc) {
        WorldCoord wc = tb != null ? tb.getWorldCoord() : (loc != null && loc.getWorld() != null ? WorldCoord.parseWorldCoord(loc) : null);
        if (wc == null) return null;
        War w = wm().activeWarAt(wc);
        if (w == null) return null;
        Side owner = wm().ownerSide(w, wc);
        Side side = wm().sideOf(w, p);
        return side != Side.NONE && owner != Side.NONE && side != owner ? w : null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBuild(TownyBuildEvent e) {
        War w = attackerWar(e.getPlayer(), e.getTownBlock(), e.getLocation());
        if (w == null) return;
        Settings s = S();
        if (s.attPlaceBlacklist.matches(e.getMaterial())) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("protect.no-place"));
        } else if (!s.attCanPlace) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("protect.no-place"));
        } else {
            e.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDestroy(TownyDestroyEvent e) {
        War w = attackerWar(e.getPlayer(), e.getTownBlock(), e.getLocation());
        if (w == null) return;
        Settings s = S();
        Location l = e.getLocation();
        String blockKey = l != null && l.getWorld() != null
                ? War.blockKey(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ())
                : null;
        Material placed = blockKey == null ? null : w.placed.get(blockKey);
        boolean ownPlaced = placed != null && placed == e.getMaterial();
        if (placed != null && !ownPlaced) {
            // Блок в этом месте уже заменили — старую запись не используем.
            w.placed.remove(blockKey);
        }
        boolean allowed = s.attCanBreak
                || s.attBreakWhitelist.matches(e.getMaterial())
                || (s.attBreakOwnPlaced && ownPlaced);
        if (allowed) {
            e.setCancelled(false);
        } else {
            // Даже если Towny разрешил (например, открытый плот) - на войне нападающие не ломают
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("protect.no-break"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwitch(TownySwitchEvent e) {
        War w = attackerWar(e.getPlayer(), e.getTownBlock(), e.getLocation());
        if (w == null) return;
        Settings s = S();
        if (s.attUseBlacklist.matches(e.getMaterial())) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("protect.no-use"));
        } else if (!s.attCanUse) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("protect.no-use"));
        } else {
            e.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onItemUse(TownyItemuseEvent e) {
        War w = attackerWar(e.getPlayer(), e.getTownBlock(), e.getLocation());
        if (w == null) return;
        Settings s = S();
        if (s.attUseBlacklist.matches(e.getMaterial())) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("protect.no-use"));
        } else if (!s.attCanUse) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("protect.no-use"));
        } else {
            e.setCancelled(false);
        }
    }

    // ---------------------------------------------------------------- взрывы / огонь / PvP

    @EventHandler(priority = EventPriority.HIGH)
    public void onExplodingBlocks(TownyExplodingBlocksEvent e) {
        Settings s = S();
        if (!s.explosionsEnabled) return;
        List<Block> out = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        // getBlockList() пуст, пока никто не вызвал setBlockList(); исходный разрешённый
        // Towny список лежит в getTownyFilteredBlockList(). Блоки вне войны терять нельзя.
        List<Block> base = e.isChanged() ? e.getBlockList() : e.getTownyFilteredBlockList();
        if (base != null) for (Block b : base) {
            if (inWar(b) && s.explosionImmune.matches(b.getType())) continue;
            if (seen.add(b)) out.add(b);
        }
        List<Block> vanilla = e.getVanillaBlockList();
        if (vanilla != null) for (Block b : vanilla) {
            if (inWar(b) && !s.explosionImmune.matches(b.getType()) && seen.add(b)) out.add(b);
        }
        e.setBlockList(out);
    }

    private boolean inWar(Block b) {
        return wm().activeWarAt(WorldCoord.parseWorldCoord(b)) != null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExplosionTest(TownBlockExplosionTestEvent e) {
        if (!S().explosionsEnabled || e.getTownBlock() == null) return;
        if (wm().activeWarAt(e.getTownBlock().getWorldCoord()) != null) e.setExplosion(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExplosionDamageEntity(TownyExplosionDamagesEntityEvent e) {
        if (!S().explosionsDamageEntities) return;
        if (wm().activeWarAt(e.getLocation()) != null) e.setCancelled(false);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBurn(TownyBurnEvent e) {
        if (!S().allowBurn) return;
        if (wm().activeWarAt(e.getLocation()) != null) e.setCancelled(false);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPvp(TownyPlayerDamagePlayerEvent e) {
        if (!S().pvp) return;
        War w = wm().activeWarAt(e.getLocation());
        if (w == null) return;
        Side a = wm().sideOf(w, e.getAttackingPlayer());
        Side v = wm().sideOf(w, e.getVictimPlayer());
        if (a != Side.NONE && v != Side.NONE && a != v) e.setCancelled(false);
    }

    // ---------------------------------------------------------------- прочее

    @EventHandler
    public void onNewDay(NewDayEvent e) {
        wm().onNewDay();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreDeleteTown(PreDeleteTownEvent e) {
        if (!S().blockTownDelete) return;
        if (wm().warOfTown(e.getTown()) != null || wm().hasPendingDecision(e.getTown())) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("err.delete-blocked"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreClaim(TownPreClaimEvent e) {
        if (!S().blockClaimChanges) return;
        if (blockedByWar(e.getTown(), e.getTownBlock())) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("err.claim-blocked"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreUnclaim(TownPreUnclaimEvent e) {
        if (!S().blockClaimChanges) return;
        if (blockedByWar(e.getTown(), e.getTownBlock())) {
            e.setCancelled(true);
            e.setCancelMessage(Msg.get("err.claim-blocked"));
        }
    }

    private boolean blockedByWar(Town town, TownBlock block) {
        if (town == null) return false;
        if (block != null && block.getWorldCoord() != null
                && S().isWorldDisabled(block.getWorldCoord().getWorldName())) {
            return false;
        }
        return wm().warOfTown(town) != null || wm().hasPendingDecision(town);
    }
}
