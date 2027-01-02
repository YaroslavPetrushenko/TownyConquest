package ru.townyconquest;

import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RolePermissionsTest {

    @TempDir
    Path dir;

    @BeforeEach
    void setUp() throws Exception {
        TestSupport.initMessages(dir);
    }

    @Test
    void declarationFlagsDoNotDisableSurrenderOrAbandonForMayor() {
        Settings s = TestSupport.settings(y -> {
            y.set("declare.allow-mayor", false);
            y.set("declare.allow-king", false);
        });
        TownyConquest plugin = TestSupport.plugin(s, dir);
        WarManager wm = TestSupport.manager(plugin);

        UUID townId = UUID.randomUUID();
        Town town = mock(Town.class);
        when(town.getUUID()).thenReturn(townId);
        when(town.getNationOrNull()).thenReturn(null);
        Resident mayor = mock(Resident.class);
        when(mayor.getTownOrNull()).thenReturn(town);
        when(mayor.isMayor()).thenReturn(true);
        when(mayor.isKing()).thenReturn(false);
        when(mayor.hasTownRank(org.mockito.ArgumentMatchers.anyString())).thenReturn(false);
        when(mayor.hasNationRank(org.mockito.ArgumentMatchers.anyString())).thenReturn(false);

        assertFalse(wm.canDeclare(mayor, town));
        assertTrue(wm.canLead(mayor, town));
    }
}
