package ru.townyconquest;

import com.palmergames.bukkit.towny.object.WorldCoord;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import ru.townyconquest.model.ChunkState;
import ru.townyconquest.model.Puppet;
import ru.townyconquest.model.Side;
import ru.townyconquest.model.War;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

class CaptureRulesTest {

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() throws Exception {
        TestSupport.initMessages(dir);
    }

    private WarManager manager(Settings settings) {
        TownyConquest plugin = TestSupport.plugin(settings, dir);
        return TestSupport.manager(plugin);
    }

    private static War newWar() {
        War w = new War(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        w.attackerName = "A";
        w.defenderName = "D";
        w.phase = War.Phase.ACTIVE;
        return w;
    }

    private static ChunkState add(War w, int x, int z, boolean ownerAttacker, boolean home) {
        ChunkState cs = new ChunkState();
        cs.ownerAttacker = ownerAttacker;
        cs.home = home;
        w.chunks.put(new WorldCoord("world", x, z), cs);
        return cs;
    }

    private static boolean step(WarManager wm, War w, WorldCoord wc, ChunkState cs, double dt, long now)
            throws Exception {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(Collections.emptyList());
            bukkit.when(() -> Bukkit.broadcastMessage(anyString())).thenAnswer(inv -> null);
            return TestSupport.invoke(wm, "stepChunk",
                    new Class[]{War.class, WorldCoord.class, ChunkState.class, double.class, long.class},
                    w, wc, cs, dt, now);
        }
    }

    @Test
    void capturesChunkFromBorderAfterRequiredTime() throws Exception {
        Settings s = TestSupport.settings(y -> {
            y.set("capture.chunk-seconds", 10.0);
            y.set("capture.extra-player-speed-bonus", 0.0);
            y.set("capture.max-speed-multiplier", 1.0);
        });
        WarManager wm = manager(s);
        War w = newWar();
        ChunkState cs = add(w, 0, 0, false, false);
        WorldCoord wc = new WorldCoord("world", 0, 0);
        cs.attackers = 1;

        assertFalse(step(wm, w, wc, cs, 4.0, 1000L));
        assertEquals(0.4, cs.progress, 1e-9);
        assertTrue(step(wm, w, wc, cs, 6.0, 123456L));
        assertTrue(cs.captured);
        assertEquals(0.0, cs.progress, 1e-9);
        assertEquals(123456L, cs.capturedAt);
        assertEquals(ChunkState.Status.IDLE, cs.status);
    }

    @Test
    void contestedChunkFreezesProgressWithoutAdvantage() throws Exception {
        WarManager wm = manager(TestSupport.settings());
        War w = newWar();
        ChunkState cs = add(w, 0, 0, false, false);
        cs.attackers = 1;
        cs.defenders = 1;
        cs.progress = 0.5;

        assertFalse(step(wm, w, new WorldCoord("world", 0, 0), cs, 10.0, 1000L));
        assertEquals(0.5, cs.progress, 1e-9);
        assertEquals(ChunkState.Status.CONTESTED, cs.status);
    }

    @Test
    void homeNeedsCapturedNeighborAndUsesHomeMultiplier() throws Exception {
        Settings s = TestSupport.settings(y -> {
            y.set("capture.chunk-seconds", 10.0);
            y.set("capture.home-multiplier", 2.0);
            y.set("capture.extra-player-speed-bonus", 0.0);
            y.set("capture.max-speed-multiplier", 1.0);
        });
        WarManager wm = manager(s);
        War w = newWar();
        ChunkState home = add(w, 0, 0, false, true);
        ChunkState neighbor = add(w, 1, 0, false, false);
        w.homeDef = new WorldCoord("world", 0, 0);
        WorldCoord homeCoord = new WorldCoord("world", 0, 0);
        home.attackers = 1;

        assertFalse(step(wm, w, homeCoord, home, 5.0, 1000L));
        assertEquals(0.0, home.progress, 1e-9);
        assertEquals(ChunkState.Status.NO_PATH, home.status);

        neighbor.captured = true;
        assertFalse(step(wm, w, homeCoord, home, 5.0, 2000L));
        assertEquals(0.25, home.progress, 1e-9);
        assertTrue(step(wm, w, homeCoord, home, 15.0, 3000L));
        assertTrue(home.captured);
        assertEquals(3000L, home.capturedAt);
    }

    @Test
    void ownerRecapturesCapturedHomeWithSeparateTime() throws Exception {
        Settings s = TestSupport.settings(y -> {
            y.set("capture.chunk-seconds", 10.0);
            y.set("capture.home-recapture-seconds", 6.0);
            y.set("capture.home-multiplier", 5.0);
        });
        WarManager wm = manager(s);
        War w = newWar();
        ChunkState home = add(w, 0, 0, false, true);
        w.homeDef = new WorldCoord("world", 0, 0);
        home.captured = true;
        home.capturedAt = 100L;
        home.defenders = 1;

        WorldCoord homeCoord = new WorldCoord("world", 0, 0);
        assertFalse(step(wm, w, homeCoord, home, 3.0, 5000L));
        assertEquals(0.5, home.progress, 1e-9);
        assertTrue(step(wm, w, homeCoord, home, 3.0, 6000L));
        assertFalse(home.captured);
        assertEquals(0L, home.capturedAt);
    }

