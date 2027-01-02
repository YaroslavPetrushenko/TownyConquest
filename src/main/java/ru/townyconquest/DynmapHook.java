package ru.townyconquest;

import com.palmergames.bukkit.towny.object.WorldCoord;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.dynmap.DynmapAPI;
import org.dynmap.markers.AreaMarker;
import org.dynmap.markers.Marker;
import org.dynmap.markers.MarkerAPI;
import org.dynmap.markers.MarkerIcon;
import org.dynmap.markers.MarkerSet;
import ru.townyconquest.model.ChunkState;
import ru.townyconquest.model.War;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/** Показ войн на карте Dynmap: зоны войны, захваченные чанки, прогресс захвата, центры городов. */
public final class DynmapHook {

    private static final int CHUNK = 16;

    private final TownyConquest plugin;
    private MarkerSet set;
    private BukkitTask task;
    private final Map<String, AreaMarker> areas = new HashMap<>();
    private final Map<String, Marker> points = new HashMap<>();
    private boolean failed;

    public DynmapHook(TownyConquest plugin) {
        this.plugin = plugin;
    }

    public void enable() {
        disable();
        Settings s = plugin.settings();
        if (!s.dynmapEnabled) return;
        Plugin dm = Bukkit.getPluginManager().getPlugin("dynmap");
        if (!(dm instanceof DynmapAPI)) {
            plugin.getLogger().info("Dynmap не найден - отображение войн на карте выключено.");
            return;
        }
        failed = false;
        long period = Math.max(1, s.dynmapUpdateSeconds) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 100L, period);
    }

    public void disable() {
        if (task != null) task.cancel();
        task = null;
        try {
            if (set != null) set.deleteMarkerSet();
        } catch (Throwable ignored) { }
        set = null;
        areas.clear();
        points.clear();
    }

    private boolean ensureSet() {
        if (set != null) return true;
        Plugin dm = Bukkit.getPluginManager().getPlugin("dynmap");
        if (!(dm instanceof DynmapAPI)) return false;
        MarkerAPI api = ((DynmapAPI) dm).getMarkerAPI();
        if (api == null) return false; // маркеры Dynmap ещё не готовы - попробуем в следующий раз
        Settings s = plugin.settings();
        MarkerSet ms = api.getMarkerSet("townyconquest.wars");
        String label = raw("dynmap.layer");
        if (ms == null) {
            ms = api.createMarkerSet("townyconquest.wars", label, null, false);
        } else {
            // После аварийного завершения сервера в слое могут остаться старые маркеры.
            for (AreaMarker old : new ArrayList<>(ms.getAreaMarkers())) old.deleteMarker();
            for (Marker old : new ArrayList<>(ms.getMarkers())) old.deleteMarker();
            ms.setMarkerSetLabel(label);
        }
        if (ms == null) return false;
        ms.setHideByDefault(s.dynmapHideByDefault);
        ms.setLayerPriority(s.dynmapPriority);
        set = ms;
        return true;
    }

    /** Текст для HTML-подписи Dynmap: без цветового перевода, чтобы & в именах не ломал разметку. */
    private static String raw(String key, Object... kv) {
        return ChatColor.stripColor(Msg.getRaw(key, kv));
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void refresh() {
        try {
            doRefresh();
        } catch (Throwable t) {
            if (!failed) {
                failed = true;
                plugin.getLogger().log(Level.WARNING, "Ошибка обновления карты Dynmap (дальнейшие ошибки не показываются)", t);
            }
        }
    }

    private void doRefresh() {
        if (!ensureSet()) return;
        Settings s = plugin.settings();
        MarkerAPI api = ((DynmapAPI) Bukkit.getPluginManager().getPlugin("dynmap")).getMarkerAPI();
        MarkerIcon icon = api.getMarkerIcon(s.dynmapCenterIcon);
        if (icon == null) icon = api.getMarkerIcon(MarkerIcon.DEFAULT);

        Set<String> seenAreas = new HashSet<>();
        Set<String> seenPoints = new HashSet<>();
        long now = System.currentTimeMillis();

        for (War w : plugin.wars().allWars()) {
            for (Map.Entry<WorldCoord, ChunkState> e : w.chunks.entrySet()) {
                WorldCoord wc = e.getKey();
                ChunkState cs = e.getValue();
                String owner = esc(cs.ownerAttacker ? w.attackerName : w.defenderName);
                String captor = esc(cs.ownerAttacker ? w.defenderName : w.attackerName);

                int fillColor;
                double fillOpacity;
                int lineColor = cs.ownerAttacker ? s.dynmapAttackerColor : s.dynmapDefenderColor;
                String status;
                boolean showArea = true;
                if (w.isActive() && cs.captured) {
                    fillColor = cs.ownerAttacker ? s.dynmapDefenderColor : s.dynmapAttackerColor;
                    fillOpacity = s.dynmapCapturedOpacity;
                    status = raw("dynmap.status-held", "captor", captor);
                } else if (w.isActive() && s.dynmapShowProgress && cs.progress > 0.01) {
                    fillColor = s.dynmapProgressColor;
                    fillOpacity = s.dynmapCapturedOpacity * 0.7;
                    status = raw("dynmap.status-progress", "percent", (int) Math.round(cs.progress * 100));
                } else if (s.dynmapShowWarZone) {
                    fillColor = lineColor;
                    fillOpacity = s.dynmapZoneOpacity;
                    status = raw("dynmap.status-safe");
                } else {
                    // Зона войны может быть скрыта, но центр города всё равно нужно показать.
                    fillColor = lineColor;
                    fillOpacity = s.dynmapZoneOpacity;
                    status = raw("dynmap.status-safe");
                    showArea = false;
                }

                String id = w.id + ":" + wc.getWorldName() + ":" + wc.getX() + ":" + wc.getZ();
                double x0 = wc.getX() * CHUNK;
                double z0 = wc.getZ() * CHUNK;
                if (showArea) {
                    seenAreas.add(id);
                    String label = raw("dynmap.chunk-label", "attacker", esc(w.attackerName), "defender", esc(w.defenderName),
                            "owner", owner, "status", status);
                    double[] xs = {x0, x0 + CHUNK};
                    double[] zs = {z0, z0 + CHUNK};
                    AreaMarker am = areas.get(id);
                    if (am == null) {
                        am = set.createAreaMarker(id, label, true, wc.getWorldName(), xs, zs, false);
                        if (am == null) {
                            seenAreas.remove(id);
                        } else {
                            areas.put(id, am);
                        }
                    } else {
                        am.setLabel(label, true);
                    }
                    if (am != null) {
                        am.setFillStyle(fillOpacity, fillColor);
                        am.setLineStyle(cs.home ? 3 : 1, 0.8, lineColor);
                    }
                }

                // Маркер-иконка на центре города
                if (cs.home && s.dynmapShowCenters) {
                    WorldCoord h = cs.ownerAttacker ? w.homeAtt : w.homeDef;
                    if (h != null && h.equals(wc)) {
                        String pid = "home:" + id;
                        seenPoints.add(pid);
                        String extra = status;
                        if (w.isActive() && cs.captured) {
                            long left = Math.max(0, cs.capturedAt + s.homeGraceMillis - now);
                            extra = raw("dynmap.home-countdown", "time", Msg.duration(left));
                        }
                        String plabel = raw("dynmap.home-label", "owner", owner, "attacker", esc(w.attackerName),
                                "defender", esc(w.defenderName), "status", extra);
                        double px = x0 + CHUNK / 2.0;
                        double pz = z0 + CHUNK / 2.0;
                        Marker m = points.get(pid);
                        if (m == null) {
                            m = set.createMarker(pid, plabel, true, wc.getWorldName(), px, 64, pz, icon, false);
                            if (m != null) points.put(pid, m);
                        } else {
                            m.setLabel(plabel, true);
                        }
                    }
                }
            }
        }

        areas.entrySet().removeIf(en -> {
            if (seenAreas.contains(en.getKey())) return false;
            en.getValue().deleteMarker();
            return true;
        });
        points.entrySet().removeIf(en -> {
            if (seenPoints.contains(en.getKey())) return false;
            en.getValue().deleteMarker();
            return true;
        });
    }
}
