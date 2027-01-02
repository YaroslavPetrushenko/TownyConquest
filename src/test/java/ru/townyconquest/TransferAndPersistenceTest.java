package ru.townyconquest;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.TownBlockType;
import com.palmergames.bukkit.towny.object.WorldCoord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import ru.townyconquest.model.ChunkState;
import ru.townyconquest.model.PendingDecision;
import ru.townyconquest.model.War;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransferAndPersistenceTest {

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() throws Exception {
        TestSupport.initMessages(dir);
    }

    @Test
    void transferResetsPlotStateForNewOwner() throws Exception {
        Settings s = TestSupport.settings();
        TownyConquest plugin = TestSupport.plugin(s, dir);
        WarManager wm = TestSupport.manager(plugin);

        Town to = mock(Town.class);
        Town from = mock(Town.class);
        UUID toId = UUID.randomUUID();
        UUID fromId = UUID.randomUUID();
        when(to.getUUID()).thenReturn(toId);
        when(from.getUUID()).thenReturn(fromId);

        TownBlock tb = mock(TownBlock.class);
        WorldCoord wc = mock(WorldCoord.class);
        AtomicReference<Town> owner = new AtomicReference<>(from);
        when(wc.getTownBlockOrNull()).thenReturn(tb);
        when(tb.getTownOrNull()).thenAnswer(inv -> owner.get());
        when(tb.hasResident()).thenReturn(true);
        when(tb.setResident(null, false)).thenReturn(true);
        when(to.hasTownBlock(tb)).thenReturn(true);
        doAnswer(inv -> {
            owner.set(to);
            return null;
        }).when(tb).setTown(to);
        int moved = TestSupport.invoke(wm, "transfer",
                new Class[]{Collection.class, Town.class, Town.class}, List.of(wc), to, from);

        assertEquals(1, moved);
        verify(tb).setResident(null, false);
        verify(tb).setPlotPrice(-1);
        verify(tb).setTown(to);
        verify(tb).setTrustedResidents(null);
        verify(tb).setPermissionOverrides(null);
        verify(tb).setType(TownBlockType.RESIDENTIAL);
        verify(tb).save();
        verify(to).save();
        verify(from).save();
    }

    @Test
    void transferSkipsBlockThatNoLongerBelongsToLosingTown() throws Exception {
        Settings s = TestSupport.settings();
        TownyConquest plugin = TestSupport.plugin(s, dir);
        WarManager wm = TestSupport.manager(plugin);

        Town to = mock(Town.class);
        Town from = mock(Town.class);
        Town third = mock(Town.class);
        when(to.getUUID()).thenReturn(UUID.randomUUID());
        when(from.getUUID()).thenReturn(UUID.randomUUID());
        when(third.getUUID()).thenReturn(UUID.randomUUID());

        TownBlock tb = mock(TownBlock.class);
        WorldCoord wc = mock(WorldCoord.class);
        when(wc.getTownBlockOrNull()).thenReturn(tb);
        when(tb.getTownOrNull()).thenReturn(third);

        int moved = TestSupport.invoke(wm, "transfer",
                new Class[]{Collection.class, Town.class, Town.class}, List.of(wc), to, from);

        assertEquals(0, moved);
        verify(tb, never()).setTown(to);
        verify(to).save();
        verify(from).save();
    }

    @Test
    void fixHomePrefersOldWorldOverZeroDistanceChunkInAnotherWorld() throws Exception {
        Settings s = TestSupport.settings();
        TownyConquest plugin = TestSupport.plugin(s, dir);
        WarManager wm = TestSupport.manager(plugin);

        Town town = mock(Town.class);
        when(town.getUUID()).thenReturn(UUID.randomUUID());
        when(town.getNumTownBlocks()).thenReturn(2);
        when(town.getHomeBlockOrNull()).thenReturn(null);

        TownBlock otherWorld = mock(TownBlock.class);
        WorldCoord otherWc = mock(WorldCoord.class);
        when(otherWc.getWorldName()).thenReturn("nether");
        when(otherWorld.getWorldCoord()).thenReturn(otherWc);

        TownBlock oldWorld = mock(TownBlock.class);
        WorldCoord oldWc = mock(WorldCoord.class);
        when(oldWc.getWorldName()).thenReturn("world");
        when(oldWc.getBukkitWorld()).thenReturn(null);
        when(oldWorld.getWorldCoord()).thenReturn(oldWc);
        when(oldWorld.getX()).thenReturn(10);
        when(oldWorld.getZ()).thenReturn(10);

        when(town.getTownBlocks()).thenReturn(List.of(otherWorld, oldWorld));

        boolean deleted = TestSupport.invoke(wm, "fixHome",
                new Class[]{Town.class, WorldCoord.class}, town, new WorldCoord("world", 0, 0));

        assertFalse(deleted);
        verify(town).setHomeBlock(oldWorld);
        verify(town, never()).setHomeBlock(otherWorld);
        verify(town).save();
    }

    @Test
    void pendingDecisionHomeSurvivesSaveAndLoad() throws Exception {
        Path data = dir.resolve("data");
        Files.createDirectories(data);
        Settings s = TestSupport.settings();
        TownyConquest plugin = TestSupport.plugin(s, data);
        WarManager wm = TestSupport.manager(plugin);

        UUID id = UUID.randomUUID();
        PendingDecision d = new PendingDecision(id, UUID.randomUUID(), UUID.randomUUID(),
                System.currentTimeMillis(), System.currentTimeMillis() + 60_000L);
        d.attackerName = "Winner";
        d.defenderName = "Loser";
        d.home = new WorldCoord("world", 5, 6);
        d.captured.add(d.home);
        d.captured.add(new WorldCoord("world", 5, 7));
        Map<UUID, PendingDecision> decisions = TestSupport.field(wm, "decisions");
        decisions.put(id, d);

        wm.save();
        assertTrue(Files.exists(data.resolve("data.yml")));

        WarManager reloaded = TestSupport.manager(plugin);
        TestSupport.invoke(reloaded, "load", new Class<?>[0]);
        Map<UUID, PendingDecision> loaded = TestSupport.field(reloaded, "decisions");
        PendingDecision copy = loaded.get(id);
        assertTrue(copy != null);
        assertEquals("Winner", copy.attackerName);
        assertEquals("Loser", copy.defenderName);
        assertEquals(d.home, copy.home);
        assertEquals(2, copy.captured.size());
        assertTrue(copy.captured.contains(d.home));
    }

    @Test
    void activeWarRoundTripKeepsChunksAndSkipsDisabledWorlds() throws Exception {
        Path data = dir.resolve("war-data");
        Files.createDirectories(data);
        Settings s = TestSupport.settings(y -> y.set("disabled-worlds", List.of("nether")));
        TownyConquest plugin = TestSupport.plugin(s, data);
        WarManager wm = TestSupport.manager(plugin);

        UUID attackerId = UUID.randomUUID();
        UUID defenderId = UUID.randomUUID();
        UUID warId = UUID.randomUUID();
        War w = new War(warId, attackerId, defenderId);
        w.attackerName = "Attack";
        w.defenderName = "Defend";
        w.declaredAt = 1000L;
        w.activeAt = 2000L;
        w.endsAt = 3000L;
        w.phase = War.Phase.ACTIVE;
        w.homeAtt = new WorldCoord("world", 0, 0);
        w.homeDef = new WorldCoord("world", 5, 5);

        ChunkState aHome = new ChunkState();
        aHome.ownerAttacker = true;
        aHome.home = true;
        aHome.captured = true;
        aHome.capturedAt = 2222L;
        aHome.progress = 0.25;
        w.chunks.put(w.homeAtt, aHome);
        ChunkState dHome = new ChunkState();
        dHome.ownerAttacker = false;
        dHome.home = true;
        w.chunks.put(w.homeDef, dHome);
        ChunkState dChunk = new ChunkState();
        dChunk.ownerAttacker = false;
        w.chunks.put(new WorldCoord("world", 6, 5), dChunk);
        ChunkState disabled = new ChunkState();
        disabled.ownerAttacker = false;
        w.chunks.put(new WorldCoord("nether", 0, 0), disabled);

        Map<UUID, War> wars = TestSupport.field(wm, "wars");
        wars.put(warId, w);
        Map<UUID, War> byTown = TestSupport.field(wm, "warByTown");
        byTown.put(attackerId, w);
        byTown.put(defenderId, w);
        wm.save();

        TownyAPI api = mock(TownyAPI.class);
        when(api.getTown(attackerId)).thenReturn(mock(Town.class));
        when(api.getTown(defenderId)).thenReturn(mock(Town.class));
        WarManager reloaded = TestSupport.manager(plugin);
        try (MockedStatic<TownyAPI> towny = mockStatic(TownyAPI.class)) {
            towny.when(TownyAPI::getInstance).thenReturn(api);
            TestSupport.invoke(reloaded, "load", new Class<?>[0]);
        }

        Map<UUID, War> loadedWars = TestSupport.field(reloaded, "wars");
        War copy = loadedWars.get(warId);
        assertTrue(copy != null);
        assertEquals(War.Phase.ACTIVE, copy.phase);
        assertEquals(w.homeAtt, copy.homeAtt);
        assertEquals(w.homeDef, copy.homeDef);
        assertEquals(3, copy.chunks.size());
        assertFalse(copy.chunks.containsKey(new WorldCoord("nether", 0, 0)));
        ChunkState copyHome = copy.chunks.get(w.homeAtt);
        assertTrue(copyHome.captured);
        assertEquals(2222L, copyHome.capturedAt);
        assertEquals(0.25, copyHome.progress, 1e-9);
        assertTrue(copyHome.ownerAttacker);
        Map<UUID, War> loadedByTown = TestSupport.field(reloaded, "warByTown");
        assertSame(copy, loadedByTown.get(attackerId));
        assertSame(copy, loadedByTown.get(defenderId));
    }
}