    @Test
    void extraPlayersAccelerateCaptureUpToCap() throws Exception {
        Settings s = TestSupport.settings(y -> {
            y.set("capture.chunk-seconds", 10.0);
            y.set("capture.extra-player-speed-bonus", 0.5);
            y.set("capture.max-speed-multiplier", 2.0);
        });
        WarManager wm = manager(s);
        War w = newWar();
        ChunkState cs = add(w, 0, 0, false, false);
        cs.attackers = 5;

        assertFalse(step(wm, w, new WorldCoord("world", 0, 0), cs, 1.0, 1000L));
        assertEquals(0.2, cs.progress, 1e-9);
    }

    @Test
    void earliestCapturedHomeLosesWhenBothTimersExpire() throws Exception {
        Settings s = TestSupport.settings(y -> y.set("capture.home-grace-minutes", 5));
        WarManager wm = manager(s);
        War w = newWar();
        ChunkState attHome = add(w, 0, 0, true, true);
        ChunkState defHome = add(w, 10, 10, false, true);
        w.homeAtt = new WorldCoord("world", 0, 0);
        w.homeDef = new WorldCoord("world", 10, 10);
        attHome.captured = true;
        attHome.capturedAt = 1000L;
        defHome.captured = true;
        defHome.capturedAt = 2000L;
        long grace = s.homeGraceMillis;

        Side loser = TestSupport.invoke(wm, "expiredHomeLoser",
                new Class[]{War.class, long.class}, w, 2000L + grace + 1);
        assertEquals(Side.ATTACKER, loser);

        attHome.captured = false;
        loser = TestSupport.invoke(wm, "expiredHomeLoser",
                new Class[]{War.class, long.class}, w, 2000L + grace + 1);
        assertEquals(Side.DEFENDER, loser);
    }

    @Test
    void allCapturedLoserHandlesOneSideAndBothSides() throws Exception {
        WarManager wm = manager(TestSupport.settings());
        War w = newWar();
        ChunkState a1 = add(w, 0, 0, true, false);
        add(w, 1, 0, true, false);
        ChunkState d1 = add(w, 10, 0, false, true);
        ChunkState d2 = add(w, 11, 0, false, false);
        w.homeDef = new WorldCoord("world", 10, 0);
        d1.captured = true;
        d2.captured = true;
        a1.captured = false;

        Side loser = TestSupport.invoke(wm, "allCapturedLoser", new Class[]{War.class}, w);
        assertEquals(Side.DEFENDER, loser);

        ChunkState a2 = w.chunks.get(new WorldCoord("world", 1, 0));
        a1.captured = true;
        a2.captured = true;
        a1.home = true;
        w.homeAtt = new WorldCoord("world", 0, 0);
        a1.capturedAt = 100L;
        d1.capturedAt = 200L;
        loser = TestSupport.invoke(wm, "allCapturedLoser", new Class[]{War.class}, w);
        assertEquals(Side.ATTACKER, loser);
    }

    @Test
    void puppetCycleDetectionFollowsOverlordChain() throws Exception {
        WarManager wm = manager(TestSupport.settings());
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        Map<UUID, Puppet> puppets = TestSupport.field(wm, "puppets");
        puppets.put(a, new Puppet(a, b, 1L, 0L));
        puppets.put(b, new Puppet(b, c, 1L, 0L));

        boolean ab = TestSupport.invoke(wm, "createsPuppetCycle", new Class[]{UUID.class, UUID.class}, a, b);
        boolean ca = TestSupport.invoke(wm, "createsPuppetCycle", new Class[]{UUID.class, UUID.class}, c, a);
        boolean ba = TestSupport.invoke(wm, "createsPuppetCycle", new Class[]{UUID.class, UUID.class}, b, a);
        boolean ac = TestSupport.invoke(wm, "createsPuppetCycle", new Class[]{UUID.class, UUID.class}, a, c);
        assertFalse(ab);
        assertTrue(ca);
        assertTrue(ba);
        assertFalse(ac);
    }

    @Test
    void loadedPuppetCycleIsBroken() throws Exception {
        WarManager wm = manager(TestSupport.settings());
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        Map<UUID, Puppet> puppets = TestSupport.field(wm, "puppets");
        puppets.put(a, new Puppet(a, b, 1L, 0L));
        puppets.put(b, new Puppet(b, c, 1L, 0L));
        puppets.put(c, new Puppet(c, b, 1L, 0L));

        TestSupport.invoke(wm, "breakLoadedPuppetCycles", new Class<?>[0]);

        assertFalse(puppets.containsKey(b));
        assertTrue(puppets.containsKey(a));
        assertTrue(puppets.containsKey(c));
    }
}
