package ru.townyconquest.listeners;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.townyconquest.TownyConquest;
import ru.townyconquest.model.PendingDecision;
import ru.townyconquest.model.Side;
import ru.townyconquest.model.War;

/** Учёт поставленных нападающими блоков, напоминания при входе, очистка босс-баров. */
public final class PlayerListener implements Listener {

    private final TownyConquest plugin;

    public PlayerListener(TownyConquest plugin) {
        this.plugin = plugin;
    }

    private static String key(Location l) {
        return War.blockKey(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Location l = e.getBlock().getLocation();
        War w = plugin.wars().activeWarAt(l);
        if (w == null) return;
        Side owner = plugin.wars().ownerSide(w, com.palmergames.bukkit.towny.object.WorldCoord.parseWorldCoord(l));
        Side side = plugin.wars().sideOf(w, e.getPlayer());
        String key = key(l);
        if (side != Side.NONE && owner != Side.NONE && side != owner) {
            w.placed.put(key, e.getBlock().getType());
        } else {
            // Владелец (или посторонний) поставил новый блок на этом месте: старый учёт больше не актуален.
            w.placed.remove(key);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Location l = e.getBlock().getLocation();
        War w = plugin.wars().activeWarAt(l);
        if (w != null) w.placed.remove(key(l));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            for (PendingDecision d : plugin.wars().decisionsFor(p.getUniqueId())) {
                plugin.wars().sendDecisionPrompt(p, d);
            }
        }, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.wars().removeBar(e.getPlayer().getUniqueId());
    }
}
