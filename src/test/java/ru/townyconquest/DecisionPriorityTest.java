package ru.townyconquest;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.object.Nation;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class DecisionPriorityTest {

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() throws Exception {
        TestSupport.initMessages(dir);
    }

    private int score(Settings settings, Town winner, Resident resident) throws Exception {
        TownyConquest plugin = TestSupport.plugin(settings, dir);
        WarManager wm = TestSupport.manager(plugin);
        Player player = mock(Player.class);
        TownyAPI api = mock(TownyAPI.class);
        when(api.getResident(player)).thenReturn(resident);
        try (MockedStatic<TownyAPI> towny = mockStatic(TownyAPI.class)) {
            towny.when(TownyAPI::getInstance).thenReturn(api);
            return TestSupport.invoke(wm, "decideScore",
                    new Class[]{Player.class, Town.class}, player, winner);
        }
    }

    private Resident resident(Town town, boolean king, boolean mayor, boolean assistant) {
        Resident r = mock(Resident.class);
        when(r.getTownOrNull()).thenReturn(town);
        when(r.isKing()).thenReturn(king);
        when(r.isMayor()).thenReturn(mayor);
        when(r.hasTownRank(anyString())).thenReturn(false);
        when(r.hasNationRank(anyString())).thenReturn(false);
        if (assistant) when(r.hasTownRank("assistant")).thenReturn(true);
        return r;
    }

    @Test
    void nationKingOutranksMayorAndAssistants() throws Exception {
        UUID nationId = UUID.randomUUID();
        Nation nation = mock(Nation.class);
        when(nation.getUUID()).thenReturn(nationId);
        Town winner = mock(Town.class);
        UUID winnerId = UUID.randomUUID();
        when(winner.getUUID()).thenReturn(winnerId);
        when(winner.getNationOrNull()).thenReturn(nation);
        Town otherTown = mock(Town.class);
        when(otherTown.getUUID()).thenReturn(UUID.randomUUID());
        when(otherTown.getNationOrNull()).thenReturn(nation);
        Town winnerTownRef = mock(Town.class);
        when(winnerTownRef.getUUID()).thenReturn(winnerId);
        when(winnerTownRef.getNationOrNull()).thenReturn(nation);

        Settings s = TestSupport.settings();
        assertEquals(100, score(s, winner, resident(otherTown, true, false, false)));
        Resident nationGeneral = resident(otherTown, false, false, false);
        when(nationGeneral.hasNationRank("general")).thenReturn(true);
        Settings withNationRank = TestSupport.settings(y ->
                y.set("resolution.decision.eligible-nation-ranks", java.util.List.of("general")));
        assertEquals(50, score(withNationRank, winner, nationGeneral));
        assertEquals(0, score(s, winner, nationGeneral));
        assertEquals(90, score(s, winner, resident(winnerTownRef, false, true, false)));
        assertEquals(40, score(s, winner, resident(winnerTownRef, false, false, true)));
        assertEquals(0, score(s, winner, resident(otherTown, false, false, false)));
    }

    @Test
    void nationLeaderFlagOffLeavesMayorInCharge() throws Exception {
        UUID nationId = UUID.randomUUID();
        Nation nation = mock(Nation.class);
        when(nation.getUUID()).thenReturn(nationId);
        Town winner = mock(Town.class);
        UUID winnerId = UUID.randomUUID();
        when(winner.getUUID()).thenReturn(winnerId);
        when(winner.getNationOrNull()).thenReturn(nation);
        Town otherTown = mock(Town.class);
        when(otherTown.getUUID()).thenReturn(UUID.randomUUID());
        when(otherTown.getNationOrNull()).thenReturn(nation);
        Town winnerTownRef = mock(Town.class);
        when(winnerTownRef.getUUID()).thenReturn(winnerId);
        when(winnerTownRef.getNationOrNull()).thenReturn(nation);

        Settings s = TestSupport.settings(y -> y.set("resolution.decision.nation-leader-decides", false));
        assertEquals(0, score(s, winner, resident(otherTown, true, false, false)));
        assertEquals(0, score(s, winner, resident(winnerTownRef, true, false, false)));
        assertEquals(90, score(s, winner, resident(winnerTownRef, true, true, false)));
    }
}
